// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.controller;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.mossgrabers.framework.daw.ITransport;


/**
 * Thread-safe retrospective MIDI capture buffer that records recent notes from the Launchkey 49 Mk3
 * keyboard and any selected external macOS CoreMIDI sources (passively via JNA so Bitwig's
 * exclusive MIDI port locks are not disturbed).
 *
 * @author Jürgen Moßgraber
 */
public class MidiCaptureBuffer
{
    private static final double          RETENTION_MS              = 300_000.0;
    private static final double          PHRASE_GAP_MS             = 2_500.0;
    private static final double          MAX_PHRASE_SPAN_MS        = 32_000.0;
    private static final double          MAX_PLAYING_SPAN_MS       = 300_000.0;
    private static final int             K_CF_STRING_ENCODING_UTF8 = 0x08000100;
    private static final long            HOTPLUG_CHECK_INTERVAL_NS = 2_000_000_000L;
    private static final Path            KNOWN_SOURCES_FILE        = Path.of (System.getProperty ("user.home"), "Library", "Application Support", "Bitwig", "Bitwig Studio", "launchkey49-capture-sources.txt");
    private static final Set<String>     KNOWN_SOURCES_CACHE       = new LinkedHashSet<> ();
    private static final boolean         IS_MAC                    = System.getProperty ("os.name", "").toLowerCase (Locale.ROOT).contains ("mac");
    private static final boolean         IS_ARM64;

    static
    {
        final String arch = System.getProperty ("os.arch", "").toLowerCase (Locale.ROOT);
        IS_ARM64 = arch.contains ("aarch64") || arch.contains ("arm64");
    }

    private final List<CapturedNote>     completedNotes            = new ArrayList<> ();
    private final ActiveNote [] []       activeNotes               = new ActiveNote [16] [128];
    private final boolean []             sustainDown               = new boolean [16];

    private final Object                 midiLock                  = new Object ();
    private final Map<Integer, String>   connectedSources          = new HashMap<> ();
    private final Set<String>            enabledExternalSources    = new HashSet<> ();
    private volatile boolean             captureAllSources         = true;
    private volatile boolean             captureLaunchkey          = true;
    private int                          midiClient                = 0;
    private int                          midiPort                  = 0;
    private MIDIReadProc                 readProc                  = null;

    private volatile double              cachedTempo               = 120.0;
    private volatile boolean             cachedPlaying             = false;
    private volatile double              playbackStartMs           = 0.0;
    private volatile double              cachedBeatPosition        = 0.0;
    private volatile long                cachedBeatTimestampNs     = System.nanoTime ();
    private volatile long                lastHotplugCheckNs        = 0L;
    private volatile long                lastSourceCount           = -1L;


    private interface CoreFoundation extends Library
    {
        CoreFoundation INSTANCE = Native.load ("CoreFoundation", CoreFoundation.class);

        Pointer CFStringCreateWithCString (Pointer alloc, String cStr, int encoding);

        boolean CFStringGetCString (Pointer theString, byte [] buffer, long bufferSize, int encoding);

        void CFRelease (Pointer cf);
    }


    private interface CoreMIDI extends Library
    {
        CoreMIDI INSTANCE = Native.load ("CoreMIDI", CoreMIDI.class);

        int MIDIClientCreate (Pointer name, Pointer notifyProc, Pointer notifyRefCon, IntByReference outClient);

        int MIDIClientDispose (int client);

        int MIDIInputPortCreate (int client, Pointer portName, MIDIReadProc readProc, Pointer refCon, IntByReference outPort);

        int MIDIPortDispose (int port);

        long MIDIGetNumberOfSources ();

        int MIDIGetSource (long sourceIndex0);

        int MIDIObjectGetStringProperty (int obj, Pointer propertyID, PointerByReference str);

        int MIDIPortConnectSource (int port, int source, Pointer connRefCon);

        int MIDIPortDisconnectSource (int port, int source);
    }


    private interface MIDIReadProc extends Callback
    {
        void callback (Pointer pktlist, Pointer readProcRefCon, Pointer srcConnRefCon);
    }


    /**
     * A finalized captured MIDI note.
     */
    public static final class CapturedNote
    {
        public final int     channel;
        public final int     pitch;
        public final int     velocity;
        public final double  startMs;
        public final double  endMs;
        public final double  startBeat;
        public final double  endBeat;
        public final boolean playingAtStart;
        public final double  tempoAtStart;


        CapturedNote (final int channel, final int pitch, final int velocity, final double startMs, final double endMs, final double startBeat, final double endBeat, final boolean playingAtStart, final double tempoAtStart)
        {
            this.channel = channel;
            this.pitch = pitch;
            this.velocity = velocity;
            this.startMs = startMs;
            this.endMs = endMs;
            this.startBeat = startBeat;
            this.endBeat = endBeat;
            this.playingAtStart = playingAtStart;
            this.tempoAtStart = tempoAtStart;
        }
    }


    private static final class ActiveNote
    {
        final int     velocity;
        final double  startMs;
        final double  startBeat;
        final boolean playingAtStart;
        final double  tempoAtStart;
        boolean       sustained;


        ActiveNote (final int velocity, final double startMs, final double startBeat, final boolean playingAtStart, final double tempoAtStart)
        {
            this.velocity = velocity;
            this.startMs = startMs;
            this.startBeat = startBeat;
            this.playingAtStart = playingAtStart;
            this.tempoAtStart = tempoAtStart;
            this.sustained = false;
        }
    }


    /**
     * Update cached transport state. MUST be called from Bitwig's controller thread only.
     *
     * @param transport The transport
     */
    public void updateTransport (final ITransport transport)
    {
        final double tempo = transport.getTempo ();
        if (tempo > 0.0)
            this.cachedTempo = tempo;
        final boolean playing = transport.isPlaying ();
        this.cachedBeatPosition = transport.getPlayPosition ();
        final long nowNs = System.nanoTime ();
        if (playing && !this.cachedPlaying)
            this.playbackStartMs = nowNs / 1_000_000.0;
        this.cachedPlaying = playing;
        this.cachedBeatTimestampNs = nowNs;

        if (IS_MAC && this.midiPort != 0 && nowNs - this.lastHotplugCheckNs >= HOTPLUG_CHECK_INTERVAL_NS)
        {
            this.lastHotplugCheckNs = nowNs;
            try
            {
                if (CoreMIDI.INSTANCE.MIDIGetNumberOfSources () != this.lastSourceCount)
                    this.connectExternalMidi ();
            }
            catch (final Throwable ex)
            {
                // Ignore CoreMIDI polling errors
            }
        }
    }


    private double currentBeatPosition (final long nowNs)
    {
        if (!this.cachedPlaying)
            return this.cachedBeatPosition;
        final double elapsedSec = Math.max (0.0, (nowNs - this.cachedBeatTimestampNs) / 1_000_000_000.0);
        return this.cachedBeatPosition + elapsedSec * (this.cachedTempo / 60.0);
    }


    /**
     * Handle an incoming short MIDI message from the Launchkey keyboard, honoring the configured
     * source selection.
     *
     * @param status The MIDI status byte
     * @param data1 Data byte 1
     * @param data2 Data byte 2
     */
    public void onLaunchkeyMidi (final int status, final int data1, final int data2)
    {
        if (this.captureAllSources || this.captureLaunchkey)
            this.onMidi (status, data1, data2);
    }


    /**
     * Handle an incoming short MIDI message from Launchkey or an external MIDI source.
     *
     * @param status The MIDI status byte
     * @param data1 Data byte 1
     * @param data2 Data byte 2
     */
    public synchronized void onMidi (final int status, final int data1, final int data2)
    {
        final int cmd = status & 0xF0;
        final int ch = status & 0x0F;
        if (data1 < 0 || data1 > 127)
            return;

        final long nowNs = System.nanoTime ();
        final double nowMs = nowNs / 1_000_000.0;
        final double nowBeat = this.currentBeatPosition (nowNs);

        if (cmd == 0x90 && data2 > 0)
        {
            final ActiveNote existing = this.activeNotes[ch][data1];
            if (existing != null)
                this.finalizeNote (ch, data1, existing, nowMs, nowBeat);
            this.activeNotes[ch][data1] = new ActiveNote (data2, nowMs, nowBeat, this.cachedPlaying, this.cachedTempo);
        }
        else if (cmd == 0x80 || cmd == 0x90 && data2 == 0)
        {
            final ActiveNote active = this.activeNotes[ch][data1];
            if (active != null)
            {
                if (this.sustainDown[ch] || this.sustainDown[0])
                {
                    active.sustained = true;
                }
                else
                {
                    this.finalizeNote (ch, data1, active, nowMs, nowBeat);
                    this.activeNotes[ch][data1] = null;
                }
            }
        }
        else if (cmd == 0xB0 && data1 == 64)
        {
            final boolean down = data2 >= 64;
            this.sustainDown[ch] = down;
            if (!down)
            {
                final int startCh = ch == 0 ? 0 : ch;
                final int endCh = ch == 0 ? 15 : ch;
                for (int c = startCh; c <= endCh; c++)
                {
                    for (int p = 0; p < 128; p++)
                    {
                        final ActiveNote active = this.activeNotes[c][p];
                        if (active != null && active.sustained)
                        {
                            this.finalizeNote (c, p, active, nowMs, nowBeat);
                            this.activeNotes[c][p] = null;
                        }
                    }
                }
            }
        }

        this.prune (nowMs);
    }


    private void finalizeNote (final int ch, final int pitch, final ActiveNote active, final double endMs, final double endBeat)
    {
        final double safeEndMs = Math.max (active.startMs + 10.0, endMs);
        final double safeEndBeat = active.playingAtStart ? Math.max (active.startBeat + 1.0 / 64.0, endBeat) : active.startBeat;
        this.completedNotes.add (new CapturedNote (ch, pitch, active.velocity, active.startMs, safeEndMs, active.startBeat, safeEndBeat, active.playingAtStart, active.tempoAtStart));
    }


    private void prune (final double nowMs)
    {
        final double cutoff = nowMs - RETENTION_MS;
        final Iterator<CapturedNote> it = this.completedNotes.iterator ();
        while (it.hasNext ())
        {
            if (it.next ().endMs < cutoff)
                it.remove ();
        }
    }


    /**
     * Extract the most recent musical phrase (split on silence gaps &gt; 2.5 s) and clear the
     * completed-notes buffer so repeated presses do not duplicate the same phrase.
     *
     * @return The extracted phrase ordered by start time, or an empty list if none
     */
    public synchronized List<CapturedNote> extractLatestPhrase ()
    {
        final long nowNs = System.nanoTime ();
        final double nowMs = nowNs / 1_000_000.0;
        final double nowBeat = this.currentBeatPosition (nowNs);
        this.prune (nowMs);

        final List<CapturedNote> all = new ArrayList<> (this.completedNotes);
        for (int c = 0; c < 16; c++)
        {
            for (int p = 0; p < 128; p++)
            {
                final ActiveNote active = this.activeNotes[c][p];
                if (active != null)
                {
                    final double safeEndMs = Math.max (active.startMs + 10.0, nowMs);
                    final double safeEndBeat = active.playingAtStart ? Math.max (active.startBeat + 1.0 / 64.0, nowBeat) : active.startBeat;
                    all.add (new CapturedNote (c, p, active.velocity, active.startMs, safeEndMs, active.startBeat, safeEndBeat, active.playingAtStart, active.tempoAtStart));
                }
            }
        }

        if (all.isEmpty ())
            return all;

        all.sort (Comparator.comparingDouble (n -> n.startMs));

        final CapturedNote lastNote = all.get (all.size () - 1);
        final double lastEndMs = lastNote.endMs;
        int startIdx = all.size () - 1;
        if (lastNote.playingAtStart)
        {
            // Keep the full playback pass with no 2.5 s silence split (even if stopped right before Capture)
            final double passFloorMs = this.playbackStartMs - 200.0;
            while (startIdx > 0)
            {
                final CapturedNote prev = all.get (startIdx - 1);
                if (!prev.playingAtStart || prev.startMs < passFloorMs || lastEndMs - prev.startMs > MAX_PLAYING_SPAN_MS)
                    break;
                startIdx--;
            }
        }
        else
        {
            double minEndInGroup = lastNote.startMs;
            while (startIdx > 0)
            {
                final CapturedNote prev = all.get (startIdx - 1);
                if (prev.playingAtStart)
                    break;
                // Compute the maximum end time among all notes earlier than startIdx
                double maxPrevEnd = prev.endMs;
                for (int k = 0; k < startIdx - 1; k++)
                {
                    final double e = all.get (k).endMs;
                    if (e > maxPrevEnd)
                        maxPrevEnd = e;
                }
                if (minEndInGroup - maxPrevEnd > PHRASE_GAP_MS || lastEndMs - prev.startMs > MAX_PHRASE_SPAN_MS)
                    break;
                startIdx--;
                if (prev.startMs < minEndInGroup)
                    minEndInGroup = prev.startMs;
            }
        }

        final List<CapturedNote> phrase = new ArrayList<> (all.subList (startIdx, all.size ()));
        this.completedNotes.clear ();
        return phrase;
    }


    private static Set<String> loadKnownSources ()
    {
        final Set<String> result = new LinkedHashSet<> ();
        try
        {
            if (Files.isRegularFile (KNOWN_SOURCES_FILE))
            {
                for (final String rawLine: Files.readAllLines (KNOWN_SOURCES_FILE, StandardCharsets.UTF_8))
                {
                    final String line = rawLine.trim ();
                    if (!line.isEmpty () && !isExcludedSource (line, line, ""))
                        result.add (line);
                }
            }
        }
        catch (final Throwable ex)
        {
            // Ignore unreadable cache file
        }
        return result;
    }


    private static void persistKnownSources (final Set<String> discovered)
    {
        if (discovered == null || discovered.isEmpty ())
            return;
        synchronized (KNOWN_SOURCES_CACHE)
        {
            if (KNOWN_SOURCES_CACHE.isEmpty ())
                KNOWN_SOURCES_CACHE.addAll (loadKnownSources ());

            boolean changed = false;
            for (final String raw: discovered)
            {
                final String name = raw == null ? "" : raw.trim ();
                if (!name.isEmpty () && !isExcludedSource (name, name, "") && KNOWN_SOURCES_CACHE.add (name))
                    changed = true;
            }
            if (!changed)
                return;
            try
            {
                final Path parent = KNOWN_SOURCES_FILE.getParent ();
                if (parent != null)
                    Files.createDirectories (parent);
                Files.write (KNOWN_SOURCES_FILE, KNOWN_SOURCES_CACHE, StandardCharsets.UTF_8);
            }
            catch (final Throwable ex)
            {
                // Ignore unwritable cache file
            }
        }
    }


    /**
     * List available external macOS CoreMIDI input source display names, excluding Launchkey and
     * DAW-control ports. Also includes previously discovered sources loaded from disk so devices
     * powered on after Bitwig starts still appear in controller settings.
     *
     * @return The list of selectable external source display names
     */
    public static List<String> listExternalSources ()
    {
        if (!IS_MAC)
            return Collections.emptyList ();

        CoreFoundation cf = null;
        Pointer propDisplayName = null;
        Pointer propName = null;
        Pointer propModel = null;
        final Set<String> sources = loadKnownSources ();
        try
        {
            cf = CoreFoundation.INSTANCE;
            final CoreMIDI cm = CoreMIDI.INSTANCE;
            propDisplayName = cf.CFStringCreateWithCString (Pointer.NULL, "displayName", K_CF_STRING_ENCODING_UTF8);
            propName = cf.CFStringCreateWithCString (Pointer.NULL, "name", K_CF_STRING_ENCODING_UTF8);
            propModel = cf.CFStringCreateWithCString (Pointer.NULL, "model", K_CF_STRING_ENCODING_UTF8);

            final long numSources = cm.MIDIGetNumberOfSources ();
            for (long i = 0; i < numSources; i++)
            {
                final int src = cm.MIDIGetSource (i);
                if (src == 0)
                    continue;
                final String name = getStringProperty (cf, cm, src, propName);
                final String displayNameRaw = getStringProperty (cf, cm, src, propDisplayName);
                final String displayName = displayNameRaw.isEmpty () ? name : displayNameRaw;
                final String model = getStringProperty (cf, cm, src, propModel);
                if (displayName.isEmpty () || isExcludedSource (displayName, name, model))
                    continue;
                sources.add (displayName);
            }
        }
        catch (final Throwable ex)
        {
            // Keep any previously known sources loaded from disk
        }
        finally
        {
            if (cf != null)
            {
                if (propDisplayName != null)
                    cf.CFRelease (propDisplayName);
                if (propName != null)
                    cf.CFRelease (propName);
                if (propModel != null)
                    cf.CFRelease (propModel);
            }
        }
        persistKnownSources (sources);
        return new ArrayList<> (sources);
    }


    private static boolean isExcludedSource (final String displayName, final String name, final String model)
    {
        final String d = displayName.toLowerCase (Locale.ROOT);
        final String n = name.toLowerCase (Locale.ROOT);
        final String m = model.toLowerCase (Locale.ROOT);
        return d.contains ("lkmk3") || n.contains ("lkmk3") || d.contains ("launchkey") || m.contains ("launchkey") || d.contains ("daw control") || n.contains ("daw control") || d.contains ("daw out") || n.contains ("daw out");
    }


    /**
     * Update which MIDI sources should be captured and apply changes immediately.
     *
     * @param allSources True to capture from all eligible MIDI inputs
     * @param launchkey True to capture from the Launchkey keyboard when not capturing all sources
     * @param externalSources The display names of external CoreMIDI sources to capture when not
     *            capturing all sources
     */
    public void configureSources (final boolean allSources, final boolean launchkey, final Set<String> externalSources)
    {
        synchronized (this.midiLock)
        {
            this.captureAllSources = allSources;
            this.captureLaunchkey = launchkey;
            this.enabledExternalSources.clear ();
            if (externalSources != null)
                this.enabledExternalSources.addAll (externalSources);
        }
        this.connectExternalMidi ();
    }


    /**
     * Passively connect to (and disconnect from) external macOS CoreMIDI sources via JNA according
     * to the configured selection. This does not claim Bitwig's exclusive MIDI port locks.
     */
    public void connectExternalMidi ()
    {
        if (!IS_MAC)
            return;

        synchronized (this.midiLock)
        {
            Pointer propDisplayName = null;
            Pointer propName = null;
            Pointer propModel = null;
            CoreFoundation cf = null;
            try
            {
                cf = CoreFoundation.INSTANCE;
                final CoreMIDI cm = CoreMIDI.INSTANCE;

                if (this.midiClient == 0)
                {
                    final Pointer clientName = cf.CFStringCreateWithCString (Pointer.NULL, "LaunchkeyCaptureMidi", K_CF_STRING_ENCODING_UTF8);
                    final IntByReference clientRef = new IntByReference ();
                    try
                    {
                        final int err = cm.MIDIClientCreate (clientName, Pointer.NULL, Pointer.NULL, clientRef);
                        if (err != 0)
                            return;
                        this.midiClient = clientRef.getValue ();
                    }
                    finally
                    {
                        if (clientName != null)
                            cf.CFRelease (clientName);
                    }
                }

                if (this.midiPort == 0)
                {
                    // Keep strong field reference so JNA does not garbage-collect the callback
                    this.readProc = (pktlist, readProcRefCon, srcConnRefCon) -> this.handleMidiPacketList (pktlist);
                    final Pointer portName = cf.CFStringCreateWithCString (Pointer.NULL, "LaunchkeyCaptureIn", K_CF_STRING_ENCODING_UTF8);
                    final IntByReference portRef = new IntByReference ();
                    try
                    {
                        final int err = cm.MIDIInputPortCreate (this.midiClient, portName, this.readProc, Pointer.NULL, portRef);
                        if (err != 0)
                        {
                            this.readProc = null;
                            return;
                        }
                        this.midiPort = portRef.getValue ();
                    }
                    finally
                    {
                        if (portName != null)
                            cf.CFRelease (portName);
                    }
                }

                propDisplayName = cf.CFStringCreateWithCString (Pointer.NULL, "displayName", K_CF_STRING_ENCODING_UTF8);
                propName = cf.CFStringCreateWithCString (Pointer.NULL, "name", K_CF_STRING_ENCODING_UTF8);
                propModel = cf.CFStringCreateWithCString (Pointer.NULL, "model", K_CF_STRING_ENCODING_UTF8);

                final Map<Integer, String> wantedSources = new HashMap<> ();
                final Set<String> liveNames = new LinkedHashSet<> ();
                final long numSources = cm.MIDIGetNumberOfSources ();
                this.lastSourceCount = numSources;
                for (long i = 0; i < numSources; i++)
                {
                    final int src = cm.MIDIGetSource (i);
                    if (src == 0)
                        continue;

                    final String name = getStringProperty (cf, cm, src, propName);
                    final String displayNameRaw = getStringProperty (cf, cm, src, propDisplayName);
                    final String displayName = displayNameRaw.isEmpty () ? name : displayNameRaw;
                    final String model = getStringProperty (cf, cm, src, propModel);

                    if (displayName.isEmpty () || isExcludedSource (displayName, name, model))
                        continue;

                    liveNames.add (displayName);
                    if (this.captureAllSources || this.enabledExternalSources.contains (displayName))
                        wantedSources.put (Integer.valueOf (src), displayName);
                }
                if (!liveNames.isEmpty ())
                    persistKnownSources (liveNames);

                // Disconnect sources that are no longer wanted or no longer present
                final Iterator<Map.Entry<Integer, String>> it = this.connectedSources.entrySet ().iterator ();
                while (it.hasNext ())
                {
                    final Map.Entry<Integer, String> entry = it.next ();
                    if (!wantedSources.containsKey (entry.getKey ()))
                    {
                        cm.MIDIPortDisconnectSource (this.midiPort, entry.getKey ().intValue ());
                        it.remove ();
                    }
                }

                // Connect newly wanted sources
                for (final Map.Entry<Integer, String> entry: wantedSources.entrySet ())
                {
                    final Integer srcObj = entry.getKey ();
                    if (this.connectedSources.containsKey (srcObj))
                        continue;
                    if (cm.MIDIPortConnectSource (this.midiPort, srcObj.intValue (), Pointer.NULL) == 0)
                        this.connectedSources.put (srcObj, entry.getValue ());
                }
            }
            catch (final Throwable ex)
            {
                // Ignore if CoreMIDI is unavailable or fails
            }
            finally
            {
                if (cf != null)
                {
                    if (propDisplayName != null)
                        cf.CFRelease (propDisplayName);
                    if (propName != null)
                        cf.CFRelease (propName);
                    if (propModel != null)
                        cf.CFRelease (propModel);
                }
            }
        }
    }


    /**
     * Re-scan and connect any newly appeared CoreMIDI sources matching the current selection.
     */
    public void ensureExternalMidiConnected ()
    {
        this.connectExternalMidi ();
    }


    /**
     * Disconnect from CoreMIDI sources and dispose native port and client resources.
     */
    public void close ()
    {
        if (!IS_MAC)
            return;

        synchronized (this.midiLock)
        {
            try
            {
                final CoreMIDI cm = CoreMIDI.INSTANCE;
                if (this.midiPort != 0)
                {
                    for (final Integer src: this.connectedSources.keySet ())
                        cm.MIDIPortDisconnectSource (this.midiPort, src.intValue ());
                    cm.MIDIPortDispose (this.midiPort);
                }
                if (this.midiClient != 0)
                    cm.MIDIClientDispose (this.midiClient);
            }
            catch (final Throwable ex)
            {
                // Ignore cleanup errors
            }
            finally
            {
                this.connectedSources.clear ();
                this.midiPort = 0;
                this.midiClient = 0;
                this.readProc = null;
            }
        }
    }


    private static String getStringProperty (final CoreFoundation cf, final CoreMIDI cm, final int obj, final Pointer propertyID)
    {
        if (propertyID == null)
            return "";
        final PointerByReference ref = new PointerByReference ();
        if (cm.MIDIObjectGetStringProperty (obj, propertyID, ref) != 0)
            return "";
        final Pointer str = ref.getValue ();
        if (str == null)
            return "";
        try
        {
            final byte [] buf = new byte [512];
            if (!cf.CFStringGetCString (str, buf, buf.length, K_CF_STRING_ENCODING_UTF8))
                return "";
            int len = 0;
            while (len < buf.length && buf[len] != 0)
                len++;
            return new String (buf, 0, len, StandardCharsets.UTF_8);
        }
        finally
        {
            cf.CFRelease (str);
        }
    }


    private void handleMidiPacketList (final Pointer pktlist)
    {
        if (pktlist == null)
            return;
        try
        {
            final int numPackets = pktlist.getInt (0);
            if (numPackets <= 0 || numPackets > 1024)
                return;

            long offset = 4L;
            for (int p = 0; p < numPackets; p++)
            {
                final int length = pktlist.getShort (offset + 8L) & 0xFFFF;
                if (length < 0 || length > 65535)
                    break;

                int runningStatus = 0;
                int pendingData1 = -1;
                boolean inSysEx = false;
                int skipBytes = 0;

                final long dataBase = offset + 10L;
                for (int i = 0; i < length; i++)
                {
                    final int b = pktlist.getByte (dataBase + i) & 0xFF;

                    // System Real-Time messages (0xF8..0xFF) can appear anywhere and are ignored
                    if (b >= 0xF8)
                        continue;

                    if (b == 0xF0)
                    {
                        inSysEx = true;
                        runningStatus = 0;
                        pendingData1 = -1;
                        skipBytes = 0;
                        continue;
                    }
                    if (b == 0xF7)
                    {
                        inSysEx = false;
                        continue;
                    }
                    if (inSysEx)
                        continue;

                    if (b >= 0xF1 && b <= 0xF6)
                    {
                        runningStatus = 0;
                        pendingData1 = -1;
                        skipBytes = b == 0xF2 ? 2 : (b == 0xF1 || b == 0xF3 ? 1 : 0);
                        continue;
                    }

                    if ((b & 0x80) != 0)
                    {
                        runningStatus = b;
                        pendingData1 = -1;
                        skipBytes = 0;
                        continue;
                    }

                    if (skipBytes > 0)
                    {
                        skipBytes--;
                        continue;
                    }

                    final int cmd = runningStatus & 0xF0;
                    if (cmd == 0xC0 || cmd == 0xD0)
                    {
                        // 2-byte channel messages (Program Change, Channel Pressure) — not needed for note buffer
                        pendingData1 = -1;
                        continue;
                    }

                    if (cmd == 0x80 || cmd == 0x90 || cmd == 0xA0 || cmd == 0xB0 || cmd == 0xE0)
                    {
                        if (pendingData1 < 0)
                        {
                            pendingData1 = b;
                        }
                        else
                        {
                            final int d1 = pendingData1;
                            pendingData1 = -1;
                            if (cmd == 0x80 || cmd == 0x90 || (cmd == 0xB0 && d1 == 64))
                                this.onMidi (runningStatus, d1, b);
                        }
                    }
                }

                // CoreMIDI MIDIPacket structs are 4-byte aligned on ARM64 macOS
                offset = IS_ARM64 ? ((offset + 10L + length + 3L) & ~3L) : (offset + 10L + length);
            }
        }
        catch (final Throwable ex)
        {
            // Ignore malformed packet or native read errors
        }
    }
}

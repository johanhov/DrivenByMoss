// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration.StoppedTempoMatchMode;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.MidiCaptureBuffer;
import de.mossgrabers.controller.novation.launchkey.maxi.view.BrowserView;
import de.mossgrabers.framework.command.trigger.clip.NewCommand;
import de.mossgrabers.framework.daw.IApplication;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.ITransport;
import de.mossgrabers.framework.daw.clip.INoteClip;
import de.mossgrabers.framework.daw.clip.NotePosition;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.daw.data.IDevice;
import de.mossgrabers.framework.daw.data.ISlot;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.IDeviceBank;
import de.mossgrabers.framework.daw.data.bank.IParameterBank;
import de.mossgrabers.framework.daw.data.bank.ISceneBank;
import de.mossgrabers.framework.daw.data.bank.ISlotBank;
import de.mossgrabers.framework.parameter.IParameter;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.utils.StringUtils;


/**
 * Retrospective MIDI capture command for the Launchkey 49 Mk3 Capture MIDI button. When recent
 * notes exist in {@link MidiCaptureBuffer} (from Launchkey keys or configured external CoreMIDI
 * sources), creates a new Launcher clip sized to the phrase and writes all captured notes with
 * velocity, duration, and MPE channel. When transport is stopped and Stopped Tempo Match is
 * enabled, detects steady played tempo and optionally creates both a tempo-stretched clip and the
 * original clip stacked for quick A/B comparison. Falls back to creating an empty clip with
 * overdub when the buffer is empty. Shift+Capture keeps the original NewCommand behavior (empty
 * clip without overdub).
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3CaptureMidiCommand extends NewCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final int        STEPS_PER_BEAT       = 16;
    private static final int        PAGE_STEPS           = 64;
    private static final int        MAX_BARS             = 128;
    private static final int        MAX_SCROLL_ATTEMPTS  = 32;
    private static final double     CHORD_CLUSTER_MS     = 45.0;
    private static final int        MIN_TEMPO_ONSETS     = 6;
    private static final double     MIN_TEMPO_SPAN_MS    = 1500.0;
    private static final double     GRID_SIGMA_BEATS     = 0.08;
    private static final double     ON_GRID_TOL_BEATS    = 0.085;
    private static final double     MIN_ON_GRID_RATIO    = 0.75;
    private static final double     MIN_AVG_RAW_SCORE    = 0.72;
    private static final double     MIN_BPM_DIFF_STRETCH = 2.0;
    private static final File       MUTATE_SCRIPT        = new File (System.getProperty ("user.home"), "Documents/LaunchKey49 controller/scripts/mutate_synth.py");
    private static final Pattern    JSON_OK_PATTERN      = Pattern.compile ("\"ok\"\\s*:\\s*true");
    private static final Pattern    JSON_NAME_PATTERN    = Pattern.compile ("\"presetName\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern    JSON_ERROR_PATTERN   = Pattern.compile ("\"error\"\\s*:\\s*\"([^\"]+)\"");

    private static int              mutateSeq            = 0;

    private final MidiCaptureBuffer captureBuffer;
    private boolean                 longPressed          = false;


    private static final class NoteWrite
    {
        final int    channel;
        final int    localStep;
        final int    pitch;
        final int    velocity;
        final double durationBeats;


        NoteWrite (final int channel, final int localStep, final int pitch, final int velocity, final double durationBeats)
        {
            this.channel = channel;
            this.localStep = localStep;
            this.pitch = pitch;
            this.velocity = velocity;
            this.durationBeats = durationBeats;
        }
    }


    private static final class ClipData
    {
        final Map<Integer, List<NoteWrite>> notesByPage;
        final int                           noteCount;
        final int                           lengthInBeats;
        final int                           bars;
        final String                        clipName;


        ClipData (final Map<Integer, List<NoteWrite>> notesByPage, final int noteCount, final int lengthInBeats, final int bars, final String clipName)
        {
            this.notesByPage = notesByPage;
            this.noteCount = noteCount;
            this.lengthInBeats = lengthInBeats;
            this.bars = bars;
            this.clipName = clipName;
        }
    }


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     * @param captureBuffer The retrospective MIDI capture buffer
     */
    public LaunchkeyMk3CaptureMidiCommand (final IModel model, final LaunchkeyMk3ControlSurface surface, final MidiCaptureBuffer captureBuffer)
    {
        super (model, surface);
        this.captureBuffer = captureBuffer;
    }


    /** {@inheritDoc} */
    @Override
    public void executeNormal (final ButtonEvent event)
    {
        if (event == ButtonEvent.DOWN)
        {
            this.longPressed = false;
            return;
        }

        if (event == ButtonEvent.LONG)
        {
            this.longPressed = true;
            this.triggerSynthMutate ();
            return;
        }

        if (event != ButtonEvent.UP)
            return;

        if (this.longPressed)
        {
            this.longPressed = false;
            return;
        }

        this.captureBuffer.ensureExternalMidiConnected ();

        final List<MidiCaptureBuffer.CapturedNote> phrase = this.captureBuffer.extractLatestPhrase ();
        if (phrase.isEmpty ())
        {
            super.handleExecute (true);
            return;
        }

        final ITrack cursorTrack = this.model.getCursorTrack ();
        if (!cursorTrack.doesExist ())
        {
            this.surface.getDisplay ().notify ("Please select an Instrument track first.");
            return;
        }

        final ITransport transport = this.model.getTransport ();
        final boolean wasPlaying = transport.isPlaying ();
        final double tempo = transport.getTempo () > 0.0 ? transport.getTempo () : 120.0;
        final int beatsPerBar = Math.max (1, (int) Math.round (transport.getQuartersPerMeasure ()));

        final MidiCaptureBuffer.CapturedNote first = phrase.get (0);
        double offsetBeats = 0.0;
        if (first.playingAtStart)
        {
            offsetBeats = first.startBeat % beatsPerBar;
            if (offsetBeats < 0.0)
                offsetBeats += beatsPerBar;
        }

        final StoppedTempoMatchMode matchMode = this.surface.getConfiguration ().getStoppedTempoMatchMode ();
        final Double detectedBpm = !wasPlaying && !first.playingAtStart && matchMode != StoppedTempoMatchMode.OFF ? estimatePlayedTempo (phrase, tempo) : null;

        if (detectedBpm != null)
        {
            final int fromBpm = (int) Math.round (detectedBpm.doubleValue ());
            final int toBpm = (int) Math.round (tempo);
            final ClipData stretchedClip = buildClipData (phrase, detectedBpm.doubleValue (), beatsPerBar, 0.0, "Stretched " + fromBpm + "->" + toBpm);

            if (matchMode == StoppedTempoMatchMode.STRETCH_AND_ORIGINAL)
            {
                final ClipData originalClip = buildClipData (phrase, tempo, beatsPerBar, 0.0, "Original");
                this.findEmptySlotAndWrite (cursorTrack, stretchedClip, false, MAX_SCROLL_ATTEMPTS, () -> this.findEmptySlotAndWrite (cursorTrack, originalClip, false, MAX_SCROLL_ATTEMPTS, () -> this.surface.getDisplay ().notify ("A/B " + fromBpm + "->" + toBpm + " BPM  Stretched+Orig")));
            }
            else
            {
                this.findEmptySlotAndWrite (cursorTrack, stretchedClip, false, MAX_SCROLL_ATTEMPTS, () -> this.surface.getDisplay ().notify ("Captured " + stretchedClip.bars + "b   " + fromBpm + "->" + toBpm + " BPM"));
            }
            return;
        }

        final ClipData normalClip = buildClipData (phrase, tempo, beatsPerBar, offsetBeats, null);
        this.findEmptySlotAndWrite (cursorTrack, normalClip, wasPlaying, MAX_SCROLL_ATTEMPTS, null);
    }


    private static ClipData buildClipData (final List<MidiCaptureBuffer.CapturedNote> phrase, final double effectiveBpm, final int beatsPerBar, final double offsetBeats, final String clipName)
    {
        final double msPerBeat = 60_000.0 / effectiveBpm;
        final MidiCaptureBuffer.CapturedNote first = phrase.get (0);

        double maxEndBeats = 0.0;
        final double [] relStarts = new double [phrase.size ()];
        final double [] durations = new double [phrase.size ()];
        for (int i = 0; i < phrase.size (); i++)
        {
            final MidiCaptureBuffer.CapturedNote note = phrase.get (i);
            final double relStart = Math.max (0.0, offsetBeats + (note.startMs - first.startMs) / msPerBeat);
            final double dur = Math.max (1.0 / STEPS_PER_BEAT, (note.endMs - note.startMs) / msPerBeat);
            relStarts[i] = relStart;
            durations[i] = dur;
            if (relStart + dur > maxEndBeats)
                maxEndBeats = relStart + dur;
        }

        final int bars = Math.max (1, Math.min (MAX_BARS, (int) Math.ceil (maxEndBeats / beatsPerBar)));
        final int lengthInBeats = bars * beatsPerBar;
        final int maxSteps = lengthInBeats * STEPS_PER_BEAT;

        final Map<Integer, List<NoteWrite>> notesByPage = new TreeMap<> ();
        int noteCount = 0;
        for (int i = 0; i < phrase.size (); i++)
        {
            final int totalStep = (int) Math.round (relStarts[i] * STEPS_PER_BEAT);
            if (totalStep < 0 || totalStep >= maxSteps)
                continue;

            final MidiCaptureBuffer.CapturedNote note = phrase.get (i);
            final int channel = Math.max (0, Math.min (15, note.channel));
            final int pitch = Math.max (0, Math.min (127, note.pitch));
            final int velocity = Math.max (1, Math.min (127, note.velocity));
            final int page = totalStep / PAGE_STEPS;
            final int localStep = totalStep % PAGE_STEPS;

            notesByPage.computeIfAbsent (Integer.valueOf (page), k -> new ArrayList<> ()).add (new NoteWrite (channel, localStep, pitch, velocity, durations[i]));
            noteCount++;
        }

        return new ClipData (notesByPage, noteCount, lengthInBeats, bars, clipName);
    }


    private static Double estimatePlayedTempo (final List<MidiCaptureBuffer.CapturedNote> phrase, final double projectBpm)
    {
        // Cluster simultaneous chord notes into rhythmic onset timestamps
        final double [] rawStarts = new double [phrase.size ()];
        for (int i = 0; i < phrase.size (); i++)
            rawStarts[i] = phrase.get (i).startMs;
        Arrays.sort (rawStarts);

        final List<Double> onsets = new ArrayList<> ();
        for (final double t: rawStarts)
        {
            if (onsets.isEmpty () || t - onsets.get (onsets.size () - 1).doubleValue () > CHORD_CLUSTER_MS)
                onsets.add (Double.valueOf (t));
        }

        if (onsets.size () < MIN_TEMPO_ONSETS)
            return null;

        final double t0 = onsets.get (0).doubleValue ();
        final double spanMs = onsets.get (onsets.size () - 1).doubleValue () - t0;
        if (spanMs < MIN_TEMPO_SPAN_MS)
            return null;

        final double minBpm = Math.max (50.0, projectBpm * 0.55);
        final double maxBpm = Math.min (220.0, projectBpm * 1.85);

        double bestBpm = projectBpm;
        double bestWeightedScore = -1.0;

        // Coarse sweep (0.5 BPM)
        for (double bpm = minBpm; bpm <= maxBpm; bpm += 0.5)
        {
            final double score = scoreTempoWeighted (onsets, t0, bpm, projectBpm);
            if (score > bestWeightedScore)
            {
                bestWeightedScore = score;
                bestBpm = bpm;
            }
        }

        // Fine sweep (0.1 BPM) around best candidate
        final double fineStart = Math.max (minBpm, bestBpm - 1.0);
        final double fineEnd = Math.min (maxBpm, bestBpm + 1.0);
        for (double bpm = fineStart; bpm <= fineEnd; bpm += 0.1)
        {
            final double score = scoreTempoWeighted (onsets, t0, bpm, projectBpm);
            if (score > bestWeightedScore)
            {
                bestWeightedScore = score;
                bestBpm = bpm;
            }
        }

        // Confidence check to leave free rubato / loose phrases unstretched
        final double msPerBeat = 60_000.0 / bestBpm;
        int onGridCount = 0;
        final int evalCount = onsets.size () - 1;
        for (int i = 1; i < onsets.size (); i++)
        {
            final double beats = (onsets.get (i).doubleValue () - t0) / msPerBeat;
            if (gridDistance (beats, 0.25) <= ON_GRID_TOL_BEATS)
                onGridCount++;
        }
        final double onGridRatio = onGridCount / (double) evalCount;
        final double avgRawScore = scoreTempoRaw (onsets, t0, bestBpm);

        if (onGridRatio < MIN_ON_GRID_RATIO || avgRawScore < MIN_AVG_RAW_SCORE)
            return null;

        if (Math.abs (bestBpm - projectBpm) < MIN_BPM_DIFF_STRETCH)
            return null;

        return Double.valueOf (bestBpm);
    }


    private static double scoreTempoWeighted (final List<Double> onsets, final double t0, final double bpm, final double projectBpm)
    {
        final double raw = scoreTempoRaw (onsets, t0, bpm);
        final double prior = 1.0 - 0.06 * Math.abs (Math.log (bpm / projectBpm));
        return raw * prior;
    }


    private static double scoreTempoRaw (final List<Double> onsets, final double t0, final double bpm)
    {
        final double msPerBeat = 60_000.0 / bpm;
        final double twoSigmaSq = 2.0 * GRID_SIGMA_BEATS * GRID_SIGMA_BEATS;
        double sum = 0.0;
        for (int i = 1; i < onsets.size (); i++)
        {
            final double beats = (onsets.get (i).doubleValue () - t0) / msPerBeat;
            final double dQ = gridDistance (beats, 1.0);
            final double dE = gridDistance (beats, 0.5);
            final double dS = gridDistance (beats, 0.25);

            final double sQ = 1.00 * Math.exp (-(dQ * dQ) / twoSigmaSq);
            final double sE = 0.92 * Math.exp (-(dE * dE) / twoSigmaSq);
            final double sS = 0.78 * Math.exp (-(dS * dS) / twoSigmaSq);
            sum += Math.max (sQ, Math.max (sE, sS));
        }
        return sum / (onsets.size () - 1);
    }


    private static double gridDistance (final double beats, final double gridUnit)
    {
        final double nearest = Math.round (beats / gridUnit) * gridUnit;
        return Math.abs (beats - nearest);
    }


    private void findEmptySlotAndWrite (final ITrack cursorTrack, final ClipData clipData, final boolean launchOnWrite, final int attemptsLeft, final Runnable onComplete)
    {
        final ISlotBank slotBank = cursorTrack.getSlotBank ();
        final Optional<ISlot> selectedSlot = slotBank.getSelectedItem ();
        final int startIndex = selectedSlot.isEmpty () ? 0 : selectedSlot.get ().getIndex ();
        final Optional<ISlot> slotOpt = slotBank.getEmptySlot (startIndex);
        if (slotOpt.isPresent ())
        {
            this.writeClipToSlot (cursorTrack, slotOpt.get (), clipData, launchOnWrite, onComplete);
            return;
        }

        if (attemptsLeft <= 0)
        {
            this.surface.getDisplay ().notify ("No empty slot found.");
            return;
        }

        final ISceneBank sceneBank = this.model.getCurrentTrackBank ().getSceneBank ();
        if (slotBank.canScrollForwards ())
        {
            slotBank.scrollForwards ();
            if (sceneBank.canScrollForwards ())
                sceneBank.scrollForwards ();
            this.surface.scheduleTask ( () -> this.findEmptySlotAndWrite (cursorTrack, clipData, launchOnWrite, attemptsLeft - 1, onComplete), 80);
        }
        else
        {
            this.model.getProject ().createScene ();
            this.surface.scheduleTask ( () -> {
                slotBank.scrollForwards ();
                if (sceneBank.canScrollForwards ())
                    sceneBank.scrollForwards ();
                this.surface.scheduleTask ( () -> this.findEmptySlotAndWrite (cursorTrack, clipData, launchOnWrite, attemptsLeft - 1, onComplete), 80);
            }, 100);
        }
    }


    private void writeClipToSlot (final ITrack cursorTrack, final ISlot slot, final ClipData clipData, final boolean launchOnWrite, final Runnable onComplete)
    {
        cursorTrack.createClip (slot.getIndex (), clipData.lengthInBeats);
        slot.select ();

        this.surface.scheduleTask ( () -> {
            final INoteClip clip = this.model.getNoteClip (PAGE_STEPS, 128);
            clip.setStepLength (1.0 / STEPS_PER_BEAT);
            if (clipData.clipName != null)
                clip.setName (clipData.clipName);
            for (final Map.Entry<Integer, List<NoteWrite>> entry: clipData.notesByPage.entrySet ())
            {
                clip.scrollToPage (entry.getKey ().intValue ());
                for (final NoteWrite nw: entry.getValue ())
                    clip.setStep (new NotePosition (nw.channel, nw.localStep, nw.pitch), nw.velocity, nw.durationBeats);
            }
            clip.scrollToPage (0);
            if (launchOnWrite)
                slot.launch (true, false);
            if (onComplete != null)
                onComplete.run ();
            else
                this.surface.getDisplay ().notify ("Captured " + clipData.noteCount + " notes (" + clipData.bars + " bar" + (clipData.bars == 1 ? "" : "s") + ")");
        }, 150);
    }


    private void triggerSynthMutate ()
    {
        final ICursorDevice cursorDevice = this.model.getCursorDevice ();
        if (!cursorDevice.doesExist ())
        {
            this.notifyMutate ("Mutate:", "No device");
            return;
        }

        final int seq = ++mutateSeq;
        final IBrowser browser = this.model.getBrowser ();
        if (browser.isActive ())
        {
            final String browserPresetName = normalizePresetStem (browser.getSelectedResult ());
            browser.stopBrowsing (true);
            this.surface.scheduleTask ( () -> this.selectInstrumentAndMutate (seq, cursorDevice, browserPresetName), 350);
            return;
        }

        this.selectInstrumentAndMutate (seq, cursorDevice, "");
    }


    private void selectInstrumentAndMutate (final int seq, final ICursorDevice cursorDevice, final String fallbackPresetName)
    {
        if (seq != mutateSeq)
            return;

        if (!cursorDevice.isPinned ())
        {
            final IDeviceBank bank = cursorDevice.getDeviceBank ();
            for (int i = 0; i < bank.getPageSize (); i++)
            {
                final IDevice d = bank.getItem (i);
                if (d.doesExist () && d.isEnabled () && d.isInstrument ())
                {
                    if (!d.getName ().equals (cursorDevice.getName ()))
                    {
                        d.select ();
                        this.surface.scheduleTask ( () -> this.startMutateWorker (seq, cursorDevice, fallbackPresetName), 100);
                        return;
                    }
                    break;
                }
            }
        }

        this.startMutateWorker (seq, cursorDevice, fallbackPresetName);
    }


    private void startMutateWorker (final int seq, final ICursorDevice cursorDevice, final String fallbackPresetName)
    {
        if (seq != mutateSeq)
            return;

        final String deviceName = cursorDevice.getName () == null ? "" : cursorDevice.getName ().trim ();
        final String devLower = deviceName.toLowerCase (Locale.ROOT);
        final boolean isDeepSynth = devLower.contains ("zebra3") || devLower.contains ("zebra 3")
            || devLower.contains ("zebralette3") || devLower.contains ("zebralette 3")
            || devLower.contains ("zebrahz") || devLower.contains ("zebra hz")
            || devLower.contains ("diva")
            || devLower.contains ("hive")
            || devLower.contains ("repro-1") || devLower.contains ("repro 1") || devLower.contains ("repro1")
            || devLower.contains ("repro-5") || devLower.contains ("repro 5") || devLower.contains ("repro5")
            || devLower.contains ("noisy2") || devLower.contains ("noisy 2")
            || devLower.contains ("phaseplant") || devLower.contains ("phase plant")
            || devLower.contains ("ctrl-e") || devLower.contains ("ctrle");
        if (!isDeepSynth)
        {
            this.mutateMacrosFallback (cursorDevice, deviceName);
            return;
        }

        String presetName = cursorDevice.getPresetName () == null ? "" : cursorDevice.getPresetName ().trim ();
        if (presetName.isEmpty () && fallbackPresetName != null)
            presetName = fallbackPresetName.trim ();
        if (presetName.isEmpty ())
        {
            this.mutateMacrosFallback (cursorDevice, deviceName);
            return;
        }

        final File scriptFile = resolveMutateScript ();
        if (scriptFile == null || !scriptFile.isFile ())
        {
            this.mutateMacrosFallback (cursorDevice, deviceName);
            return;
        }

        final String presetsRoot = LaunchkeyMk3LoopCommand.resolveUserPresetsDir ().getAbsolutePath ();
        final String amount = this.surface.getConfiguration ().getSynthMutateAmount ();
        final AtomicReference<String> resultRef = new AtomicReference<> (null);
        final String targetPreset = presetName;

        this.notifyMutate ("Mutating...", targetPreset);

        final Thread worker = new Thread ( () -> this.runMutateScript (resultRef, scriptFile, deviceName, targetPreset, presetsRoot, amount), "Launchkey-SynthMutate");
        worker.setDaemon (true);
        worker.start ();

        this.pollMutateWorker (seq, cursorDevice, resultRef, 50);
    }


    private static File resolveMutateScript ()
    {
        // Local dev override takes priority when present
        if (MUTATE_SCRIPT.isFile ())
            return MUTATE_SCRIPT;

        try (final InputStream in = LaunchkeyMk3CaptureMidiCommand.class.getResourceAsStream ("/scripts/mutate_synth.py"))
        {
            if (in == null)
                return null;
            final byte [] bundled = in.readAllBytes ();
            final File tempFile = new File (System.getProperty ("java.io.tmpdir"), "launchkey49_mutate_synth.py");
            boolean needsWrite = !tempFile.isFile () || tempFile.length () != bundled.length;
            if (!needsWrite)
            {
                final byte [] existing = Files.readAllBytes (tempFile.toPath ());
                needsWrite = !Arrays.equals (existing, bundled);
            }
            if (needsWrite)
                Files.write (tempFile.toPath (), bundled);
            return tempFile;
        }
        catch (final IOException ex)
        {
            return null;
        }
    }


    private void runMutateScript (final AtomicReference<String> resultRef, final File scriptFile, final String deviceName, final String presetName, final String presetsRoot, final String amount)
    {
        try
        {
            final ProcessBuilder pb = new ProcessBuilder (
                "/usr/bin/python3",
                scriptFile.getAbsolutePath (),
                "--synth", deviceName,
                "--preset", presetName,
                "--presets-dir", presetsRoot,
                "--amount", amount
            );
            pb.redirectErrorStream (true);
            final Process proc = pb.start ();
            final StringBuilder output = new StringBuilder ();
            try (final BufferedReader reader = new BufferedReader (new InputStreamReader (proc.getInputStream (), StandardCharsets.UTF_8)))
            {
                String line;
                while ((line = reader.readLine ()) != null)
                    output.append (line).append ('\n');
            }
            final int exitCode = proc.waitFor ();

            final String text = output.toString ().trim ();
            if (exitCode == 0 && JSON_OK_PATTERN.matcher (text).find ())
            {
                final Matcher nm = JSON_NAME_PATTERN.matcher (text);
                if (nm.find ())
                {
                    resultRef.set ("OK:" + nm.group (1));
                    return;
                }
            }

            final Matcher em = JSON_ERROR_PATTERN.matcher (text);
            final String errMsg = em.find () ? em.group (1) : (text.isEmpty () ? "Failed" : text);
            resultRef.set ("ERR:" + errMsg);
        }
        catch (final Exception ex)
        {
            final String msg = ex.getMessage () == null ? "Script error" : ex.getMessage ();
            resultRef.set ("ERR:" + msg);
        }
    }


    private void pollMutateWorker (final int seq, final ICursorDevice cursorDevice, final AtomicReference<String> resultRef, final int ticksLeft)
    {
        if (seq != mutateSeq)
            return;

        final String result = resultRef.get ();
        if (result != null)
        {
            if (result.startsWith ("OK:"))
            {
                final String newPresetName = result.substring (3);
                this.surface.scheduleTask ( () -> this.loadMutatedPresetViaBrowser (seq, cursorDevice, newPresetName), 850);
            }
            else
            {
                this.mutateMacrosFallback (cursorDevice, cursorDevice.getName () == null ? "" : cursorDevice.getName ().trim ());
            }
            return;
        }

        if (ticksLeft <= 0)
        {
            this.notifyMutate ("Mutate error:", "Timeout");
            return;
        }

        this.surface.scheduleTask ( () -> this.pollMutateWorker (seq, cursorDevice, resultRef, ticksLeft - 1), 100);
    }


    private void mutateMacrosFallback (final ICursorDevice cursorDevice, final String deviceName)
    {
        final IParameterBank paramBank = cursorDevice.getParameterBank ();
        final String [] unsafe = { "vol", "gain", "level", "out", "master", "pan", "tune", "pitch", "transpose", "semi", "oct", "bypass", "mute", "solo" };
        final List<Integer> eligible = new ArrayList<> ();
        for (int i = 0; i < paramBank.getPageSize (); i++)
        {
            final IParameter p = paramBank.getItem (i);
            if (!p.doesExist ())
                continue;
            final String name = p.getName () == null ? "" : p.getName ().trim ().toLowerCase (Locale.ROOT);
            if (name.isEmpty ())
                continue;
            boolean skip = false;
            for (final String tok: unsafe)
            {
                if (name.contains (tok))
                {
                    skip = true;
                    break;
                }
            }
            if (!skip)
                eligible.add (Integer.valueOf (i));
        }

        if (eligible.isEmpty ())
        {
            this.notifyMutate ("Mutate:", "No macros");
            return;
        }

        final String amount = this.surface.getConfiguration ().getSynthMutateAmount ();
        final double prob;
        final double sigma;
        if ("subtle".equals (amount))
        {
            prob = 0.50;
            sigma = 0.08;
        }
        else if ("wild".equals (amount))
        {
            prob = 0.95;
            sigma = 0.42;
        }
        else
        {
            prob = 0.70;
            sigma = 0.17;
        }

        final Random rng = new Random ();
        final List<Integer> chosen = new ArrayList<> ();
        for (final Integer idx: eligible)
        {
            if (rng.nextDouble () < prob)
                chosen.add (idx);
        }
        final int minCount = Math.min (2, eligible.size ());
        while (chosen.size () < minCount)
        {
            final Integer pick = eligible.get (rng.nextInt (eligible.size ()));
            if (!chosen.contains (pick))
                chosen.add (pick);
        }

        final int maxVal = Math.max (1, this.model.getValueChanger ().getUpperBound () - 1);
        int changed = 0;
        for (final Integer idx: chosen)
        {
            final IParameter p = paramBank.getItem (idx.intValue ());
            final double origNorm = p.getValue () / (double) maxVal;
            double delta = rng.nextGaussian () * sigma;
            if (Math.abs (delta) < 0.03)
                delta = rng.nextBoolean () ? 0.05 : -0.05;
            final double newNorm = Math.max (0.0, Math.min (1.0, origNorm + delta));
            final int newInt = (int) Math.round (newNorm * maxVal);
            if (newInt != p.getValue ())
            {
                p.setValue (newInt);
                changed++;
            }
        }

        final String label = deviceName == null || deviceName.isEmpty () ? "Device" : deviceName;
        this.notifyMutate ("Macro Mutate:", changed > 0 ? label : "No change");
    }


    private void loadMutatedPresetViaBrowser (final int seq, final ICursorDevice cursorDevice, final String newPresetName)
    {
        if (seq != mutateSeq)
            return;

        final IBrowser browser = this.model.getBrowser ();
        BrowserView.setSuppressAutoInit (true);
        browser.replace (cursorDevice);

        this.surface.scheduleTask ( () -> {
            if (seq != mutateSeq)
            {
                BrowserView.setSuppressAutoInit (false);
                return;
            }
            final IApplication app = this.model.getApplication ();
            app.invokeAction ("focus_browser_search_field");
            app.invokeAction ("Select All");
            app.invokeAction ("Delete character to left of cursor");
            app.invokeAction ("select_quick_source9");

            this.surface.scheduleTask ( () -> {
                if (seq != mutateSeq)
                {
                    BrowserView.setSuppressAutoInit (false);
                    return;
                }
                this.typeTextChunkAsync (seq, newPresetName, 0, () -> this.surface.scheduleTask ( () -> this.waitForMutatedPresetAndCommit (seq, browser, app, newPresetName, 6), 350));
            }, 120);
        }, 350);
    }


    private void typeTextChunkAsync (final int seq, final String text, final int offset, final Runnable onDone)
    {
        if (seq != mutateSeq)
        {
            BrowserView.setSuppressAutoInit (false);
            return;
        }
        final int maxChunk = 16;
        if (offset >= text.length ())
        {
            this.surface.scheduleTask (onDone, 40);
            return;
        }
        final int end = Math.min (offset + maxChunk, text.length ());
        LaunchkeyMk3ArrowCommand.sendMacUnicodeText (text.substring (offset, end));
        this.surface.scheduleTask ( () -> this.typeTextChunkAsync (seq, text, end, onDone), 25);
    }


    private void waitForMutatedPresetAndCommit (final int seq, final IBrowser browser, final IApplication app, final String newPresetName, final int attemptsLeft)
    {
        if (seq != mutateSeq)
        {
            BrowserView.setSuppressAutoInit (false);
            return;
        }
        app.invokeAction ("focus_file_list");

        this.surface.scheduleTask ( () -> {
            if (seq != mutateSeq)
            {
                BrowserView.setSuppressAutoInit (false);
                return;
            }
            final String selected = normalizePresetStem (browser.getSelectedResult ());
            if (selected.equalsIgnoreCase (newPresetName))
            {
                try
                {
                    browser.stopBrowsing (true);
                }
                finally
                {
                    BrowserView.setSuppressAutoInit (false);
                }
                this.notifyMutate ("Mutated:", newPresetName);
            }
            else if (attemptsLeft > 0)
            {
                this.surface.scheduleTask ( () -> this.waitForMutatedPresetAndCommit (seq, browser, app, newPresetName, attemptsLeft - 1), 400);
            }
            else
            {
                try
                {
                    browser.stopBrowsing (false);
                }
                finally
                {
                    BrowserView.setSuppressAutoInit (false);
                }
                this.notifyMutate ("Mutate failed:", "Not indexed");
            }
        }, 200);
    }


    private static String normalizePresetStem (final String value)
    {
        if (value == null)
            return "";
        final String trimmed = value.trim ();
        if (trimmed.toLowerCase (Locale.ROOT).endsWith (".bwpreset"))
            return trimmed.substring (0, trimmed.length () - 9);
        return trimmed;
    }


    private void notifyMutate (final String line1, final String line2)
    {
        this.surface.getDisplay ().notify (StringUtils.pad (StringUtils.shortenAndFixASCII (line1, 16), 16) + StringUtils.shortenAndFixASCII (line2, 16));
    }
}

// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration.StoppedTempoMatchMode;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.MidiCaptureBuffer;
import de.mossgrabers.framework.command.trigger.clip.NewCommand;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.ITransport;
import de.mossgrabers.framework.daw.clip.INoteClip;
import de.mossgrabers.framework.daw.clip.NotePosition;
import de.mossgrabers.framework.daw.data.ISlot;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.ISceneBank;
import de.mossgrabers.framework.daw.data.bank.ISlotBank;
import de.mossgrabers.framework.utils.ButtonEvent;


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

    private final MidiCaptureBuffer captureBuffer;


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
        if (event != ButtonEvent.UP)
            return;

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
}

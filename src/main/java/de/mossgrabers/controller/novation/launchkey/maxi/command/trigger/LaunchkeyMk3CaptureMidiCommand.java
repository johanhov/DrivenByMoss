// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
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
 * notes exist in {@link MidiCaptureBuffer} (from Launchkey keys or Osmose CE 61), creates a new
 * Launcher clip sized to the phrase and writes all captured notes with velocity, duration, and MPE
 * channel. Falls back to creating an empty clip with overdub when the buffer is empty.
 * Shift+Capture keeps the original NewCommand behavior (empty clip without overdub).
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3CaptureMidiCommand extends NewCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final int        STEPS_PER_BEAT      = 16;
    private static final int        PAGE_STEPS          = 64;
    private static final int        MAX_BARS            = 128;
    private static final int        MAX_SCROLL_ATTEMPTS = 32;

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
        final double msPerBeat = 60_000.0 / tempo;

        final MidiCaptureBuffer.CapturedNote first = phrase.get (0);
        double offsetBeats = 0.0;
        if (first.playingAtStart)
        {
            offsetBeats = first.startBeat % beatsPerBar;
            if (offsetBeats < 0.0)
                offsetBeats += beatsPerBar;
        }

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

        this.findEmptySlotAndWrite (cursorTrack, notesByPage, noteCount, lengthInBeats, bars, wasPlaying, MAX_SCROLL_ATTEMPTS);
    }


    private void findEmptySlotAndWrite (final ITrack cursorTrack, final Map<Integer, List<NoteWrite>> notesByPage, final int noteCount, final int lengthInBeats, final int bars, final boolean wasPlaying, final int attemptsLeft)
    {
        final ISlotBank slotBank = cursorTrack.getSlotBank ();
        final Optional<ISlot> selectedSlot = slotBank.getSelectedItem ();
        final int startIndex = selectedSlot.isEmpty () ? 0 : selectedSlot.get ().getIndex ();
        final Optional<ISlot> slotOpt = slotBank.getEmptySlot (startIndex);
        if (slotOpt.isPresent ())
        {
            this.writeClipToSlot (cursorTrack, slotOpt.get (), notesByPage, noteCount, lengthInBeats, bars, wasPlaying);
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
            this.surface.scheduleTask ( () -> this.findEmptySlotAndWrite (cursorTrack, notesByPage, noteCount, lengthInBeats, bars, wasPlaying, attemptsLeft - 1), 80);
        }
        else
        {
            this.model.getProject ().createScene ();
            this.surface.scheduleTask ( () -> {
                slotBank.scrollForwards ();
                if (sceneBank.canScrollForwards ())
                    sceneBank.scrollForwards ();
                this.surface.scheduleTask ( () -> this.findEmptySlotAndWrite (cursorTrack, notesByPage, noteCount, lengthInBeats, bars, wasPlaying, attemptsLeft - 1), 80);
            }, 100);
        }
    }


    private void writeClipToSlot (final ITrack cursorTrack, final ISlot slot, final Map<Integer, List<NoteWrite>> notesByPage, final int noteCount, final int lengthInBeats, final int bars, final boolean wasPlaying)
    {
        cursorTrack.createClip (slot.getIndex (), lengthInBeats);
        slot.select ();

        this.surface.scheduleTask ( () -> {
            final INoteClip clip = this.model.getNoteClip (PAGE_STEPS, 128);
            clip.setStepLength (1.0 / STEPS_PER_BEAT);
            for (final Map.Entry<Integer, List<NoteWrite>> entry: notesByPage.entrySet ())
            {
                clip.scrollToPage (entry.getKey ().intValue ());
                for (final NoteWrite nw: entry.getValue ())
                    clip.setStep (new NotePosition (nw.channel, nw.localStep, nw.pitch), nw.velocity, nw.durationBeats);
            }
            clip.scrollToPage (0);
            if (wasPlaying)
                slot.launch (true, false);
            this.surface.getDisplay ().notify ("Captured " + noteCount + " notes (" + bars + " bar" + (bars == 1 ? "" : "s") + ")");
        }, 150);
    }
}

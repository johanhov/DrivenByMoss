// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.view;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.controller.color.ColorManager;
import de.mossgrabers.framework.controller.grid.IPadGrid;
import de.mossgrabers.framework.controller.grid.LightInfo;
import de.mossgrabers.framework.daw.DAWColor;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.IScene;
import de.mossgrabers.framework.daw.data.ISlot;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.ISceneBank;
import de.mossgrabers.framework.daw.data.bank.ISlotBank;
import de.mossgrabers.framework.daw.data.bank.ITrackBank;
import de.mossgrabers.framework.mode.Modes;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.utils.Pair;
import de.mossgrabers.framework.view.AbstractSessionView;
import de.mossgrabers.framework.view.Views;


/**
 * The Session view.
 *
 * @author Jürgen Moßgraber
 */
public class SessionView extends AbstractSessionView<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    /** Modes which can take over the first row of pads. */
    public static final List<Modes> PAD_MODES = List.of (Modes.REC_ARM, Modes.TRACK_SELECT, Modes.MUTE, Modes.SOLO, Modes.STOP_CLIP);

    private Modes                   padMode              = null;
    private boolean                 isAltSceneOnDown     = false;
    private final Set<Integer>      pendingPlayingNotes  = new HashSet<> ();
    private final Set<Integer>      retriggeredNotes     = new HashSet<> ();
    private final Set<Integer>      scene1StoppedNotes   = new HashSet<> ();


    /**
     * Constructor.
     *
     * @param surface The surface
     * @param model The model
     */
    public SessionView (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        super ("Session", surface, model, 2, 8, true);

        final LightInfo isRecording = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED, false);
        final LightInfo isRecordingQueued = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO, true);
        final LightInfo isPlaying = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_SPRING, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN, false);
        final LightInfo isPlayingQueued = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_SPRING, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN, true);
        final LightInfo isStopQueued = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_SPRING, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN, true);
        final LightInfo hasContent = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER, -1, false);
        final LightInfo noContent = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK, -1, false);
        final LightInfo recArmed = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO, -1, false);
        final LightInfo isMuted = new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO, -1, false);
        this.setColors (isRecording, isRecordingQueued, isPlaying, isPlayingQueued, isStopQueued, hasContent, noContent, recArmed, isMuted);
    }


    /** {@inheritDoc} */
    @Override
    public void drawGrid ()
    {
        final boolean controlModeIsOff = this.padMode == null;
        this.rows = controlModeIsOff ? 2 : 1;

        super.drawGrid ();

        if (controlModeIsOff)
            return;

        final ITrackBank tb = this.model.getCurrentTrackBank ();
        final IPadGrid pads = this.surface.getPadGrid ();
        for (int x = 0; x < this.columns; x++)
        {
            final ITrack track = tb.getItem (x);
            if (!track.doesExist ())
            {
                pads.lightEx (x, 1, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK);
                continue;
            }

            switch (this.padMode)
            {
                case REC_ARM:
                    pads.lightEx (x, 1, track.isRecArm () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO);
                    break;
                case TRACK_SELECT:
                    pads.lightEx (x, 1, track.isSelected () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_WHITE : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO);
                    break;
                case MUTE:
                    pads.lightEx (x, 1, track.isMute () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_LO);
                    break;
                case SOLO:
                    pads.lightEx (x, 1, track.isSolo () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_LO);
                    break;
                case STOP_CLIP:
                    pads.lightEx (x, 1, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ROSE);
                    break;
                default:
                    // Unused
                    break;
            }
        }
    }


    /** {@inheritDoc} */
    @Override
    public void onGridNote (final int note, final int velocity)
    {
        final Pair<Integer, Integer> padPos = this.getPad (note);
        final int row = padPos.getValue ().intValue ();
        final int column = padPos.getKey ().intValue ();

        if (row == 0 || this.padMode == null)
        {
            final ITrack track = this.model.getCurrentTrackBank ().getItem (column);

            // Stop clip with normal stop button
            if (this.isButtonCombination (ButtonID.STOP))
            {
                track.stop (false);
                return;
            }

            // Use Undo button for delete
            if (this.isButtonCombination (ButtonID.UNDO))
            {
                track.getSlotBank ().getItem (row).remove ();
                return;
            }

            final ISlot slot = track.getSlotBank ().getItem (row);
            final Integer noteKey = Integer.valueOf (note);
            if (velocity == 0)
            {
                if (this.scene1StoppedNotes.remove (noteKey))
                    return;
                if (this.retriggeredNotes.remove (noteKey))
                {
                    slot.launch (false, false);
                    return;
                }
            }
            else if (this.isButtonCombination (ButtonID.SCENE1))
            {
                if (this.surface.getConfiguration ().isStopPlayingClipOnPress ())
                {
                    this.retriggeredNotes.add (noteKey);
                    this.retriggerSlot (slot, false);
                }
                else
                {
                    this.scene1StoppedNotes.add (noteKey);
                    track.stop (false);
                }
                return;
            }

            if (!this.isAlternateFunction ())
            {
                if (velocity != 0 && (slot.isPlaying () || slot.isPlayingQueued ()))
                {
                    this.pendingPlayingNotes.add (noteKey);
                    return;
                }
                if (velocity == 0 && this.pendingPlayingNotes.remove (noteKey))
                {
                    if (this.surface.getConfiguration ().isStopPlayingClipOnPress ())
                        track.stop (false);
                    else
                    {
                        this.retriggerSlot (slot, false);
                        slot.launch (false, false);
                    }
                    return;
                }
            }

            super.onGridNote (note, velocity);
        }
        else if (velocity != 0)
            this.handleFirstRowModes (column);
    }


    /** {@inheritDoc} */
    @Override
    public void onGridNoteLongPress (final int note)
    {
        final Pair<Integer, Integer> padPos = this.getPad (note);
        final int row = padPos.getValue ().intValue ();
        final int column = padPos.getKey ().intValue ();
        if (row == 0 || this.padMode == null)
        {
            final Integer noteKey = Integer.valueOf (note);
            if (this.pendingPlayingNotes.remove (noteKey))
            {
                final ITrack track = this.model.getCurrentTrackBank ().getItem (column);
                if (this.surface.getConfiguration ().isStopPlayingClipOnPress ())
                {
                    this.retriggeredNotes.add (noteKey);
                    this.retriggerSlot (track.getSlotBank ().getItem (row), this.isAlternateFunction ());
                }
                else
                    track.stop (false);
                return;
            }
            super.onGridNoteLongPress (note);
        }
    }


    private void retriggerSlot (final ISlot slot, final boolean isAlternate)
    {
        if (this.doSelectClipOnLaunch ())
            slot.select ();
        slot.launch (true, isAlternate);
    }


    /** {@inheritDoc} */
    @Override
    protected boolean handleButtonCombinations (final ITrack track, final ISlot slot)
    {
        if (super.handleButtonCombinations (track, slot))
            return true;

        if (this.isButtonCombination (ButtonID.PLAY))
        {
            track.returnToArrangement ();
            return true;
        }

        return false;
    }


    /** {@inheritDoc} */
    @Override
    public void onButton (final ButtonID buttonID, final ButtonEvent event, final int velocity)
    {
        final ISceneBank sceneBank = this.model.getCurrentTrackBank ().getSceneBank ();

        if (buttonID == ButtonID.ARROW_UP || buttonID == ButtonID.ARROW_DOWN)
        {
            if (event != ButtonEvent.UP)
                return;

            if (buttonID == ButtonID.ARROW_UP)
                sceneBank.scrollBackwards ();
            else
                sceneBank.scrollForwards ();

            return;
        }

        if (!ButtonID.isSceneButton (buttonID))
            return;

        final int index = buttonID.ordinal () - ButtonID.SCENE1.ordinal ();

        if (event == ButtonEvent.DOWN)
        {
            if (index == 1)
                this.surface.getViewManager ().setActive (Views.CONTROL);
            else
                this.isAltSceneOnDown = this.isAlternateFunction ();
            return;
        }

        if (event == ButtonEvent.UP)
        {
            final boolean isAlternate = this.isAlternateFunction () || this.isAltSceneOnDown;
            this.isAltSceneOnDown = false;
            final IScene scene = sceneBank.getItem (index);
            scene.select ();
            scene.launch (true, isAlternate);
        }
    }


    /** {@inheritDoc} */
    @Override
    public int getButtonColor (final ButtonID buttonID)
    {
        final ISceneBank sceneBank = this.model.getSceneBank ();
        final ColorManager colorManager = this.model.getColorManager ();

        if (buttonID == ButtonID.ARROW_UP || buttonID == ButtonID.ARROW_DOWN)
        {
            final boolean isOn = buttonID == ButtonID.ARROW_UP ? sceneBank.canScrollPageBackwards () : sceneBank.canScrollPageForwards ();
            return isOn ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO;
        }

        if (!ButtonID.isSceneButton (buttonID))
            return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK;

        if (buttonID == ButtonID.SCENE1)
            return colorManager.getColorIndex (getSceneColor (sceneBank.getItem (0)));

        // SCENE 2

        if (this.padMode == null)
            return colorManager.getColorIndex (getSceneColor (sceneBank.getItem (1)));

        switch (this.padMode)
        {
            case REC_ARM:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI;
            case TRACK_SELECT:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_WHITE;
            case MUTE:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_HI;
            case SOLO:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_HI;
            case STOP_CLIP:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ROSE;
            default:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK;
        }
    }


    /** {@inheritDoc} */
    @Override
    protected Pair<Integer, Integer> getPad (final int note)
    {
        final Pair<Integer, Integer> pad = super.getPad (note);
        if (this.padMode != null)
            pad.setValue (Integer.valueOf (pad.getValue ().intValue () == 0 ? -1 : 0));
        return pad;
    }


    /**
     * Get the pad mode.
     *
     * @return The pad mode
     */
    public Modes getPadMode ()
    {
        return this.padMode;
    }


    /**
     * Set the pad mode.
     *
     * @param padMode The pad mode
     */
    public void setPadMode (final Modes padMode)
    {
        this.padMode = padMode;
    }


    /**
     * Execute the functions of row 1 if active.
     *
     * @param column The column of the pressed pad
     */
    private void handleFirstRowModes (final int column)
    {
        final ITrack track = this.model.getCurrentTrackBank ().getItem (column);
        switch (this.padMode)
        {
            case REC_ARM:
                track.toggleRecArm ();
                break;
            case TRACK_SELECT:
                this.selectTrack (column);
                break;
            case MUTE:
                track.toggleMute ();
                break;
            case SOLO:
                track.toggleSolo ();
                break;
            case STOP_CLIP:
                track.stop (false);
                break;
            default:
                // Unused
                break;
        }
    }


    private static String getSceneColor (final IScene scene)
    {
        if (scene.doesExist ())
            return scene.isSelected () ? AbstractSessionView.COLOR_SELECTED_SCENE : AbstractSessionView.COLOR_SCENE;
        return AbstractSessionView.COLOR_SCENE_OFF;
    }


    /** {@inheritDoc} */
    @Override
    protected void drawSessionGrid (final boolean ignoreFlipCheck)
    {
        final boolean flipSession = this.surface.getConfiguration ().isFlipSession ();
        final ITrackBank tb = this.model.getCurrentTrackBank ();
        final IPadGrid padGrid = this.surface.getPadGrid ();
        for (int x = 0; x < this.columns; x++)
        {
            final ITrack track = tb.getItem (x);
            final ISlotBank slotBank = track.getSlotBank ();
            for (int y = 0; y < this.rows; y++)
            {
                final LightInfo color = this.getTrackPadColor (track, slotBank.getItem (y));
                final int padX = flipSession ? y : x;
                final int padY = (flipSession ? x : y) + this.getYOffset ();
                padGrid.lightEx (padX, padY, color.getColor (), color.getBlinkColor (), color.isFast ());
            }
        }
    }


    private LightInfo getTrackPadColor (final ITrack track, final ISlot slot)
    {
        if (slot.isRecordingQueued ())
            return this.clipColorIsRecordingQueued;

        if (slot.isRecording ())
            return this.clipColorIsRecording;

        final int rawTrackColor = LaunchkeyMk3ColorManager.toLaunchkeyColorIndex (track.getColor ());
        final int trackPlayColor = rawTrackColor > 0 ? rawTrackColor : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN;

        if (slot.isPlayingQueued () || slot.isStopQueued ())
            return new LightInfo (LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK, trackPlayColor, true);

        if (slot.isPlaying ())
            return new LightInfo (trackPlayColor, trackPlayColor, false);

        if (slot.hasContent ())
        {
            if (slot.isMuted ())
                return new LightInfo (this.clipColorIsMuted.getColor (), -1, false);
            final int slotColor = LaunchkeyMk3ColorManager.toLaunchkeyColorIndex (slot.getColor ());
            final int blinkColor = this.clipColorHasContent.getBlinkColor ();
            final int color = this.useClipColor && slotColor > 0 ? slotColor : (rawTrackColor > 0 ? rawTrackColor : this.clipColorHasContent.getColor ());
            return new LightInfo (color, slot.isSelected () ? blinkColor : -1, this.clipColorHasContent.isFast ());
        }

        return slot.doesExist () && track.isRecArm () && this.surface.getConfiguration ().isDrawRecordStripe () ? this.clipColorIsRecArmed : this.clipColorHasNoContent;
    }


    /** {@inheritDoc} */
    @Override
    protected boolean isAlternateFunction ()
    {
        if (this.surface.isPressed (ButtonID.METRONOME))
        {
            this.surface.setTriggerConsumed (ButtonID.METRONOME);
            return true;
        }
        if (this.surface.isPressed (ButtonID.REPEAT))
        {
            this.surface.setTriggerConsumed (ButtonID.REPEAT);
            return true;
        }
        return false;
    }
}
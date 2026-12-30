// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration.FaderButtonMode;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.command.core.TriggerCommand;
import de.mossgrabers.framework.command.trigger.track.RecArmCommand;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.daw.data.ICursorTrack;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.IParameterBank;
import de.mossgrabers.framework.mode.Modes;
import de.mossgrabers.framework.parameter.IParameter;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.utils.StringUtils;


/**
 * Command to trigger the 8 fader buttons for track select, record arm, or device macro peek/reset.
 *
 * @author Jürgen Moßgraber
 */
public class ButtonAreaCommand extends AbstractTriggerCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final int [] MACRO_COLORS =
    {
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CYAN_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLUE_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ORCHID_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_PINK_HI
    };

    private static final int [] MACRO_COLORS_DIM =
    {
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CYAN,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLUE,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ORCHID,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_PINK
    };

    private static final int        MODIFIED_TOLERANCE        = 2;
    private static final int []     baselineValues            = new int [8];
    private static final boolean [] baselineValid             = new boolean [8];
    private static final boolean [] userMoved                 = new boolean [8];
    private static final long []    resetCaptureDeadlineMs    = new long [8];
    private static final int []     abTweakedValues           = new int [8];
    private static final boolean [] abTweakedValid            = new boolean [8];
    private static final boolean [] abTweakedMoved            = new boolean [8];
    private static boolean          abShowingOriginal         = false;
    private static String           lastDeviceContext         = null;
    private static String           lastBrowserPreset         = null;

    private static FaderButtonMode  mode                      = FaderButtonMode.SELECT;
    private static boolean          toggleLongPressed         = false;

    private final int               column;
    private final TriggerCommand    recArmCommand;
    private boolean                 longPressed               = false;


    /**
     * Constructor.
     *
     * @param column The column of the button (0-7)
     * @param model The model
     * @param surface The surface
     */
    public ButtonAreaCommand (final int column, final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);

        this.column = column;
        this.recArmCommand = new RecArmCommand<> (column, model, surface);
    }


    /** {@inheritDoc} */
    @Override
    public void execute (final ButtonEvent event, final int velocity)
    {
        if (isMacroActive (this.surface, this.model))
        {
            if (event == ButtonEvent.DOWN)
            {
                this.longPressed = false;
            }
            else if (event == ButtonEvent.LONG)
            {
                this.longPressed = true;
                final IParameter param = this.model.getCursorDevice ().getParameterBank ().getItem (this.column);
                if (param.doesExist ())
                {
                    abShowingOriginal = false;
                    restoreMacro (this.column, param);
                    this.notifyMacro (param.getName (16), "Reset");
                }
                else
                {
                    this.notifyMacro ("Macro " + (this.column + 1), "(Empty)");
                }
            }
            else if (event == ButtonEvent.UP && !this.longPressed)
            {
                final IParameter param = this.model.getCursorDevice ().getParameterBank ().getItem (this.column);
                if (param.doesExist ())
                    this.notifyMacro (param.getName (16), param.getDisplayedValue (16));
                else
                    this.notifyMacro ("Macro " + (this.column + 1), "(Empty)");
            }
            return;
        }

        if (this.surface.isPressed (ButtonID.UNDO))
        {
            if (event == ButtonEvent.DOWN)
            {
                this.getColumnTrack ().remove ();
                this.surface.setTriggerConsumed (ButtonID.UNDO);
            }
            return;
        }

        if (mode == FaderButtonMode.REC_ARM)
            this.recArmCommand.execute (event, velocity);
        else if (event == ButtonEvent.DOWN)
            this.getColumnTrack ().selectOrExpandGroup ();
    }


    private void notifyMacro (final String line1, final String line2)
    {
        this.surface.getDisplay ().notify (StringUtils.pad (StringUtils.shortenAndFixASCII (line1, 16), 16) + StringUtils.shortenAndFixASCII (line2, 16));
    }


    /**
     * Mark a macro slot as physically moved by the user since the last preset/device/page load.
     *
     * @param index The macro slot index (0-7)
     */
    public static void notifyMacroControlMoved (final int index)
    {
        if (index >= 0 && index < 8)
        {
            userMoved[index] = true;
            abShowingOriginal = false;
        }
    }


    private static void clearBaselines ()
    {
        abShowingOriginal = false;
        for (int i = 0; i < 8; i++)
        {
            baselineValid[i] = false;
            userMoved[i] = false;
            abTweakedValid[i] = false;
            abTweakedMoved[i] = false;
        }
    }


    private static void updateBaselineState (final IModel model, final long now)
    {
        final ICursorTrack cursorTrack = model.getCursorTrack ();
        final ICursorDevice cursorDevice = model.getCursorDevice ();
        final IParameterBank paramBank = cursorDevice.getParameterBank ();

        final int trackPos = cursorTrack.doesExist () ? cursorTrack.getPosition () : -1;
        final String devName = cursorDevice.doesExist () ? cursorDevice.getName () : "";
        final String pageName = paramBank.getPageBank ().getSelectedItem ().orElse ("");
        final String deviceContext = trackPos + "|" + devName + "|" + pageName;

        if (!deviceContext.equals (lastDeviceContext))
        {
            lastDeviceContext = deviceContext;
            clearBaselines ();
        }

        if (model.getBrowser ().isActive ())
        {
            final String selectedResult = model.getBrowser ().getSelectedResult ();
            if (selectedResult != null && !selectedResult.isEmpty () && !selectedResult.equals (lastBrowserPreset))
            {
                lastBrowserPreset = selectedResult;
                clearBaselines ();
            }
        }

        for (int i = 0; i < 8; i++)
        {
            if (!userMoved[i] || now <= resetCaptureDeadlineMs[i])
            {
                final IParameter p = paramBank.getItem (i);
                baselineValid[i] = p.doesExist ();
                baselineValues[i] = baselineValid[i] ? p.getValue () : 0;
            }
        }
    }


    /**
     * Get the color to use for the button.
     *
     * @return The color index, plus 0x1000 if track is selected
     */
    public int getButtonColor ()
    {
        if (isMacroActive (this.surface, this.model))
        {
            final long now = System.currentTimeMillis ();
            updateBaselineState (this.model, now);

            final IParameter param = this.model.getCursorDevice ().getParameterBank ().getItem (this.column);
            if (!param.doesExist ())
            {
                baselineValid[this.column] = false;
                userMoved[this.column] = false;
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK;
            }

            final boolean isModified = userMoved[this.column]
                && now > resetCaptureDeadlineMs[this.column]
                && baselineValid[this.column]
                && Math.abs (param.getValue () - baselineValues[this.column]) > MODIFIED_TOLERANCE;
            return isModified ? MACRO_COLORS_DIM[this.column] : MACRO_COLORS[this.column];
        }

        final ITrack t = this.getColumnTrack ();
        final int color;
        if (!t.doesExist ())
            color = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK;
        else if (mode == FaderButtonMode.REC_ARM)
            color = t.isRecArm () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO;
        else
            color = LaunchkeyMk3ColorManager.toLaunchkeyColorIndex (t.getColor ());
        return t.isSelected () ? 0x1000 + color : color;
    }


    private ITrack getColumnTrack ()
    {
        return this.model.getCurrentTrackBank ().getItem (this.column);
    }


    private static boolean isMacroActive (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        return surface.getFaderModeManager ().isActive (Modes.DEVICE_PARAMS) && (model.getBrowser ().isActive () || mode == FaderButtonMode.MACRO);
    }


    /**
     * Set the fader button mode.
     *
     * @param newMode The mode to activate
     */
    public static void setMode (final FaderButtonMode newMode)
    {
        mode = newMode == null ? FaderButtonMode.SELECT : newMode;
    }


    /**
     * Handle Arm/Select toggle button events: short press cycles mode, long press resets all
     * macros when faders are in Device mode, and Shift + press toggles macro A/B comparison
     * between original preset baseline and tweaked values.
     *
     * @param event The button event
     * @param surface The control surface
     * @param model The DAW model
     */
    public static void handleToggleButton (final ButtonEvent event, final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        if (event == ButtonEvent.DOWN)
        {
            if (surface.isShiftPressed () && surface.getFaderModeManager ().isActive (Modes.DEVICE_PARAMS))
            {
                toggleLongPressed = true;
                toggleMacroAB (surface, model);
                return;
            }
            toggleLongPressed = false;
        }
        else if (event == ButtonEvent.LONG)
        {
            if (!toggleLongPressed && !surface.isShiftPressed () && surface.getFaderModeManager ().isActive (Modes.DEVICE_PARAMS))
            {
                toggleLongPressed = true;
                resetAllMacros (surface, model);
            }
        }
        else if (event == ButtonEvent.UP && !toggleLongPressed)
        {
            toggleMode (surface, model);
        }
    }


    private static void toggleMacroAB (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        updateBaselineState (model, System.currentTimeMillis ());
        final IParameterBank paramBank = model.getCursorDevice ().getParameterBank ();

        if (!abShowingOriginal)
        {
            boolean anyModified = false;
            for (int i = 0; i < 8; i++)
            {
                final IParameter p = paramBank.getItem (i);
                if (p.doesExist () && baselineValid[i] && Math.abs (p.getValue () - baselineValues[i]) > MODIFIED_TOLERANCE)
                {
                    anyModified = true;
                    break;
                }
            }
            if (!anyModified)
            {
                surface.getDisplay ().notify ("Macro A/B:      No changes");
                return;
            }

            for (int i = 0; i < 8; i++)
            {
                final IParameter p = paramBank.getItem (i);
                abTweakedValid[i] = p.doesExist ();
                abTweakedValues[i] = abTweakedValid[i] ? p.getValue () : 0;
                abTweakedMoved[i] = userMoved[i];
                if (abTweakedValid[i] && baselineValid[i])
                    p.setValue (baselineValues[i]);
            }
            abShowingOriginal = true;
            surface.getDisplay ().notify ("Macro A/B:      Original (A)");
        }
        else
        {
            for (int i = 0; i < 8; i++)
            {
                final IParameter p = paramBank.getItem (i);
                if (p.doesExist () && abTweakedValid[i])
                {
                    userMoved[i] = abTweakedMoved[i];
                    p.setValue (abTweakedValues[i]);
                }
            }
            abShowingOriginal = false;
            surface.getDisplay ().notify ("Macro A/B:      Tweaked (B)");
        }
    }


    private static void restoreMacro (final int index, final IParameter param)
    {
        if (baselineValid[index])
        {
            param.setValue (baselineValues[index]);
        }
        else
        {
            param.resetValue ();
            resetCaptureDeadlineMs[index] = System.currentTimeMillis () + 350L;
        }
    }


    private static void resetAllMacros (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        abShowingOriginal = false;
        final IParameterBank paramBank = model.getCursorDevice ().getParameterBank ();
        for (int i = 0; i < 8; i++)
        {
            abTweakedValid[i] = false;
            abTweakedMoved[i] = false;
            final IParameter p = paramBank.getItem (i);
            if (p.doesExist ())
                restoreMacro (i, p);
        }
        surface.getDisplay ().notify ("Device Macros:  Reset All");
    }


    /**
     * Cycle fader button mode: 3-way (Select + Volume -> RecArm + Volume -> Macro + Device) when
     * faders are in Device or Volume mode, otherwise 2-way (Select <-> RecArm).
     *
     * @param surface The control surface
     * @param model The DAW model
     */
    public static void toggleMode (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        final boolean isDevice = surface.getFaderModeManager ().isActive (Modes.DEVICE_PARAMS);
        final boolean isVolume = surface.getFaderModeManager ().isActive (Modes.VOLUME);

        if (isDevice || isVolume)
        {
            final FaderButtonMode effectiveMode = isDevice && mode != FaderButtonMode.MACRO && model.getBrowser ().isActive () ? FaderButtonMode.MACRO : mode;
            if (effectiveMode == FaderButtonMode.SELECT)
            {
                mode = FaderButtonMode.REC_ARM;
                applyFaderMode (surface, Modes.VOLUME, LaunchkeyMk3ControlSurface.FADER_MODE_VOLUME);
                surface.getDisplay ().notify ("Fader: Volume   Btns: RecArm");
            }
            else if (effectiveMode == FaderButtonMode.REC_ARM)
            {
                mode = FaderButtonMode.MACRO;
                applyFaderMode (surface, Modes.DEVICE_PARAMS, LaunchkeyMk3ControlSurface.FADER_MODE_PARAMS);
                surface.getDisplay ().notify ("Fader: Device   Btns: Macros");
            }
            else
            {
                mode = FaderButtonMode.SELECT;
                applyFaderMode (surface, Modes.VOLUME, LaunchkeyMk3ControlSurface.FADER_MODE_VOLUME);
                surface.getDisplay ().notify ("Fader: Volume   Btns: Select");
            }
            return;
        }

        mode = mode == FaderButtonMode.REC_ARM ? FaderButtonMode.SELECT : FaderButtonMode.REC_ARM;
        surface.getDisplay ().notify ("Fader Btns:     " + (mode == FaderButtonMode.REC_ARM ? "Record Arm" : "Track Select"));
    }


    private static void applyFaderMode (final LaunchkeyMk3ControlSurface surface, final Modes faderMode, final int hardwareModeCC)
    {
        surface.getFaderModeManager ().setActive (faderMode);
        surface.getMidiOutput ().sendCCEx (15, LaunchkeyMk3ControlSurface.LAUNCHKEY_FADER_SELECT, hardwareModeCC);
    }


    /**
     * Get the LED brightness for the Arm/Select toggle button.
     *
     * @param surface The control surface
     * @param model The DAW model
     * @return The LED brightness value (0-127)
     */
    public static int getToggleButtonBrightness (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        if (isMacroActive (surface, model))
            return 75;
        if (mode == FaderButtonMode.REC_ARM)
            return 127;
        return 25;
    }
}

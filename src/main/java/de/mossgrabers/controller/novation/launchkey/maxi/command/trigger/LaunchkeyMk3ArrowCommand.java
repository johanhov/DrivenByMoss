// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.featuregroup.IView;
import de.mossgrabers.framework.featuregroup.ViewManager;
import de.mossgrabers.framework.utils.ButtonEvent;


/**
 * Command for the Up/Down arrow buttons next to the pads. When a plugin window is open (or the
 * Bitwig browser is active), Up/Down sends Up/Down arrow key events to navigate presets unless
 * Loop is held, in which case Loop + Up/Down performs the original view action (e.g. scrolling
 * scenes).
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3ArrowCommand extends AbstractTriggerCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    public static final short  KVK_RETURN            = 0x24;
    private static final short KVK_DOWN_ARROW        = 0x7D;
    private static final short KVK_UP_ARROW          = 0x7E;
    private static final int   KCG_HID_TAP           = 0;

    private final ButtonID     buttonID;
    private boolean            modifierPressedOnDown = false;


    private interface CoreGraphics extends Library
    {
        CoreGraphics INSTANCE = Native.load ("ApplicationServices", CoreGraphics.class);

        Pointer CGEventCreateKeyboardEvent (Pointer source, short virtualKey, boolean keyDown);

        void CGEventSetFlags (Pointer event, long flags);

        void CGEventPost (int tap, Pointer event);

        void CFRelease (Pointer ref);
    }


    /**
     * Constructor.
     *
     * @param buttonID The arrow button ID (ARROW_UP or ARROW_DOWN)
     * @param model The model
     * @param surface The surface
     */
    public LaunchkeyMk3ArrowCommand (final ButtonID buttonID, final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);

        this.buttonID = buttonID;
    }


    /** {@inheritDoc} */
    @Override
    public void execute (final ButtonEvent event, final int velocity)
    {
        final ViewManager viewManager = this.surface.getViewManager ();
        final IView activeView = viewManager.getActive ();

        if (event == ButtonEvent.DOWN)
            this.modifierPressedOnDown = this.surface.isPressed (ButtonID.REPEAT);

        // Loop (Repeat) + Up/Down always performs the original view action (e.g. scroll scenes)
        if (this.surface.isPressed (ButtonID.REPEAT) || this.modifierPressedOnDown)
        {
            if (this.surface.isPressed (ButtonID.REPEAT))
                this.surface.setTriggerConsumed (ButtonID.REPEAT);
            if (event == ButtonEvent.UP)
                this.modifierPressedOnDown = false;
            if (activeView != null)
                activeView.onButton (this.buttonID, event, velocity);
            return;
        }

        final IBrowser browser = this.model.getBrowser ();
        if (browser.isActive ())
        {
            if (event == ButtonEvent.DOWN)
            {
                if (this.buttonID == ButtonID.ARROW_UP)
                    browser.selectPreviousResult ();
                else
                    browser.selectNextResult ();

                final String result = browser.getSelectedResult ();
                if (result != null && !result.isEmpty ())
                    this.surface.getDisplay ().notify (result);
            }
            return;
        }

        if (isPluginWindowOpen (this.model))
        {
            if (event == ButtonEvent.DOWN)
                sendMacKey (this.buttonID == ButtonID.ARROW_UP ? KVK_UP_ARROW : KVK_DOWN_ARROW);
            else if (event == ButtonEvent.LONG)
                sendMacKey (KVK_RETURN);
            return;
        }

        if (activeView != null)
            activeView.onButton (this.buttonID, event, velocity);
    }


    /**
     * Get the LED color for the arrow button.
     *
     * @return The color index
     */
    public int getButtonColor ()
    {
        if (!this.surface.isPressed (ButtonID.REPEAT) && (this.model.getBrowser ().isActive () || isPluginWindowOpen (this.model)))
            return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_SKY_HI;

        final IView activeView = this.surface.getViewManager ().getActive ();
        return activeView == null ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK : activeView.getButtonColor (this.buttonID);
    }


    /**
     * Check whether the currently selected device is a plugin with an open window.
     *
     * @param model The model
     * @return True if a plugin window is open
     */
    public static boolean isPluginWindowOpen (final IModel model)
    {
        final ICursorDevice cursorDevice = model.getCursorDevice ();
        return cursorDevice.doesExist () && cursorDevice.isPlugin () && cursorDevice.isWindowOpen ();
    }


    /**
     * Send a macOS virtual key press/release via CoreGraphics.
     *
     * @param keyCode The macOS virtual key code
     */
    public static void sendMacKey (final short keyCode)
    {
        try
        {
            final CoreGraphics cg = CoreGraphics.INSTANCE;
            final Pointer down = cg.CGEventCreateKeyboardEvent (Pointer.NULL, keyCode, true);
            if (down != null)
            {
                cg.CGEventSetFlags (down, 0L);
                cg.CGEventPost (KCG_HID_TAP, down);
                cg.CFRelease (down);
            }
            final Pointer up = cg.CGEventCreateKeyboardEvent (Pointer.NULL, keyCode, false);
            if (up != null)
            {
                cg.CGEventSetFlags (up, 0L);
                cg.CGEventPost (KCG_HID_TAP, up);
                cg.CFRelease (up);
            }
        }
        catch (final Throwable ex)
        {
            // Ignore if native keyboard event is unavailable
        }
    }
}

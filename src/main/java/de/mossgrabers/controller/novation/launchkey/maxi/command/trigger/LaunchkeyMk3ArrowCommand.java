// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.view.PadModeSelectView;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.featuregroup.IView;
import de.mossgrabers.framework.featuregroup.ViewManager;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.view.Views;


/**
 * Command for the Up/Down arrow buttons next to the pads. When a plugin window is open (or the
 * Bitwig browser is active), Up/Down sends Up/Down arrow key events to navigate presets unless
 * Scene 2 is held, in which case Scene 2 + Up/Down performs the original view action (e.g.
 * scrolling scenes).
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3ArrowCommand extends AbstractTriggerCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    public static final short          KVK_A                 = 0x00;
    public static final short          KVK_RETURN            = 0x24;
    public static final short          KVK_TAB               = 0x30;
    public static final long           KCG_EVENT_FLAG_MASK_COMMAND = 0x00100000L;
    private static final short         KVK_DOWN_ARROW        = 0x7D;
    private static final short         KVK_UP_ARROW          = 0x7E;
    private static final int           KCG_HID_TAP           = 0;
    private static final int           MAX_RANDOM_HISTORY    = 50;
    private static final Random        RANDOM                = new Random ();
    private static final Deque<Integer> RANDOM_HISTORY       = new ArrayDeque<> ();

    private static boolean             randomMode            = false;
    private static int                 currentRandomIndex    = -1;
    private static int                 randomFocusSeq        = 0;

    private final ButtonID             buttonID;
    private boolean                    modifierPressedOnDown = false;
    private boolean                    longPressed           = false;


    private interface CoreGraphics extends Library
    {
        CoreGraphics INSTANCE = Native.load ("ApplicationServices", CoreGraphics.class);

        Pointer CGEventCreateKeyboardEvent (Pointer source, short virtualKey, boolean keyDown);

        void CGEventSetFlags (Pointer event, long flags);

        void CGEventPost (int tap, Pointer event);

        void CGEventKeyboardSetUnicodeString (Pointer event, long stringLength, char [] unicodeString);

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
            this.modifierPressedOnDown = this.surface.isPressed (ButtonID.SCENE2);

        // Scene 2 + Up/Down always performs the original view action (e.g. scroll scenes)
        if (this.surface.isPressed (ButtonID.SCENE2) || this.modifierPressedOnDown)
        {
            if (event == ButtonEvent.UP)
                this.modifierPressedOnDown = false;
            final IView targetView = resolveSceneTargetView (viewManager, activeView);
            if (targetView != null)
                targetView.onButton (this.buttonID, event, velocity);
            return;
        }

        final IBrowser browser = this.model.getBrowser ();
        if (browser.isActive ())
        {
            if (event == ButtonEvent.DOWN)
            {
                this.longPressed = false;
                return;
            }

            if (event == ButtonEvent.LONG)
            {
                this.longPressed = true;
                randomMode = !randomMode;
                if (!randomMode)
                    clearRandomHistory ();
                this.surface.getDisplay ().notify (randomMode ? "Browser: Random On" : "Browser: Random Off");
                return;
            }

            if (event == ButtonEvent.UP && !this.longPressed)
            {
                if (randomMode)
                {
                    final int count = browser.getResultCount ();
                    if (count > 0)
                    {
                        final int targetIndex;
                        if (this.buttonID == ButtonID.ARROW_UP && !RANDOM_HISTORY.isEmpty ())
                        {
                            targetIndex = RANDOM_HISTORY.pop ().intValue ();
                        }
                        else
                        {
                            if (currentRandomIndex >= 0 && currentRandomIndex < count)
                            {
                                RANDOM_HISTORY.push (Integer.valueOf (currentRandomIndex));
                                if (RANDOM_HISTORY.size () > MAX_RANDOM_HISTORY)
                                    RANDOM_HISTORY.removeLast ();
                            }
                            int next = RANDOM.nextInt (count);
                            if (count > 1 && next == currentRandomIndex)
                                next = (next + 1 + RANDOM.nextInt (count - 1)) % count;
                            targetIndex = next;
                        }
                        currentRandomIndex = targetIndex;
                        browser.selectResultAt (targetIndex);
                        final int seq = ++randomFocusSeq;
                        this.surface.scheduleTask ( () -> {
                            if (seq == randomFocusSeq && browser.isActive ())
                                this.model.getApplication ().invokeAction ("focus_file_list");
                        }, 120);
                    }
                }
                else
                {
                    if (this.buttonID == ButtonID.ARROW_UP)
                        browser.selectPreviousResult ();
                    else
                        browser.selectNextResult ();

                    this.model.getApplication ().invokeAction ("focus_file_list");

                    final String result = browser.getSelectedResult ();
                    if (result != null && !result.isEmpty ())
                        this.surface.getDisplay ().notify (result);
                }
            }
            return;
        }

        if (this.surface.getConfiguration ().isPluginWindowPresetNavigation () && isPluginWindowOpen (this.model))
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
        if (!this.surface.isPressed (ButtonID.SCENE2))
        {
            if (this.model.getBrowser ().isActive ())
                return randomMode ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_MAGENTA_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_SKY_HI;
            if (this.surface.getConfiguration ().isPluginWindowPresetNavigation () && isPluginWindowOpen (this.model))
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_SKY_HI;
        }

        final ViewManager viewManager = this.surface.getViewManager ();
        final IView activeView = viewManager.getActive ();
        final IView targetView = activeView instanceof PadModeSelectView ? viewManager.get (Views.SESSION) : activeView;
        return targetView == null ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK : targetView.getButtonColor (this.buttonID);
    }


    /**
     * Clear the random preset history (e.g. when changing collection or closing the browser).
     */
    public static void clearRandomHistory ()
    {
        RANDOM_HISTORY.clear ();
        currentRandomIndex = -1;
    }


    /**
     * Resolve the target view for Scene 2 modifier actions and mark PadModeSelectView consumed so
     * releasing Scene 2 does not launch Scene 2.
     *
     * @param viewManager The view manager
     * @param activeView The currently active view
     * @return The target view to forward the button event to
     */
    public static IView resolveSceneTargetView (final ViewManager viewManager, final IView activeView)
    {
        if (activeView instanceof final PadModeSelectView padModeView)
        {
            padModeView.setConsumed ();
            return viewManager.get (Views.SESSION);
        }
        return activeView;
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
        sendMacKeyWithFlags (keyCode, 0L);
    }


    /**
     * Send a macOS virtual key press/release with modifier flags via CoreGraphics.
     *
     * @param keyCode The macOS virtual key code
     * @param flags The CGEventFlags modifier mask
     */
    public static void sendMacKeyWithFlags (final short keyCode, final long flags)
    {
        if (!System.getProperty ("os.name", "").toLowerCase ().contains ("mac"))
            return;
        try
        {
            final CoreGraphics cg = CoreGraphics.INSTANCE;
            final Pointer down = cg.CGEventCreateKeyboardEvent (Pointer.NULL, keyCode, true);
            if (down != null)
            {
                cg.CGEventSetFlags (down, flags);
                cg.CGEventPost (KCG_HID_TAP, down);
                cg.CFRelease (down);
            }
            final Pointer up = cg.CGEventCreateKeyboardEvent (Pointer.NULL, keyCode, false);
            if (up != null)
            {
                cg.CGEventSetFlags (up, flags);
                cg.CGEventPost (KCG_HID_TAP, up);
                cg.CFRelease (up);
            }
        }
        catch (final Throwable ex)
        {
            // Ignore if native keyboard event is unavailable
        }
    }


    /**
     * Type Unicode text into the currently focused macOS input field via CoreGraphics.
     *
     * @param text The text to type
     */
    public static void sendMacUnicodeText (final String text)
    {
        if (text == null || text.isEmpty () || !System.getProperty ("os.name", "").toLowerCase ().contains ("mac"))
            return;
        try
        {
            final CoreGraphics cg = CoreGraphics.INSTANCE;
            final int maxChunk = 16;
            for (int offset = 0; offset < text.length (); offset += maxChunk)
            {
                final int end = Math.min (offset + maxChunk, text.length ());
                final char [] chunk = text.substring (offset, end).toCharArray ();
                final Pointer down = cg.CGEventCreateKeyboardEvent (Pointer.NULL, (short) 0, true);
                if (down != null)
                {
                    cg.CGEventSetFlags (down, 0L);
                    cg.CGEventKeyboardSetUnicodeString (down, chunk.length, chunk);
                    cg.CGEventPost (KCG_HID_TAP, down);
                    cg.CFRelease (down);
                }
                final Pointer up = cg.CGEventCreateKeyboardEvent (Pointer.NULL, (short) 0, false);
                if (up != null)
                {
                    cg.CGEventSetFlags (up, 0L);
                    cg.CGEventKeyboardSetUnicodeString (up, chunk.length, chunk);
                    cg.CGEventPost (KCG_HID_TAP, up);
                    cg.CFRelease (up);
                }
            }
        }
        catch (final Throwable ex)
        {
            // Ignore if native keyboard event is unavailable
        }
    }
}

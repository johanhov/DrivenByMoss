// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.daw.data.IDevice;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.IDeviceBank;
import de.mossgrabers.framework.utils.ButtonEvent;


/**
 * Pin the device with a short press of the device lock button, toggle the Bitwig browser with a
 * long press, and toggle the plugin window when shifted.
 *
 * @author Jürgen Moßgraber
 */
public class DeviceLockCommand extends AbstractTriggerCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private boolean longPressed = false;


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     */
    public DeviceLockCommand (final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);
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
            final IBrowser browser = this.model.getBrowser ();
            if (browser.isActive ())
            {
                browser.stopBrowsing (false);
                return;
            }

            final ICursorDevice cursorDevice = this.model.getCursorDevice ();
            if (cursorDevice.doesExist ())
                this.selectFirstActiveInstrumentAndRun (cursorDevice, () -> browser.replace (cursorDevice));
            else
            {
                final ITrack cursorTrack = this.model.getCursorTrack ();
                if (cursorTrack.doesExist ())
                    browser.addDevice (cursorTrack);
            }
            return;
        }

        if (event == ButtonEvent.UP && !this.longPressed)
            this.model.getCursorDevice ().togglePinned ();
    }


    /** {@inheritDoc} */
    @Override
    public void executeShifted (final ButtonEvent event)
    {
        if (event == ButtonEvent.DOWN)
        {
            final ICursorDevice cursorDevice = this.model.getCursorDevice ();
            if (cursorDevice.doesExist ())
                this.selectFirstActiveInstrumentAndRun (cursorDevice, cursorDevice::toggleWindowOpen);
        }
    }


    private void selectFirstActiveInstrumentAndRun (final ICursorDevice cursorDevice, final Runnable action)
    {
        if (cursorDevice.isPinned ())
        {
            action.run ();
            return;
        }

        final IDeviceBank bank = cursorDevice.getDeviceBank ();
        for (int i = 0; i < bank.getPageSize (); i++)
        {
            final IDevice dev = bank.getItem (i);
            if (dev.doesExist () && dev.isEnabled () && dev.isInstrument ())
            {
                if (cursorDevice.doesExist () && dev.getPosition () == cursorDevice.getPosition ())
                    action.run ();
                else
                {
                    dev.select ();
                    this.surface.scheduleTask (action, 80);
                }
                return;
            }
        }

        action.run ();
    }
}

// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.mackie.mcu.command.trigger;

import de.mossgrabers.controller.mackie.mcu.MCUConfiguration;
import de.mossgrabers.controller.mackie.mcu.controller.MCUControlSurface;
import de.mossgrabers.framework.command.continuous.JogWheelCommand;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.utils.ButtonEvent;


/**
 * Command for the Scrub button. Depending on the configuration it toggles scrubbing (or shuttling
 * in combination with Shift) with the jog wheel or it switches to the next editing mode.
 *
 * @author Jürgen Moßgraber
 */
public class ScrubCommand extends AbstractTriggerCommand<MCUControlSurface, MCUConfiguration>
{
    private final ModeSwitcher                                         switcher;
    private final JogWheelCommand<MCUControlSurface, MCUConfiguration> jogWheelCommand;


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     * @param jogWheelCommand The jog wheel command
     */
    public ScrubCommand (final IModel model, final MCUControlSurface surface, final JogWheelCommand<MCUControlSurface, MCUConfiguration> jogWheelCommand)
    {
        super (model, surface);

        this.switcher = new ModeSwitcher (surface);
        this.jogWheelCommand = jogWheelCommand;
    }


    /** {@inheritDoc} */
    @Override
    public void executeNormal (final ButtonEvent event)
    {
        if (event != ButtonEvent.DOWN)
            return;

        if (this.surface.getConfiguration ().isScrubButtonSwitchingModes ())
            this.switcher.scrollUp ();
        else
            this.jogWheelCommand.toggleScrub ();
    }


    /** {@inheritDoc} */
    @Override
    public void executeShifted (final ButtonEvent event)
    {
        if (event == ButtonEvent.DOWN && !this.surface.getConfiguration ().isScrubButtonSwitchingModes ())
            this.jogWheelCommand.toggleShuttle ();
    }
}

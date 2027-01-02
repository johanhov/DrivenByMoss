// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.view.LaunchQuantizationView;
import de.mossgrabers.framework.command.trigger.clip.QuantizeCommand;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.constants.LaunchQuantization;
import de.mossgrabers.framework.featuregroup.ViewManager;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.utils.StringUtils;
import de.mossgrabers.framework.view.Views;


/**
 * Quantize button command: quick press quantizes the selected clip as usual; holding Quantize in
 * Session view opens {@link LaunchQuantizationView} on the pads to choose Bitwig's default Launch
 * Quantization. Shift + Quantize continues to cycle Record Quantization.
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3QuantizeCommand extends QuantizeCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private boolean heldLong = false;


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     */
    public LaunchkeyMk3QuantizeCommand (final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);
    }


    /** {@inheritDoc} */
    @Override
    public void executeNormal (final ButtonEvent event)
    {
        final ViewManager viewManager = this.surface.getViewManager ();

        if (event == ButtonEvent.DOWN)
        {
            this.heldLong = false;
            if (!this.model.getBrowser ().isActive () && viewManager.isActive (Views.SESSION))
                viewManager.setActive (Views.CLIP_LENGTH);
            return;
        }

        if (event == ButtonEvent.LONG)
        {
            if (viewManager.isActive (Views.CLIP_LENGTH))
            {
                this.heldLong = true;
                final LaunchQuantization current = this.model.getTransport ().getDefaultLaunchQuantization ();
                this.surface.getDisplay ().notify (StringUtils.pad ("Launch Quant:", 16) + LaunchQuantizationView.formatLabel (current));
            }
            return;
        }

        if (event == ButtonEvent.UP)
        {
            if (viewManager.isActive (Views.CLIP_LENGTH))
            {
                final LaunchQuantizationView view = (LaunchQuantizationView) viewManager.get (Views.CLIP_LENGTH);
                final boolean consumed = view.isConsumed () || this.heldLong;
                this.heldLong = false;
                viewManager.restore ();
                if (consumed)
                    return;
            }
            super.executeNormal (event);
        }
    }
}

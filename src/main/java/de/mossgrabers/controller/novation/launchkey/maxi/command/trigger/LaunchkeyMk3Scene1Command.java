// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.view.PadModeSelectView;
import de.mossgrabers.framework.command.core.AbstractTriggerCommand;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.featuregroup.IView;
import de.mossgrabers.framework.featuregroup.ViewManager;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.view.Views;


/**
 * Command for the Scene 1 button. When a plugin window is open, Scene 1 acts as Return/Enter
 * (unless Scene 2 is held, in which case Scene 2 + Scene 1 triggers the normal scene launch). When
 * the plugin window is closed, Scene 1 returns to its normal view behavior.
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3Scene1Command extends AbstractTriggerCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private boolean modifierPressedOnDown = false;


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     */
    public LaunchkeyMk3Scene1Command (final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);
    }


    /** {@inheritDoc} */
    @Override
    public void execute (final ButtonEvent event, final int velocity)
    {
        final ViewManager viewManager = this.surface.getViewManager ();
        final IView activeView = viewManager.getActive ();

        if (event == ButtonEvent.DOWN)
            this.modifierPressedOnDown = this.surface.isPressed (ButtonID.SCENE2);

        if (this.surface.isPressed (ButtonID.SCENE2) || this.modifierPressedOnDown)
        {
            if (event == ButtonEvent.UP)
                this.modifierPressedOnDown = false;
            final IView targetView = LaunchkeyMk3ArrowCommand.resolveSceneTargetView (viewManager, activeView);
            if (targetView != null)
                targetView.onButton (ButtonID.SCENE1, event, velocity);
            return;
        }

        if (!this.model.getBrowser ().isActive () && this.surface.getConfiguration ().isPluginWindowPresetNavigation () && LaunchkeyMk3ArrowCommand.isPluginWindowOpen (this.model))
        {
            if (event == ButtonEvent.DOWN)
                LaunchkeyMk3ArrowCommand.sendMacKey (LaunchkeyMk3ArrowCommand.KVK_RETURN);
            return;
        }

        if (activeView != null)
            activeView.onButton (ButtonID.SCENE1, event, velocity);
    }


    /**
     * Get the LED color for the Scene 1 button.
     *
     * @return The color index
     */
    public int getButtonColor ()
    {
        if (!this.surface.isPressed (ButtonID.SCENE2) && !this.model.getBrowser ().isActive () && this.surface.getConfiguration ().isPluginWindowPresetNavigation () && LaunchkeyMk3ArrowCommand.isPluginWindowOpen (this.model))
            return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_WHITE;

        final ViewManager viewManager = this.surface.getViewManager ();
        final IView activeView = viewManager.getActive ();
        final IView targetView = activeView instanceof PadModeSelectView ? viewManager.get (Views.SESSION) : activeView;
        return targetView == null ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK : targetView.getButtonColor (ButtonID.SCENE1);
    }
}

// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.view;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.controller.grid.IPadGrid;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.constants.LaunchQuantization;
import de.mossgrabers.framework.featuregroup.AbstractView;
import de.mossgrabers.framework.utils.StringUtils;


/**
 * Temporary pad selector view shown while holding the Quantize button in Session view. Allows
 * selecting Bitwig's default Launch Quantization directly from the 2x8 pad grid.
 *
 * @author Jürgen Moßgraber
 */
public class LaunchQuantizationView extends AbstractView<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final LaunchQuantization [] TOP_ROW_QUANTIZATIONS =
    {
        LaunchQuantization.RES_NONE,
        LaunchQuantization.RES_1_16,
        LaunchQuantization.RES_1_8,
        LaunchQuantization.RES_1_4,
        LaunchQuantization.RES_1_2,
        LaunchQuantization.RES_1,
        LaunchQuantization.RES_2,
        LaunchQuantization.RES_4
    };

    private boolean                            isConsumed            = false;


    /**
     * Constructor.
     *
     * @param surface The surface
     * @param model The model
     */
    public LaunchQuantizationView (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        super ("Launch Quantization", surface, model);
    }


    /** {@inheritDoc} */
    @Override
    public void drawGrid ()
    {
        final IPadGrid pads = this.surface.getPadGrid ();
        final LaunchQuantization current = this.model.getTransport ().getDefaultLaunchQuantization ();

        for (int x = 0; x < 8; x++)
        {
            final boolean isActive = TOP_ROW_QUANTIZATIONS[x] == current;
            pads.lightEx (x, 0, isActive ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_LO);
        }

        final boolean is8Active = current == LaunchQuantization.RES_8;
        pads.lightEx (0, 1, is8Active ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_LO);
        for (int x = 1; x < 8; x++)
            pads.lightEx (x, 1, LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK);
    }


    /** {@inheritDoc} */
    @Override
    public void onGridNote (final int note, final int velocity)
    {
        if (velocity == 0)
            return;

        final int index = note - 36;
        final LaunchQuantization quant = resolveQuantization (index);
        if (quant == null)
            return;

        this.model.getTransport ().setDefaultLaunchQuantization (quant);
        this.surface.getDisplay ().notify (StringUtils.pad ("Launch Quant:", 16) + formatLabel (quant));
        this.isConsumed = true;
    }


    /** {@inheritDoc} */
    @Override
    public void onActivate ()
    {
        this.isConsumed = false;
    }


    /**
     * Check whether a pad was pressed while this view was active.
     *
     * @return True if consumed
     */
    public boolean isConsumed ()
    {
        return this.isConsumed;
    }


    /**
     * Format a launch quantization enum value for the 2x16 display.
     *
     * @param q The launch quantization
     * @return Human-readable label
     */
    public static String formatLabel (final LaunchQuantization q)
    {
        if (q == null)
            return "None";
        switch (q)
        {
            case RES_NONE:
                return "None";
            case RES_1_16:
                return "1/16";
            case RES_1_8:
                return "1/8";
            case RES_1_4:
                return "1/4";
            case RES_1_2:
                return "1/2";
            case RES_1:
                return "1 Bar";
            case RES_2:
                return "2 Bars";
            case RES_4:
                return "4 Bars";
            case RES_8:
                return "8 Bars";
            default:
                return q.getName ();
        }
    }


    private static LaunchQuantization resolveQuantization (final int index)
    {
        if (index >= 8 && index < 16)
            return TOP_ROW_QUANTIZATIONS[index - 8];
        if (index == 0)
            return LaunchQuantization.RES_8;
        return null;
    }
}

// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi;

import java.util.List;

import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.framework.configuration.AbstractConfiguration;
import de.mossgrabers.framework.configuration.ISettingsUI;
import de.mossgrabers.framework.controller.valuechanger.IValueChanger;
import de.mossgrabers.framework.daw.IHost;
import de.mossgrabers.framework.daw.midi.ArpeggiatorMode;
import de.mossgrabers.framework.mode.Modes;


/**
 * The configuration settings for Launchkey Mk3.
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3Configuration extends AbstractConfiguration
{
    private static final String [] PLAYING_CLIP_OPTIONS =
    {
        "Retrigger",
        "Stop"
    };

    private static final String [] PLUGIN_PRESET_NAV_OPTIONS =
    {
        "Off",
        "On"
    };

    private static final String [] DEFAULT_FADER_MODE_OPTIONS =
    {
        "Device",
        "Volume",
        "Send 1",
        "Send 2"
    };

    private boolean                stopPlayingClipOnPress                = false;
    private boolean                pluginWindowPresetNavigation          = true;
    private boolean                autoSelectFirstPresetOnCollectionChange = true;
    private String                 defaultFaderMode                      = DEFAULT_FADER_MODE_OPTIONS[0];
    /**
     * Constructor.
     *
     * @param host The DAW host
     * @param valueChanger The value changer
     * @param arpeggiatorModes The available arpeggiator modes
     */
    public LaunchkeyMk3Configuration (final IHost host, final IValueChanger valueChanger, final List<ArpeggiatorMode> arpeggiatorModes)
    {
        super (host, valueChanger, arpeggiatorModes);
    }


    /** {@inheritDoc} */
    @Override
    public void init (final ISettingsUI globalSettings, final ISettingsUI documentSettings)
    {
        // ----------------------------------------------------------------
        // Transport

        this.activateBehaviourOnStopSetting (globalSettings);
        this.activateBehaviourOnPauseSetting (globalSettings);
        this.activateDoubleClickPlayButton (globalSettings);
        this.activateDoubleClickStopButton (globalSettings);
        this.activateRecordButtonSetting (globalSettings);
        this.activateShiftedRecordButtonSetting (globalSettings);

        // ----------------------------------------------------------------
        // Workflow

        this.activateExcludeDeactivatedItemsSetting (globalSettings);
        this.activateIncludeMasterSetting (globalSettings);
        this.activateNewClipLengthSetting (globalSettings);
        this.activateSelectClipOnLaunchSetting (globalSettings);

        globalSettings.getEnumSetting ("Playing Clip Pad Action", CATEGORY_WORKFLOW, PLAYING_CLIP_OPTIONS, PLAYING_CLIP_OPTIONS[0]).addValueObserver (value -> this.stopPlayingClipOnPress = PLAYING_CLIP_OPTIONS[1].equals (value));
        globalSettings.getEnumSetting ("Plugin Window Preset Navigation", CATEGORY_WORKFLOW, PLUGIN_PRESET_NAV_OPTIONS, PLUGIN_PRESET_NAV_OPTIONS[1]).addValueObserver (value -> this.pluginWindowPresetNavigation = PLUGIN_PRESET_NAV_OPTIONS[1].equals (value));
        globalSettings.getEnumSetting ("Auto-Select First Preset on Collection Change", CATEGORY_WORKFLOW, PLUGIN_PRESET_NAV_OPTIONS, PLUGIN_PRESET_NAV_OPTIONS[1]).addValueObserver (value -> this.autoSelectFirstPresetOnCollectionChange = PLUGIN_PRESET_NAV_OPTIONS[1].equals (value));
        globalSettings.getEnumSetting ("Default Fader Mode", CATEGORY_WORKFLOW, DEFAULT_FADER_MODE_OPTIONS, DEFAULT_FADER_MODE_OPTIONS[0]).addValueObserver (value -> this.defaultFaderMode = value);
    }


    /**
     * Should pressing a pad of an already playing clip stop the clip instead of retriggering it?
     *
     * @return True to stop, false to retrigger
     */
    public boolean isStopPlayingClipOnPress ()
    {
        return this.stopPlayingClipOnPress;
    }


    /**
     * Should the scene/arrow buttons navigate third-party plugin preset lists when a plugin window
     * is open?
     *
     * @return True to navigate plugin presets, false for normal scene navigation
     */
    public boolean isPluginWindowPresetNavigation ()
    {
        return this.pluginWindowPresetNavigation;
    }


    /**
     * Should switching collections on the top row automatically select the first preset?
     *
     * @return True to auto-select the first preset
     */
    public boolean isAutoSelectFirstPresetOnCollectionChange ()
    {
        return this.autoSelectFirstPresetOnCollectionChange;
    }


    /**
     * Get the configured default fader mode at startup.
     *
     * @return The default fader mode
     */
    public Modes getDefaultFaderMode ()
    {
        if (DEFAULT_FADER_MODE_OPTIONS[1].equals (this.defaultFaderMode))
            return Modes.VOLUME;
        if (DEFAULT_FADER_MODE_OPTIONS[2].equals (this.defaultFaderMode))
            return Modes.SEND1;
        if (DEFAULT_FADER_MODE_OPTIONS[3].equals (this.defaultFaderMode))
            return Modes.SEND2;
        return Modes.DEVICE_PARAMS;
    }


    /**
     * Get the Launchkey hardware CC value for the configured default fader mode.
     *
     * @return The fader mode CC value
     */
    public int getDefaultFaderModeCC ()
    {
        if (DEFAULT_FADER_MODE_OPTIONS[1].equals (this.defaultFaderMode))
            return LaunchkeyMk3ControlSurface.FADER_MODE_VOLUME;
        if (DEFAULT_FADER_MODE_OPTIONS[2].equals (this.defaultFaderMode))
            return LaunchkeyMk3ControlSurface.FADER_MODE_SEND1;
        if (DEFAULT_FADER_MODE_OPTIONS[3].equals (this.defaultFaderMode))
            return LaunchkeyMk3ControlSurface.FADER_MODE_SEND2;
        return LaunchkeyMk3ControlSurface.FADER_MODE_PARAMS;
    }
}

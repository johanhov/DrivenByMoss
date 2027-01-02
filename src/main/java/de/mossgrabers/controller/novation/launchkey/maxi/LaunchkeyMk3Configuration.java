// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import de.mossgrabers.controller.novation.launchkey.maxi.command.trigger.ButtonAreaCommand;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.MidiCaptureBuffer;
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
    private static final String    CATEGORY_CAPTURE_MIDI                 = "Capture MIDI";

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

    /** Default mode for the 8 fader buttons when not in the browser. */
    public enum FaderButtonMode
    {
        SELECT,
        REC_ARM,
        MACRO
    }

    /** How Capture MIDI handles tempo when recording while transport is stopped. */
    public enum StoppedTempoMatchMode
    {
        OFF,
        STRETCH_ONLY,
        STRETCH_AND_ORIGINAL
    }

    private static final String [] DEFAULT_FADER_MODE_OPTIONS =
    {
        "Device",
        "Volume",
        "Send 1",
        "Send 2"
    };

    private static final String [] DEFAULT_FADER_BUTTON_MODE_OPTIONS =
    {
        "Track Select",
        "Record Arm",
        "Device Macros"
    };

    private static final String [] MASTER_FADER_MODE_OPTIONS =
    {
        "Master Volume",
        "Selected Track Volume"
    };

    private static final String [] CAPTURE_SOURCES_OPTIONS =
    {
        "All MIDI Inputs",
        "Selected Below"
    };

    private static final String [] STOPPED_TEMPO_MATCH_OPTIONS =
    {
        "Off",
        "Stretch Only",
        "Stretch + Original"
    };

    private static final String [] SYNTH_MUTATE_AMOUNT_OPTIONS =
    {
        "Subtle",
        "Medium",
        "Wild"
    };

    private boolean                stopPlayingClipOnPress                = false;
    private boolean                pluginWindowPresetNavigation          = true;
    private boolean                autoSelectFirstPresetOnCollectionChange = true;
    private String                 defaultFaderMode                      = DEFAULT_FADER_MODE_OPTIONS[0];
    private FaderButtonMode        defaultFaderButtonMode                = FaderButtonMode.SELECT;
    private boolean                masterFaderControlsSelectedTrack      = false;
    private Runnable               masterFaderModeChangedListener        = null;
    private boolean                keepPluginWindowClosedAfterBrowser    = true;
    private boolean                followSelectedClip                    = true;
    private String                 synthMutateAmount                     = "medium";
    private boolean                captureAllSources                     = true;
    private boolean                captureLaunchkeyKeyboard              = true;
    private StoppedTempoMatchMode  stoppedTempoMatchMode                 = StoppedTempoMatchMode.STRETCH_AND_ORIGINAL;
    private final Set<String>      enabledExternalCaptureSources         = new LinkedHashSet<> ();
    private Runnable               captureSourcesChangedListener         = null;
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
        globalSettings.getEnumSetting ("Default Fader Button Mode", CATEGORY_WORKFLOW, DEFAULT_FADER_BUTTON_MODE_OPTIONS, DEFAULT_FADER_BUTTON_MODE_OPTIONS[0]).addValueObserver (value -> {
            if (DEFAULT_FADER_BUTTON_MODE_OPTIONS[1].equals (value))
                this.defaultFaderButtonMode = FaderButtonMode.REC_ARM;
            else if (DEFAULT_FADER_BUTTON_MODE_OPTIONS[2].equals (value))
                this.defaultFaderButtonMode = FaderButtonMode.MACRO;
            else
                this.defaultFaderButtonMode = FaderButtonMode.SELECT;
            ButtonAreaCommand.setMode (this.defaultFaderButtonMode);
        });
        globalSettings.getEnumSetting ("Master Fader Mode", CATEGORY_WORKFLOW, MASTER_FADER_MODE_OPTIONS, MASTER_FADER_MODE_OPTIONS[0]).addValueObserver (value -> {
            this.masterFaderControlsSelectedTrack = MASTER_FADER_MODE_OPTIONS[1].equals (value);
            if (this.masterFaderModeChangedListener != null)
                this.masterFaderModeChangedListener.run ();
        });
        globalSettings.getEnumSetting ("Keep Plugin Window Closed After Browser", CATEGORY_WORKFLOW, PLUGIN_PRESET_NAV_OPTIONS, PLUGIN_PRESET_NAV_OPTIONS[1]).addValueObserver (value -> this.keepPluginWindowClosedAfterBrowser = PLUGIN_PRESET_NAV_OPTIONS[1].equals (value));
        globalSettings.getEnumSetting ("Follow Selected Clip (Grid Focus)", CATEGORY_WORKFLOW, PLUGIN_PRESET_NAV_OPTIONS, PLUGIN_PRESET_NAV_OPTIONS[1]).addValueObserver (value -> this.followSelectedClip = PLUGIN_PRESET_NAV_OPTIONS[1].equals (value));
        globalSettings.getEnumSetting ("Synth Mutate Amount", CATEGORY_WORKFLOW, SYNTH_MUTATE_AMOUNT_OPTIONS, SYNTH_MUTATE_AMOUNT_OPTIONS[1]).addValueObserver (value -> this.synthMutateAmount = value == null ? "medium" : value.toLowerCase (Locale.ROOT));

        // ----------------------------------------------------------------
        // Capture MIDI

        globalSettings.getEnumSetting ("Capture Sources", CATEGORY_CAPTURE_MIDI, CAPTURE_SOURCES_OPTIONS, CAPTURE_SOURCES_OPTIONS[0]).addValueObserver (value -> {
            this.captureAllSources = CAPTURE_SOURCES_OPTIONS[0].equals (value);
            this.notifyCaptureSourcesChanged ();
        });
        globalSettings.getEnumSetting ("Stopped Tempo Match", CATEGORY_CAPTURE_MIDI, STOPPED_TEMPO_MATCH_OPTIONS, STOPPED_TEMPO_MATCH_OPTIONS[2]).addValueObserver (value -> {
            if (STOPPED_TEMPO_MATCH_OPTIONS[0].equals (value))
                this.stoppedTempoMatchMode = StoppedTempoMatchMode.OFF;
            else if (STOPPED_TEMPO_MATCH_OPTIONS[1].equals (value))
                this.stoppedTempoMatchMode = StoppedTempoMatchMode.STRETCH_ONLY;
            else
                this.stoppedTempoMatchMode = StoppedTempoMatchMode.STRETCH_AND_ORIGINAL;
        });
        globalSettings.getEnumSetting ("Launchkey Keyboard", CATEGORY_CAPTURE_MIDI, PLUGIN_PRESET_NAV_OPTIONS, PLUGIN_PRESET_NAV_OPTIONS[1]).addValueObserver (value -> {
            this.captureLaunchkeyKeyboard = PLUGIN_PRESET_NAV_OPTIONS[1].equals (value);
            this.notifyCaptureSourcesChanged ();
        });

        for (final String sourceName: MidiCaptureBuffer.listExternalSources ())
        {
            final String lower = sourceName.toLowerCase (Locale.ROOT);
            final String defaultValue = lower.contains ("nettverk") || lower.contains ("network") || lower.contains ("din interface") ? PLUGIN_PRESET_NAV_OPTIONS[0] : PLUGIN_PRESET_NAV_OPTIONS[1];
            globalSettings.getEnumSetting (sourceName, CATEGORY_CAPTURE_MIDI, PLUGIN_PRESET_NAV_OPTIONS, defaultValue).addValueObserver (value -> {
                synchronized (this.enabledExternalCaptureSources)
                {
                    if (PLUGIN_PRESET_NAV_OPTIONS[1].equals (value))
                        this.enabledExternalCaptureSources.add (sourceName);
                    else
                        this.enabledExternalCaptureSources.remove (sourceName);
                }
                this.notifyCaptureSourcesChanged ();
            });
        }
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
     * Get the configured default fader button mode when not in the browser.
     *
     * @return The default fader button mode
     */
    public FaderButtonMode getDefaultFaderButtonMode ()
    {
        return this.defaultFaderButtonMode;
    }


    /**
     * Get how Capture MIDI handles tempo matching when transport is stopped.
     *
     * @return The stopped tempo match mode
     */
    public StoppedTempoMatchMode getStoppedTempoMatchMode ()
    {
        return this.stoppedTempoMatchMode;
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


    /**
     * Should Capture MIDI listen to all eligible MIDI input sources?
     *
     * @return True for all MIDI inputs, false for selected sources only
     */
    public boolean isCaptureAllSources ()
    {
        return this.captureAllSources;
    }


    /**
     * Should Capture MIDI include the Launchkey keyboard when using selected sources?
     *
     * @return True to include the Launchkey keyboard
     */
    public boolean isCaptureLaunchkeyKeyboard ()
    {
        return this.captureLaunchkeyKeyboard;
    }


    /**
     * Get the display names of enabled external CoreMIDI sources when using selected sources.
     *
     * @return A copy of the enabled source display names
     */
    public Set<String> getEnabledExternalCaptureSources ()
    {
        synchronized (this.enabledExternalCaptureSources)
        {
            return new HashSet<> (this.enabledExternalCaptureSources);
        }
    }


    /**
     * Set a listener to invoke whenever Capture MIDI source settings change.
     *
     * @param listener The listener runnable
     */
    public void setCaptureSourcesChangedListener (final Runnable listener)
    {
        this.captureSourcesChangedListener = listener;
    }


    /**
     * Should the 2x8 track/scene pad frame follow the clicked/selected track and clip?
     *
     * @return True to scroll the grid frame to the selected track and clip scene
     */
    public boolean isFollowSelectedClip ()
    {
        return this.followSelectedClip;
    }


    /**
     * Should the 9th (Master) fader control the selected track's volume instead of the master
     * track?
     *
     * @return True for selected track volume, false for master volume
     */
    public boolean isMasterFaderControlsSelectedTrack ()
    {
        return this.masterFaderControlsSelectedTrack;
    }


    /**
     * Set a listener to invoke whenever the Master Fader Mode setting changes.
     *
     * @param listener The listener runnable
     */
    public void setMasterFaderModeChangedListener (final Runnable listener)
    {
        this.masterFaderModeChangedListener = listener;
    }


    /**
     * Should a plugin window that Bitwig auto-opens after closing the Browser be closed
     * automatically if it was not already open before browsing?
     *
     * @return True to keep the plugin window closed after closing the Browser
     */
    public boolean isKeepPluginWindowClosedAfterBrowser ()
    {
        return this.keepPluginWindowClosedAfterBrowser;
    }


    /**
     * Get the mutation strength for Deep Synth Mutate (long-press Capture MIDI).
     *
     * @return Lowercase amount: "subtle", "medium", or "wild"
     */
    public String getSynthMutateAmount ()
    {
        return this.synthMutateAmount;
    }


    private void notifyCaptureSourcesChanged ()
    {
        final Runnable listener = this.captureSourcesChangedListener;
        if (listener != null)
            listener.run ();
    }
}

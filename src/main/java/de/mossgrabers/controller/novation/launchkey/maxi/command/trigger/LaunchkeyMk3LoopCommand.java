// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.command.trigger;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.view.BrowserView;
import de.mossgrabers.framework.command.trigger.transport.ToggleLoopCommand;
import de.mossgrabers.framework.daw.IApplication;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.daw.data.IDevice;
import de.mossgrabers.framework.daw.data.bank.IDeviceBank;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.utils.StringUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;


/**
 * Loop button command: normal press toggles loop as usual; Shift + Loop focuses the Device Panel,
 * opens Bitwig's Save Preset to Library dialog for the active instrument (which already preserves
 * Creator, Category, Tags, and Description), fills in an auto-incremented variant name
 * ({@code <Name>_var1}, {@code _var2}, ...), and after saving assigns the new preset to the same
 * Bitwig collection(s) as the original via a single Browser open/close pass.
 *
 * @author Jürgen Moßgraber
 */
public class LaunchkeyMk3LoopCommand extends ToggleLoopCommand<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final File    DEFAULT_USER_PRESETS_DIR = new File (System.getProperty ("user.home"), "Documents/Bitwig Studio/Library/Presets");
    private static final File    BITWIG_PREFS_DIR         = new File (System.getProperty ("user.home"), "Library/Application Support/Bitwig/Bitwig Studio/prefs");
    private static final Pattern LIBRARY_PATH_PATTERN     = Pattern.compile ("(/[^\\x00\\r\\n]{5,240}Bitwig Studio/Library)");
    private static final Pattern VERSION_SUFFIX           = Pattern.compile ("(?i)(?:_(?:var|mut)(\\d+)|(?:_|\\s)+(?:\\(var(\\d+)\\)|var(\\d+))|_(\\d+))$");
    private static final int     MAX_POLL_TICKS           = 120;
    private static final int     POLL_INTERVAL_MS         = 500;

    private static File          cachedUserPresetsDir     = null;
    private static int           savePollSeq              = 0;


    /**
     * Constructor.
     *
     * @param model The model
     * @param surface The surface
     */
    public LaunchkeyMk3LoopCommand (final IModel model, final LaunchkeyMk3ControlSurface surface)
    {
        super (model, surface);
    }


    /** {@inheritDoc} */
    @Override
    public void executeShifted (final ButtonEvent event)
    {
        if (event == ButtonEvent.DOWN)
            this.savePresetVariant ();
    }


    private void savePresetVariant ()
    {
        final ICursorDevice cursorDevice = this.model.getCursorDevice ();
        if (!cursorDevice.doesExist ())
        {
            this.notifyVariant ("Save Variant:", "No device");
            return;
        }

        final int seq = ++savePollSeq;
        final IBrowser browser = this.model.getBrowser ();
        if (browser.isActive ())
        {
            // Commit the currently auditioned preset (keeping macro tweaks) and close the modal
            // Popup Browser before attempting focus/save actions that Bitwig otherwise swallows.
            browser.stopBrowsing (true);
            this.surface.scheduleTask ( () -> {
                if (seq != savePollSeq)
                    return;
                this.focusDeviceAndOpenSaveDialog (seq, cursorDevice);
            }, 300);
            return;
        }

        this.focusDeviceAndOpenSaveDialog (seq, cursorDevice);
    }


    private void focusDeviceAndOpenSaveDialog (final int seq, final ICursorDevice cursorDevice)
    {
        // Move focus away from the Device Panel first so focus_or_toggle_device_panel always opens/focuses it
        // instead of toggling it closed, ensuring add_to_library saves a device .bwpreset (not a .bwtrackpreset).
        final IApplication app = this.model.getApplication ();
        app.invokeAction ("focus_track_header_area");
        app.invokeAction ("focus_or_toggle_device_panel");

        this.surface.scheduleTask ( () -> {
            if (seq != savePollSeq)
                return;
            if (!cursorDevice.isPinned ())
            {
                final IDeviceBank bank = cursorDevice.getDeviceBank ();
                boolean selectedInstrument = false;
                for (int i = 0; i < bank.getPageSize (); i++)
                {
                    final IDevice d = bank.getItem (i);
                    if (d.doesExist () && d.isEnabled () && d.isInstrument ())
                    {
                        d.select ();
                        selectedInstrument = true;
                        break;
                    }
                }
                if (!selectedInstrument)
                    cursorDevice.select ();
            }
            else
            {
                cursorDevice.select ();
            }

            this.surface.scheduleTask ( () -> {
                if (seq != savePollSeq)
                    return;
                this.openAndFillSaveDialog (seq, cursorDevice);
            }, 80);
        }, 80);
    }


    private void openAndFillSaveDialog (final int seq, final ICursorDevice cursorDevice)
    {
        final String origPresetName = cursorDevice.getPresetName () == null ? "" : cursorDevice.getPresetName ().trim ();
        final Path presetsRoot = resolveUserPresetsDir ().toPath ();

        String baseName = VERSION_SUFFIX.matcher (origPresetName).replaceAll ("").trim ();
        if (baseName.isEmpty ())
            baseName = cursorDevice.getName () == null ? "Preset" : cursorDevice.getName ().trim ();
        if (baseName.isEmpty ())
            baseName = "Preset";

        List<Integer> targetCollections = BrowserView.getCollectionsForPreset (origPresetName);
        if (targetCollections.isEmpty () && !baseName.equalsIgnoreCase (origPresetName))
            targetCollections = BrowserView.getCollectionsForPreset (baseName);

        final String variantName = computeNextVariantName (presetsRoot, baseName);
        final long saveStartTimeMs = System.currentTimeMillis ();

        this.model.getApplication ().invokeAction ("add_to_library");
        this.notifyVariant ("Save Variant:", variantName);

        // Only replace the Name field; Bitwig already pre-fills Creator, Category, Tags, and Description
        // from the loaded device preset, and leaving focus in Name lets Enter save immediately.
        this.surface.scheduleTask ( () -> {
            if (seq != savePollSeq)
                return;
            LaunchkeyMk3ArrowCommand.sendMacKeyWithFlags (LaunchkeyMk3ArrowCommand.KVK_A, LaunchkeyMk3ArrowCommand.KCG_EVENT_FLAG_MASK_COMMAND);
            this.surface.scheduleTask ( () -> {
                if (seq != savePollSeq)
                    return;
                this.typeTextAsync (seq, variantName, () -> {});
            }, 40);
        }, 350);

        if (!targetCollections.isEmpty ())
            this.pollForSavedPreset (seq, cursorDevice, presetsRoot, variantName, targetCollections, saveStartTimeMs, MAX_POLL_TICKS);
    }


    private void typeTextAsync (final int seq, final String text, final Runnable onDone)
    {
        if (seq != savePollSeq)
            return;
        if (text == null || text.isEmpty ())
        {
            onDone.run ();
            return;
        }
        this.typeTextChunkAsync (seq, text, 0, onDone);
    }


    private void typeTextChunkAsync (final int seq, final String text, final int offset, final Runnable onDone)
    {
        if (seq != savePollSeq)
            return;
        final int maxChunk = 16;
        if (offset >= text.length ())
        {
            this.surface.scheduleTask (onDone, 40);
            return;
        }
        final int end = Math.min (offset + maxChunk, text.length ());
        LaunchkeyMk3ArrowCommand.sendMacUnicodeText (text.substring (offset, end));
        this.surface.scheduleTask ( () -> this.typeTextChunkAsync (seq, text, end, onDone), 25);
    }


    static File resolveUserPresetsDir ()
    {
        if (cachedUserPresetsDir != null && cachedUserPresetsDir.isDirectory ())
            return cachedUserPresetsDir;

        if (BITWIG_PREFS_DIR.isDirectory ())
        {
            final File [] prefsFiles = BITWIG_PREFS_DIR.listFiles ( (dir, name) -> name.endsWith (".prefs"));
            if (prefsFiles != null && prefsFiles.length > 0)
            {
                File newest = null;
                long newestMtime = -1L;
                for (final File f : prefsFiles)
                {
                    final long m = f.lastModified ();
                    if (m > newestMtime)
                    {
                        newestMtime = m;
                        newest = f;
                    }
                }
                if (newest != null && newest.isFile ())
                {
                    try
                    {
                        final String content = new String (Files.readAllBytes (newest.toPath ()), StandardCharsets.UTF_8);
                        final Matcher m = LIBRARY_PATH_PATTERN.matcher (content);
                        while (m.find ())
                        {
                            final File candidate = new File (m.group (1), "Presets");
                            if (candidate.isDirectory ())
                            {
                                cachedUserPresetsDir = candidate;
                                return candidate;
                            }
                        }
                    }
                    catch (final IOException ex)
                    {
                        // Fall back to default location below
                    }
                }
            }
        }

        return DEFAULT_USER_PRESETS_DIR;
    }


    private static String computeNextVariantName (final Path presetsRoot, final String baseName)
    {
        final String baseLower = baseName.toLowerCase (Locale.ROOT);
        final Pattern variantPattern = Pattern.compile ("(?i)^" + Pattern.quote (baseLower) + "_var(\\d+)$");
        int maxN = 0;

        if (Files.isDirectory (presetsRoot))
        {
            try (final Stream<Path> stream = Files.walk (presetsRoot))
            {
                for (final Path path : (Iterable<Path>) stream::iterator)
                {
                    if (!Files.isRegularFile (path))
                        continue;
                    final String fileName = path.getFileName ().toString ();
                    if (!fileName.toLowerCase (Locale.ROOT).endsWith (".bwpreset"))
                        continue;
                    final String stem = fileName.substring (0, fileName.length () - 9);
                    final Matcher matcher = variantPattern.matcher (stem);
                    if (matcher.matches ())
                    {
                        try
                        {
                            final int n = Integer.parseInt (matcher.group (1));
                            if (n > maxN)
                                maxN = n;
                        }
                        catch (final NumberFormatException ex)
                        {
                            // Ignore malformed version suffix
                        }
                    }
                }
            }
            catch (final IOException ex)
            {
                // Fallback to _var1 if preset directory cannot be scanned
            }
        }

        return baseName + "_var" + (maxN + 1);
    }


    private void pollForSavedPreset (final int seq, final ICursorDevice cursorDevice, final Path presetsRoot, final String expectedVariantName, final List<Integer> targetCollections, final long saveStartTimeMs, final int ticksLeft)
    {
        if (seq != savePollSeq || ticksLeft <= 0)
            return;

        this.surface.scheduleTask ( () -> {
            if (seq != savePollSeq)
                return;
            final String savedPresetName = findNewlySavedPreset (presetsRoot, expectedVariantName, saveStartTimeMs);
            if (savedPresetName != null)
            {
                this.surface.scheduleTask ( () -> {
                    if (seq != savePollSeq)
                        return;
                    this.assignCollectionsViaBrowser (seq, cursorDevice, savedPresetName, targetCollections);
                }, 900);
                return;
            }
            this.pollForSavedPreset (seq, cursorDevice, presetsRoot, expectedVariantName, targetCollections, saveStartTimeMs, ticksLeft - 1);
        }, POLL_INTERVAL_MS);
    }


    private static String findNewlySavedPreset (final Path presetsRoot, final String expectedVariantName, final long saveStartTimeMs)
    {
        if (!Files.isDirectory (presetsRoot))
            return null;

        final String expectedLower = expectedVariantName.toLowerCase (Locale.ROOT);
        String exactMatch = null;
        String fallbackMatch = null;
        long newestMtime = -1L;

        try (final Stream<Path> stream = Files.walk (presetsRoot))
        {
            for (final Path path : (Iterable<Path>) stream::iterator)
            {
                if (!Files.isRegularFile (path))
                    continue;
                final File file = path.toFile ();
                final String fileName = file.getName ();
                if (!fileName.toLowerCase (Locale.ROOT).endsWith (".bwpreset"))
                    continue;
                final long mtime = file.lastModified ();
                if (mtime < saveStartTimeMs - 1000L)
                    continue;

                final String stem = fileName.substring (0, fileName.length () - 9);
                if (stem.equalsIgnoreCase (expectedLower))
                {
                    exactMatch = stem;
                    break;
                }
                if (mtime > newestMtime)
                {
                    newestMtime = mtime;
                    fallbackMatch = stem;
                }
            }
        }
        catch (final IOException ex)
        {
            return null;
        }

        return exactMatch != null ? exactMatch : fallbackMatch;
    }


    private void assignCollectionsViaBrowser (final int seq, final ICursorDevice cursorDevice, final String savedPresetName, final List<Integer> targetCollections)
    {
        if (seq != savePollSeq)
            return;

        final IBrowser browser = this.model.getBrowser ();
        BrowserView.setSuppressAutoInit (true);
        browser.replace (cursorDevice);

        this.surface.scheduleTask ( () -> {
            if (seq != savePollSeq)
            {
                BrowserView.setSuppressAutoInit (false);
                return;
            }
            final IApplication app = this.model.getApplication ();
            app.invokeAction ("focus_browser_search_field");
            app.invokeAction ("Select All");
            app.invokeAction ("Delete character to left of cursor");
            app.invokeAction ("select_quick_source9");

            this.surface.scheduleTask ( () -> {
                if (seq != savePollSeq)
                {
                    BrowserView.setSuppressAutoInit (false);
                    return;
                }
                this.typeTextAsync (seq, savedPresetName, () -> this.surface.scheduleTask ( () -> this.waitForResultAndTag (seq, browser, app, savedPresetName, targetCollections, 4), 350));
            }, 120);
        }, 350);
    }


    private void waitForResultAndTag (final int seq, final IBrowser browser, final IApplication app, final String savedPresetName, final List<Integer> targetCollections, final int attemptsLeft)
    {
        if (seq != savePollSeq)
        {
            BrowserView.setSuppressAutoInit (false);
            return;
        }
        app.invokeAction ("focus_file_list");

        this.surface.scheduleTask ( () -> {
            if (seq != savePollSeq)
            {
                BrowserView.setSuppressAutoInit (false);
                return;
            }
            final String selected = normalizePresetStem (browser.getSelectedResult ());
            if (selected.equalsIgnoreCase (savedPresetName))
            {
                for (final Integer idx : targetCollections)
                    app.invokeAction ("toggle_collection" + (idx.intValue () + 1));

                this.surface.scheduleTask ( () -> {
                    try
                    {
                        browser.stopBrowsing (false);
                    }
                    finally
                    {
                        BrowserView.setSuppressAutoInit (false);
                    }
                    this.notifyVariant ("Saved + Colls:", savedPresetName);
                }, 150);
            }
            else if (attemptsLeft > 0)
            {
                this.surface.scheduleTask ( () -> this.waitForResultAndTag (seq, browser, app, savedPresetName, targetCollections, attemptsLeft - 1), 450);
            }
            else
            {
                try
                {
                    browser.stopBrowsing (false);
                }
                finally
                {
                    BrowserView.setSuppressAutoInit (false);
                }
                this.notifyVariant ("Saved (no tag):", savedPresetName);
            }
        }, 250);
    }


    private static String normalizePresetStem (final String value)
    {
        if (value == null)
            return "";
        final String trimmed = value.trim ();
        if (trimmed.toLowerCase (Locale.ROOT).endsWith (".bwpreset"))
            return trimmed.substring (0, trimmed.length () - 9);
        return trimmed;
    }


    private void notifyVariant (final String line1, final String line2)
    {
        this.surface.getDisplay ().notify (StringUtils.pad (StringUtils.shortenAndFixASCII (line1, 16), 16) + StringUtils.shortenAndFixASCII (line2, 16));
    }
}

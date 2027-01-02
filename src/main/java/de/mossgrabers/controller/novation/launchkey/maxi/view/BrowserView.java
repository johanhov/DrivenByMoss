// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.view;

import de.mossgrabers.controller.novation.launchkey.maxi.LaunchkeyMk3Configuration;
import de.mossgrabers.controller.novation.launchkey.maxi.command.trigger.LaunchkeyMk3ArrowCommand;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ColorManager;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3ControlSurface;
import de.mossgrabers.controller.novation.launchkey.maxi.controller.LaunchkeyMk3Display;
import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.controller.display.ITextDisplay;
import de.mossgrabers.framework.controller.grid.IPadGrid;
import de.mossgrabers.framework.daw.IApplication;
import de.mossgrabers.framework.daw.IBrowser;
import de.mossgrabers.framework.daw.IModel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.featuregroup.AbstractView;
import de.mossgrabers.framework.featuregroup.ViewManager;
import de.mossgrabers.framework.utils.ButtonEvent;
import de.mossgrabers.framework.view.Views;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;


/**
 * The Browser view.
 *
 * @author Jürgen Moßgraber
 */
public class BrowserView extends AbstractView<LaunchkeyMk3ControlSurface, LaunchkeyMk3Configuration>
{
    private static final Map<Views, Integer> VIEW_COMMANDS = new EnumMap<> (Views.class);
    static
    {
        VIEW_COMMANDS.put (Views.SESSION, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_SESSION));
        VIEW_COMMANDS.put (Views.DRUM, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_DRUM));
        VIEW_COMMANDS.put (Views.DUMMY1, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_SCALE_CHORDS));
        VIEW_COMMANDS.put (Views.DUMMY2, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_USER_CHORDS));
        VIEW_COMMANDS.put (Views.DUMMY3, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_CUSTOM_MODE0));
        VIEW_COMMANDS.put (Views.DUMMY4, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_CUSTOM_MODE1));
        VIEW_COMMANDS.put (Views.DUMMY5, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_CUSTOM_MODE2));
        VIEW_COMMANDS.put (Views.DUMMY6, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_CUSTOM_MODE3));
        VIEW_COMMANDS.put (Views.DEVICE, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_DEVICE_SELECT));
        VIEW_COMMANDS.put (Views.BROWSER, Integer.valueOf (LaunchkeyMk3ControlSurface.PAD_MODE_NAVIGATION));
    }

    /** Exact names of the user's Bitwig Collections mapped to pads 1-8. */
    public static final String []    COLLECTION_NAMES   =
    {
        "Favorites 1",
        "Favorites 2",
        "Favorites 3",
        "Favorites 4",
        "Favorites 5",
        "Junk",
        "Pianoteq",
        "Til vurdering"
    };

    /** Default Bitwig BJw collection color IDs matching the user's current collections. */
    private static final int []      DEFAULT_COLLECTION_COLOR_IDS =
    {
        0, // Favorites 1: Red
        1, // Favorites 2: Orange
        2, // Favorites 3: Yellow
        9, // Favorites 4: Lime
        3, // Favorites 5: Green
        6, // Junk: White
        4, // Pianoteq: Blue
        5  // Til vurdering: Purple
    };

    private static final int []      COLLECTION_DIM     =
    {
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_LIME_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_LO,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ORCHID_LO
    };

    private static final int []      COLLECTION_BRIGHT  =
    {
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CHARTREUSE,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_WHITE,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_HI,
        LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_VIOLET
    };

    private static final File        COLLECTIONS_DIR    = new File (System.getProperty ("user.home"), "Library/Application Support/Bitwig/Bitwig Studio/library/collections/7");
    @SuppressWarnings("unchecked")
    private static final Set<String> [] COLLECTION_PRESETS = new Set [8];
    private static final long []     COLLECTION_MTIMES  = new long [8];
    private static final long []     COLLECTION_LENGTHS = new long [8];
    private static long              lastSyncCheckMs    = 0L;
    private static int               collectionSwitchSeq = 0;
    private static volatile boolean  suppressAutoInit   = false;

    static
    {
        for (int i = 0; i < COLLECTION_PRESETS.length; i++)
            COLLECTION_PRESETS[i] = new HashSet<> ();
        Arrays.fill (COLLECTION_MTIMES, -1L);
        Arrays.fill (COLLECTION_LENGTHS, -1L);
    }


    /**
     * Read Bitwig's BJw collection color ID and preset membership from each .collection file so
     * pad LEDs stay synchronized with the user's chosen colors and assigned collections.
     *
     * @param force Force checking file timestamps immediately (ignoring throttle)
     */
    private static void refreshCollections (final boolean force)
    {
        final long now = System.currentTimeMillis ();
        if (!force && now - lastSyncCheckMs < 200L)
            return;
        lastSyncCheckMs = now;

        for (int i = 0; i < COLLECTION_NAMES.length; i++)
        {
            final File file = new File (COLLECTIONS_DIR, COLLECTION_NAMES[i] + ".collection");
            if (!file.isFile () || !file.canRead ())
            {
                applyCollectionColor (i, DEFAULT_COLLECTION_COLOR_IDS[i]);
                continue;
            }

            final long mtime = file.lastModified ();
            final long len = file.length ();
            if (!force && mtime == COLLECTION_MTIMES[i] && len == COLLECTION_LENGTHS[i])
                continue;

            try
            {
                loadCollectionFile (i, file, mtime, len);
            }
            catch (final IOException ex)
            {
                // Keep previous cache/default colors if file cannot be parsed
            }
        }
    }


    private static void loadCollectionFile (final int index, final File file, final long mtime, final long len) throws IOException
    {
        try (final DataInputStream in = new DataInputStream (new BufferedInputStream (new FileInputStream (file))))
        {
            final int version = in.readInt ();
            final int colorId = version >= 7 ? in.readInt () : DEFAULT_COLLECTION_COLOR_IDS[index];
            applyCollectionColor (index, colorId);

            final int numBitwigDevices = in.readInt ();
            if (numBitwigDevices < 0)
                throw new IOException ("Negative Bitwig device count");
            for (int d = 0; d < numBitwigDevices; d++)
            {
                in.readLong ();
                in.readLong ();
            }

            final int numVst2 = in.readInt ();
            if (numVst2 < 0)
                throw new IOException ("Negative VST2 count");
            for (int d = 0; d < numVst2; d++)
            {
                in.readInt ();
                skipPluginType (version, in);
            }

            if (version >= 3)
            {
                final int numVst3 = in.readInt ();
                if (numVst3 < 0)
                    throw new IOException ("Negative VST3 count");
                for (int d = 0; d < numVst3; d++)
                {
                    readBitwigString (in);
                    skipPluginType (version, in);
                }
            }

            final int numFiles = in.readInt ();
            if (numFiles < 0)
                throw new IOException ("Negative file count");

            final Set<String> names = new HashSet<> (Math.max (16, numFiles * 2));
            for (int f = 0; f < numFiles; f++)
            {
                final String path = readBitwigString (in);
                readBitwigString (in); // sub-location

                final int slash = Math.max (path.lastIndexOf ('/'), path.lastIndexOf ('\\'));
                final String baseName = (slash >= 0 ? path.substring (slash + 1) : path).toLowerCase (Locale.ROOT);
                if (!baseName.isEmpty ())
                {
                    names.add (baseName);
                    final int dot = baseName.lastIndexOf ('.');
                    if (dot > 0)
                        names.add (baseName.substring (0, dot));
                }
            }

            COLLECTION_PRESETS[index] = names;
            COLLECTION_MTIMES[index] = mtime;
            COLLECTION_LENGTHS[index] = len;
        }
    }


    private static void skipPluginType (final int version, final DataInputStream in) throws IOException
    {
        if (version >= 4)
            in.readInt ();
        else if (version >= 2)
            in.readBoolean ();
    }


    private static String readBitwigString (final DataInputStream in) throws IOException
    {
        final int rawLen = in.readInt ();
        if (rawLen == 0)
            return "";

        final boolean utf16 = rawLen < 0;
        final int charOrByteCount = utf16 ? (rawLen & 0x7FFFFFFF) : rawLen;
        final int byteLen = utf16 ? charOrByteCount * 2 : charOrByteCount;
        if (byteLen < 0 || byteLen > 65536)
            throw new IOException ("Invalid string length: " + byteLen);

        final byte [] bytes = new byte [byteLen];
        in.readFully (bytes);
        return new String (bytes, utf16 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8);
    }


    private static void applyCollectionColor (final int index, final int colorId)
    {
        switch (colorId)
        {
            case 0: // Red
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_HI;
                break;
            case 1: // Orange
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_AMBER_HI;
                break;
            case 2: // Yellow
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_YELLOW_HI;
                break;
            case 9: // Lime
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_LIME_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CHARTREUSE;
                break;
            case 3: // Green
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_HI;
                break;
            case 10: // Mint
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_SPRING_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_SPRING_HI;
                break;
            case 11: // Turquoise
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CYAN_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_CYAN_HI;
                break;
            case 4: // Blue
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_OCEAN_HI;
                break;
            case 5: // Purple
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_ORCHID_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_VIOLET;
                break;
            case 6: // White
            case 8: // Light Grey
            case 13: // Grey
            case 12: // Dark Grey
            case 7: // Black
            default:
                COLLECTION_DIM[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO;
                COLLECTION_BRIGHT[index] = LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_WHITE;
                break;
        }
    }


    /**
     * Check whether the host is Bitwig Studio 6.2 or newer (where smartCollectionColumn() is
     * populated by the API).
     *
     * @param model The model
     * @return True if Collections pad mode is supported
     */
    public static boolean isCollectionsSupported (final IModel model)
    {
        final int [] version = model.getHost ().getVersion ();
        return version != null && version.length >= 2 && (version[0] > 6 || version[0] == 6 && version[1] >= 2);
    }


    /**
     * Constructor.
     *
     * @param surface The controller
     * @param model The model
     */
    public BrowserView (final LaunchkeyMk3ControlSurface surface, final IModel model)
    {
        super ("Browser", surface, model);
        refreshCollections (true);
    }


    /** {@inheritDoc} */
    @Override
    public void onGridNote (final int note, final int velocity)
    {
        if (!isCollectionsSupported (this.model))
            return;

        handleCollectionsGridNote (this.surface, this.model, note, velocity);
    }


    /** {@inheritDoc} */
    @Override
    public void drawGrid ()
    {
        if (!isCollectionsSupported (this.model))
            return;

        drawCollectionsGrid (this.surface.getPadGrid (), this.model);
    }


    /**
     * Get the preset name to display/match: the selected browser result when browsing, otherwise
     * the preset currently loaded on the cursor device.
     *
     * @param model The model
     * @return The preset name, or empty string if none
     */
    private static String getActivePresetName (final IModel model)
    {
        final IBrowser browser = model.getBrowser ();
        if (browser.isActive ())
        {
            final String selected = browser.getSelectedResult ();
            if (selected != null && !selected.isEmpty ())
                return selected;
        }
        final ICursorDevice cursorDevice = model.getCursorDevice ();
        if (cursorDevice.doesExist ())
        {
            final String presetName = cursorDevice.getPresetName ();
            if (presetName != null)
                return presetName;
        }
        return "";
    }


    /**
     * Suppress or re-enable automatic search-clear/My Library initialization when opening the
     * Browser programmatically.
     *
     * @param suppress True to skip automatic initialization on BrowserView activation
     */
    public static void setSuppressAutoInit (final boolean suppress)
    {
        suppressAutoInit = suppress;
    }


    /**
     * Find all 0-based collection indices that contain the given preset name.
     *
     * @param presetName The preset name (with or without .bwpreset extension)
     * @return List of 0-based collection indices
     */
    public static List<Integer> getCollectionsForPreset (final String presetName)
    {
        final List<Integer> result = new ArrayList<> ();
        if (presetName == null)
            return result;
        final String trimmed = presetName.trim ();
        if (trimmed.isEmpty ())
            return result;

        refreshCollections (true);
        final String lower = trimmed.toLowerCase (Locale.ROOT);
        final String base = lower.endsWith (".bwpreset") ? lower.substring (0, lower.length () - 9) : lower;
        for (int i = 0; i < COLLECTION_PRESETS.length; i++)
        {
            final Set<String> set = COLLECTION_PRESETS[i];
            if (set != null && (set.contains (lower) || set.contains (base)))
                result.add (Integer.valueOf (i));
        }
        return result;
    }


    /**
     * Update the Launchkey 49 Mk3 16x2 LCD with the active preset name (no Bitwig notification).
     */
    public void updateDisplay ()
    {
        if (!isCollectionsSupported (this.model))
            return;

        final String presetName = getActivePresetName (this.model);
        if (presetName.isEmpty ())
            return;

        final ITextDisplay d = this.surface.getTextDisplay ();
        if (presetName.length () <= 16)
        {
            final ICursorDevice cursorDevice = this.model.getCursorDevice ();
            d.setCell (LaunchkeyMk3Display.SCREEN_ROW_BASE, 0, presetName);
            d.setCell (LaunchkeyMk3Display.SCREEN_ROW_BASE + 1, 0, cursorDevice.doesExist () ? cursorDevice.getName () : "Browser");
        }
        else
        {
            int split = presetName.lastIndexOf (' ', 16);
            if (split < 8)
                split = 16;
            d.setCell (LaunchkeyMk3Display.SCREEN_ROW_BASE, 0, presetName.substring (0, split).trim ());
            d.setCell (LaunchkeyMk3Display.SCREEN_ROW_BASE + 1, 0, presetName.substring (split).trim ());
        }
        d.allDone ();
    }


    /**
     * Draw the 2x8 Collections pad grid (top row: filter, bottom row: assign 1-8).
     *
     * @param pads The pad grid
     * @param model The model
     */
    public static void drawCollectionsGrid (final IPadGrid pads, final IModel model)
    {
        refreshCollections (false);

        final IBrowser browser = model.getBrowser ();
        final boolean browserActive = browser.isActive ();
        final String activePreset = getActivePresetName (model);
        final String presetKey = !activePreset.isEmpty () ? activePreset.toLowerCase (Locale.ROOT) : null;

        for (int x = 0; x < 8; x++)
        {
            final boolean filterSelected = browserActive && browser.isSmartCollectionSelected (COLLECTION_NAMES[x]);
            final boolean inCollection = presetKey != null && COLLECTION_PRESETS[x].contains (presetKey);
            pads.lightEx (x, 0, filterSelected ? COLLECTION_BRIGHT[x] : COLLECTION_DIM[x]);
            pads.lightEx (x, 1, inCollection ? COLLECTION_BRIGHT[x] : COLLECTION_DIM[x]);
        }
    }


    /**
     * Handle a pad press on the 2x8 Collections grid.
     *
     * @param surface The control surface
     * @param model The model
     * @param note The MIDI note (36-51)
     * @param velocity The velocity
     */
    public static void handleCollectionsGridNote (final LaunchkeyMk3ControlSurface surface, final IModel model, final int note, final int velocity)
    {
        final int index = note - 36;
        if (index >= 0 && index < 8)
        {
            if (velocity > 0)
            {
                final IApplication app = model.getApplication ();
                app.invokeAction ("focus_file_list");
                app.invokeAction ("toggle_collection" + (index + 1));

                final IBrowser browser = model.getBrowser ();
                final String selectedResult = browser.isActive () ? browser.getSelectedResult () : null;
                if (selectedResult != null && !selectedResult.isEmpty ())
                {
                    final String presetKey = selectedResult.toLowerCase (Locale.ROOT);
                    final boolean added;
                    if (COLLECTION_PRESETS[index].contains (presetKey))
                    {
                        COLLECTION_PRESETS[index].remove (presetKey);
                        added = false;
                    }
                    else
                    {
                        COLLECTION_PRESETS[index].add (presetKey);
                        added = true;
                    }
                    surface.getDisplay ().notify ((added ? "+ " : "- ") + COLLECTION_NAMES[index]);
                }
                else
                {
                    surface.getDisplay ().notify ("Collection " + (index + 1) + ": " + COLLECTION_NAMES[index]);
                }
            }
            return;
        }

        if (index >= 8 && index < 16 && velocity > 0)
        {
            final int col = index - 8;
            final IBrowser browser = model.getBrowser ();
            if (browser.isActive ())
            {
                LaunchkeyMk3ArrowCommand.clearRandomHistory ();
                final IApplication app = model.getApplication ();
                final int seq = ++collectionSwitchSeq;
                final String prevFirst = browser.getFirstResultName ();
                final boolean toMyLibrary = browser.isSmartCollectionSelected (COLLECTION_NAMES[col]);
                if (toMyLibrary)
                {
                    app.invokeAction ("select_quick_source9");
                    app.invokeAction ("focus_file_list");
                    surface.getDisplay ().notify ("Source: My Library");
                    surface.scheduleTask ( () -> {
                        if (seq == collectionSwitchSeq && browser.isActive ())
                            app.invokeAction ("focus_file_list");
                    }, 250);
                }
                else
                {
                    refreshCollections (false);
                    final String selectedResult = browser.getSelectedResult ();
                    final boolean alreadyInCollection = selectedResult != null && !selectedResult.isEmpty () && COLLECTION_PRESETS[col].contains (selectedResult.toLowerCase (Locale.ROOT));
                    browser.toggleSmartCollection (COLLECTION_NAMES[col]);
                    surface.getDisplay ().notify ("Filter: " + COLLECTION_NAMES[col]);
                    if (alreadyInCollection)
                    {
                        app.invokeAction ("focus_file_list");
                        surface.scheduleTask ( () -> {
                            if (seq == collectionSwitchSeq && browser.isActive ())
                                app.invokeAction ("focus_file_list");
                        }, 200);
                    }
                    else if (surface.getConfiguration ().isAutoSelectFirstPresetOnCollectionChange ())
                    {
                        waitAndSelectFirstResult (surface, browser, app, prevFirst, seq, 6);
                    }
                    else
                    {
                        app.invokeAction ("focus_file_list");
                    }
                }
            }
            else
            {
                surface.getDisplay ().notify ("Open Browser");
            }
        }
    }


    private static void waitAndSelectFirstResult (final LaunchkeyMk3ControlSurface surface, final IBrowser browser, final IApplication app, final String prevFirst, final int seq, final int attemptsLeft)
    {
        surface.scheduleTask ( () -> {
            if (seq != collectionSwitchSeq || !browser.isActive ())
                return;
            final String currentFirst = browser.getFirstResultName ();
            final boolean listChanged = !currentFirst.isEmpty () && !currentFirst.equals (prevFirst);
            if (listChanged || attemptsLeft <= 2 && !currentFirst.isEmpty ())
            {
                surface.scheduleTask ( () -> {
                    if (seq != collectionSwitchSeq || !browser.isActive ())
                        return;
                    browser.selectFirstResult ();
                    app.invokeAction ("focus_file_list");
                    surface.scheduleTask ( () -> {
                        if (seq != collectionSwitchSeq || !browser.isActive ())
                            return;
                        final String selected = browser.getSelectedResult ();
                        if (selected == null || selected.isEmpty ())
                        {
                            browser.selectFirstResult ();
                            app.invokeAction ("focus_file_list");
                        }
                    }, 220);
                }, 160);
            }
            else if (attemptsLeft > 1)
            {
                waitAndSelectFirstResult (surface, browser, app, prevFirst, seq, attemptsLeft - 1);
            }
        }, 80);
    }


    /** {@inheritDoc} */
    @Override
    public int getButtonColor (final ButtonID buttonID)
    {
        final IBrowser browser = this.model.getBrowser ();
        switch (buttonID)
        {
            case SCENE1:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_HI;

            case SCENE2:
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_RED_LO;

            case ARROW_UP:
                return browser.isActive () && browser.hasNextContentType () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_LO : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO;

            case ARROW_DOWN:
                return browser.isActive () && browser.hasPreviousContentType () ? LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREEN_LO : LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_GREY_LO;

            default:
                // Not used
                return LaunchkeyMk3ColorManager.LAUNCHKEY_COLOR_BLACK;
        }
    }


    /** {@inheritDoc} */
    @Override
    public void onButton (final ButtonID buttonID, final ButtonEvent event, final int velocity)
    {
        if (event != ButtonEvent.UP)
            return;

        final IBrowser browser = this.model.getBrowser ();
        if (!browser.isActive ())
            return;

        switch (buttonID)
        {
            case SCENE1:
                this.confirmBrowser (browser, true);
                break;

            case SCENE2:
                this.confirmBrowser (browser, false);
                break;

            case ARROW_UP:
                browser.nextContentType ();
                break;

            case ARROW_DOWN:
                browser.previousContentType ();
                break;

            default:
                // Not used
                break;
        }
    }


    /**
     * Close the browser and the Launchkey navigation mode.
     *
     * @param browser The browser
     * @param commitSelection Commit or cancel?
     */
    protected void confirmBrowser (final IBrowser browser, final boolean commitSelection)
    {
        browser.stopBrowsing (commitSelection);
    }


    /** {@inheritDoc} */
    @Override
    public void onActivate ()
    {
        final IBrowser browser = this.model.getBrowser ();
        if (isCollectionsSupported (this.model))
        {
            refreshCollections (true);
            if (!browser.isActive ())
            {
                final ICursorDevice cursorDevice = this.model.getCursorDevice ();
                if (this.surface.isShiftPressed () || !cursorDevice.doesExist ())
                    browser.insertAfterCursorDevice ();
                else
                    browser.replace (cursorDevice);
            }
            // Keep Launchkey pads in 2x8 RGB DAW mode for the Collections grid
            this.surface.getMidiOutput ().sendCCEx (15, LaunchkeyMk3ControlSurface.LAUNCHKEY_VIEW_SELECT, LaunchkeyMk3ControlSurface.PAD_MODE_SESSION);
            this.surface.getPadGrid ().setView (Views.BROWSER);
            final int seq = ++collectionSwitchSeq;
            if (!suppressAutoInit)
                this.initBrowserOnOpen (seq, 4);
        }
        else if (browser.isActive ())
        {
            // Browser is already opened, normally this means the user opened it in Bitwig.
            // Set the Navigation mode on the Launchkey
            this.surface.getMidiOutput ().sendCCEx (15, LaunchkeyMk3ControlSurface.LAUNCHKEY_VIEW_SELECT, LaunchkeyMk3ControlSurface.PAD_MODE_NAVIGATION);
        }
        else
        {
            final ICursorDevice cursorDevice = this.model.getCursorDevice ();
            if (this.surface.isShiftPressed () || !cursorDevice.doesExist ())
                browser.insertAfterCursorDevice ();
            else
                browser.replace (cursorDevice);
        }

        super.onActivate ();
    }


    private void initBrowserOnOpen (final int seq, final int attemptsLeft)
    {
        this.surface.scheduleTask ( () -> {
            if (seq != collectionSwitchSeq)
                return;
            final IBrowser browser = this.model.getBrowser ();
            if (browser.isActive ())
            {
                final IApplication app = this.model.getApplication ();
                app.invokeAction ("focus_browser_search_field");
                app.invokeAction ("Select All");
                app.invokeAction ("Delete character to left of cursor");
                app.invokeAction ("select_quick_source9");
            }
            else if (attemptsLeft > 1)
            {
                this.initBrowserOnOpen (seq, attemptsLeft - 1);
            }
        }, 100);
    }


    /** {@inheritDoc} */
    @Override
    public void onDeactivate ()
    {
        LaunchkeyMk3ArrowCommand.clearRandomHistory ();

        // Close the browser if still open
        final IBrowser browser = this.model.getBrowser ();
        if (browser.isActive ())
            browser.stopBrowsing (false);

        final ViewManager viewManager = this.surface.getViewManager ();
        final Views activeID = viewManager.getActiveID ();
        if (activeID == Views.BROWSER)
        {
            // Browse (...) button does not send an 'up' event
            this.surface.getButton (ButtonID.BROWSE).clearState ();

            final Views previousID = viewManager.getActiveIDIgnoreTemporary ();
            final Integer id = VIEW_COMMANDS.get (previousID);
            final int viewCommand = id == null || previousID == Views.BROWSER ? LaunchkeyMk3ControlSurface.PAD_MODE_SESSION : id.intValue ();
            this.surface.getMidiOutput ().sendCCEx (15, LaunchkeyMk3ControlSurface.LAUNCHKEY_VIEW_SELECT, viewCommand);
        }
    }
}
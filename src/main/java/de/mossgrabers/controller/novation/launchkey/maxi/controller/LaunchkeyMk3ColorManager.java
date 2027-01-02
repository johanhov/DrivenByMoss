// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.controller.novation.launchkey.maxi.controller;

import java.util.HashMap;
import java.util.Map;

import de.mossgrabers.framework.controller.ButtonID;
import de.mossgrabers.framework.controller.color.ColorEx;
import de.mossgrabers.framework.controller.color.ColorManager;
import de.mossgrabers.framework.controller.grid.IPadGrid;
import de.mossgrabers.framework.daw.DAWColor;
import de.mossgrabers.framework.featuregroup.AbstractFeatureGroup;
import de.mossgrabers.framework.scale.Scales;
import de.mossgrabers.framework.view.AbstractPlayView;
import de.mossgrabers.framework.view.AbstractSessionView;
import de.mossgrabers.framework.view.sequencer.AbstractDrumView;
import de.mossgrabers.framework.view.sequencer.AbstractSequencerView;


/**
 * Different colors to use for the pads and buttons of Launchkey Mk3.
 *
 * @author Jürgen Moßgraber
 */
@SuppressWarnings("javadoc")
public class LaunchkeyMk3ColorManager extends ColorManager
{
    public static final int LAUNCHKEY_COLOR_BLACK            = 0;
    public static final int LAUNCHKEY_COLOR_GREY_LO          = 1;
    public static final int LAUNCHKEY_COLOR_GREY_MD          = 2;
    public static final int LAUNCHKEY_COLOR_WHITE            = 3;
    public static final int LAUNCHKEY_COLOR_ROSE             = 4;
    public static final int LAUNCHKEY_COLOR_RED_HI           = 5;
    public static final int LAUNCHKEY_COLOR_RED              = 6;
    public static final int LAUNCHKEY_COLOR_RED_LO           = 7;
    public static final int LAUNCHKEY_COLOR_RED_AMBER        = 8;
    public static final int LAUNCHKEY_COLOR_AMBER_HI         = 9;
    public static final int LAUNCHKEY_COLOR_AMBER            = 10;
    public static final int LAUNCHKEY_COLOR_AMBER_LO         = 11;
    public static final int LAUNCHKEY_COLOR_AMBER_YELLOW     = 12;
    public static final int LAUNCHKEY_COLOR_YELLOW_HI        = 13;
    public static final int LAUNCHKEY_COLOR_YELLOW           = 14;
    public static final int LAUNCHKEY_COLOR_YELLOW_LO        = 15;
    public static final int LAUNCHKEY_COLOR_YELLOW_LIME      = 16;
    public static final int LAUNCHKEY_COLOR_LIME_HI          = 17;
    public static final int LAUNCHKEY_COLOR_LIME             = 18;
    public static final int LAUNCHKEY_COLOR_LIME_LO          = 19;
    public static final int LAUNCHKEY_COLOR_LIME_GREEN       = 20;
    public static final int LAUNCHKEY_COLOR_GREEN_HI         = 21;
    public static final int LAUNCHKEY_COLOR_GREEN            = 22;
    public static final int LAUNCHKEY_COLOR_GREEN_LO         = 23;
    public static final int LAUNCHKEY_COLOR_GREEN_SPRING     = 24;
    public static final int LAUNCHKEY_COLOR_SPRING_HI        = 25;
    public static final int LAUNCHKEY_COLOR_SPRING           = 26;
    public static final int LAUNCHKEY_COLOR_SPRING_LO        = 27;
    public static final int LAUNCHKEY_COLOR_SPRING_TURQUOISE = 28;
    public static final int LAUNCHKEY_COLOR_TURQUOISE_LO     = 29;
    public static final int LAUNCHKEY_COLOR_TURQUOISE        = 30;
    public static final int LAUNCHKEY_COLOR_TURQUOISE_HI     = 31;
    public static final int LAUNCHKEY_COLOR_TURQUOISE_CYAN   = 32;
    public static final int LAUNCHKEY_COLOR_CYAN_HI          = 33;
    public static final int LAUNCHKEY_COLOR_CYAN             = 34;
    public static final int LAUNCHKEY_COLOR_CYAN_LO          = 35;
    public static final int LAUNCHKEY_COLOR_CYAN_SKY         = 36;
    public static final int LAUNCHKEY_COLOR_SKY_HI           = 37;
    public static final int LAUNCHKEY_COLOR_SKY              = 38;
    public static final int LAUNCHKEY_COLOR_SKY_LO           = 39;
    public static final int LAUNCHKEY_COLOR_SKY_OCEAN        = 40;
    public static final int LAUNCHKEY_COLOR_OCEAN_HI         = 41;
    public static final int LAUNCHKEY_COLOR_OCEAN            = 42;
    public static final int LAUNCHKEY_COLOR_OCEAN_LO         = 43;
    public static final int LAUNCHKEY_COLOR_OCEAN_BLUE       = 44;
    public static final int LAUNCHKEY_COLOR_BLUE_HI          = 45;
    public static final int LAUNCHKEY_COLOR_BLUE             = 46;
    public static final int LAUNCHKEY_COLOR_BLUE_LO          = 47;
    public static final int LAUNCHKEY_COLOR_BLUE_ORCHID      = 48;
    public static final int LAUNCHKEY_COLOR_ORCHID_HI        = 49;
    public static final int LAUNCHKEY_COLOR_ORCHID           = 50;
    public static final int LAUNCHKEY_COLOR_ORCHID_LO        = 51;
    public static final int LAUNCHKEY_COLOR_ORCHID_MAGENTA   = 52;
    public static final int LAUNCHKEY_COLOR_MAGENTA_HI       = 53;
    public static final int LAUNCHKEY_COLOR_MAGENTA          = 54;
    public static final int LAUNCHKEY_COLOR_MAGENTA_LO       = 55;
    public static final int LAUNCHKEY_COLOR_MAGENTA_PINK     = 56;
    public static final int LAUNCHKEY_COLOR_PINK_HI          = 57;
    public static final int LAUNCHKEY_COLOR_PINK             = 58;
    public static final int LAUNCHKEY_COLOR_PINK_LO          = 59;
    public static final int LAUNCHKEY_COLOR_ORANGE           = 60;
    public static final int LAUNCHKEY_COLOR_DARK_BROWN       = 62;
    public static final int LAUNCHKEY_COLOR_CHARTREUSE       = 74;
    public static final int LAUNCHKEY_COLOR_VIOLET           = 81;
    public static final int LAUNCHKEY_COLOR_AQUAMARINE       = 90;
    public static final int LAUNCHKEY_COLOR_INDIGO           = 92;
    public static final int LAUNCHKEY_COLOR_PERIWINKLE       = 93;
    public static final int LAUNCHKEY_COLOR_HOT_PINK         = 95;
    public static final int LAUNCHKEY_COLOR_GOLD_ORANGE      = 96;
    public static final int LAUNCHKEY_COLOR_CORAL_ROSE       = 107;
    public static final int LAUNCHKEY_COLOR_TERRACOTTA       = 108;
    public static final int LAUNCHKEY_COLOR_APPLE_GREEN      = 111;
    public static final int LAUNCHKEY_COLOR_LAVENDER         = 116;
    public static final int LAUNCHKEY_COLOR_GREY_CHARCOAL    = 117;
    public static final int LAUNCHKEY_COLOR_GREY_HALF        = 118;
    public static final int LAUNCHKEY_COLOR_SILVER_ICE       = 119;
    public static final int LAUNCHKEY_COLOR_EMERALD_GREEN    = 122;
    public static final int LAUNCHKEY_COLOR_WARM_BROWN       = 126;

    // @formatter:off
    /** Full 128-color Novation Launchkey Mk3 hardware velocity palette. */
    private static final int [] [] DEFAULT_PALETTE =
    {
        { 0x00, 0x00, 0x00 }, { 0x1E, 0x1E, 0x1E }, { 0x7F, 0x7F, 0x7F },
        { 0xFF, 0xFF, 0xFF }, { 0xFF, 0x4C, 0x4C }, { 0xFF, 0x00, 0x00 },
        { 0x59, 0x00, 0x00 }, { 0x19, 0x00, 0x00 }, { 0xFF, 0xBD, 0x6C },
        { 0xFF, 0x54, 0x00 }, { 0x59, 0x1D, 0x00 }, { 0x27, 0x1B, 0x00 },
        { 0xFF, 0xFF, 0x4C }, { 0xFF, 0xFF, 0x00 }, { 0x59, 0x59, 0x00 },
        { 0x19, 0x19, 0x00 }, { 0x88, 0xFF, 0x4C }, { 0x54, 0xFF, 0x00 },
        { 0x1D, 0x59, 0x00 }, { 0x14, 0x2B, 0x00 }, { 0x4C, 0xFF, 0x4C },
        { 0x00, 0xFF, 0x00 }, { 0x00, 0x59, 0x00 }, { 0x00, 0x19, 0x00 },
        { 0x4C, 0xFF, 0x5E }, { 0x00, 0xFF, 0x19 }, { 0x00, 0x59, 0x0D },
        { 0x00, 0x19, 0x02 }, { 0x4C, 0xFF, 0x88 }, { 0x00, 0xFF, 0x55 },
        { 0x00, 0x59, 0x1D }, { 0x00, 0x1F, 0x12 }, { 0x4C, 0xFF, 0xB7 },
        { 0x00, 0xFF, 0x99 }, { 0x00, 0x59, 0x35 }, { 0x00, 0x19, 0x12 },
        { 0x4C, 0xC3, 0xFF }, { 0x00, 0xA9, 0xFF }, { 0x00, 0x41, 0x52 },
        { 0x00, 0x10, 0x19 }, { 0x4C, 0x88, 0xFF }, { 0x00, 0x55, 0xFF },
        { 0x00, 0x1D, 0x59 }, { 0x00, 0x08, 0x19 }, { 0x4C, 0x4C, 0xFF },
        { 0x00, 0x00, 0xFF }, { 0x00, 0x00, 0x59 }, { 0x00, 0x00, 0x19 },
        { 0x87, 0x4C, 0xFF }, { 0x54, 0x00, 0xFF }, { 0x19, 0x00, 0x64 },
        { 0x0F, 0x00, 0x30 }, { 0xFF, 0x4C, 0xFF }, { 0xFF, 0x00, 0xFF },
        { 0x59, 0x00, 0x59 }, { 0x19, 0x00, 0x19 }, { 0xFF, 0x4C, 0x87 },
        { 0xFF, 0x00, 0x54 }, { 0x59, 0x00, 0x1D }, { 0x22, 0x00, 0x13 },
        { 0xFF, 0x15, 0x00 }, { 0x99, 0x35, 0x00 }, { 0x79, 0x51, 0x00 },
        { 0x43, 0x64, 0x00 }, { 0x03, 0x39, 0x00 }, { 0x00, 0x57, 0x35 },
        { 0x00, 0x54, 0x7F }, { 0x00, 0x00, 0xFF }, { 0x00, 0x45, 0x4F },
        { 0x25, 0x00, 0xCC }, { 0x7F, 0x7F, 0x7F }, { 0x20, 0x20, 0x20 },
        { 0xFF, 0x00, 0x00 }, { 0xBD, 0xFF, 0x2D }, { 0xAF, 0xED, 0x06 },
        { 0x64, 0xFF, 0x09 }, { 0x10, 0x8B, 0x00 }, { 0x00, 0xFF, 0x87 },
        { 0x00, 0xA9, 0xFF }, { 0x00, 0x2A, 0xFF }, { 0x3F, 0x00, 0xFF },
        { 0x7A, 0x00, 0xFF }, { 0xB2, 0x1A, 0x7D }, { 0x40, 0x21, 0x00 },
        { 0xFF, 0x4A, 0x00 }, { 0x88, 0xE1, 0x06 }, { 0x72, 0xFF, 0x15 },
        { 0x00, 0xFF, 0x00 }, { 0x3B, 0xFF, 0x26 }, { 0x59, 0xFF, 0x71 },
        { 0x38, 0xFF, 0xCC }, { 0x5B, 0x8A, 0xFF }, { 0x31, 0x51, 0xC6 },
        { 0x87, 0x7F, 0xE9 }, { 0xD3, 0x1D, 0xFF }, { 0xFF, 0x00, 0x5D },
        { 0xFF, 0x7F, 0x00 }, { 0xB9, 0xB0, 0x00 }, { 0x90, 0xFF, 0x00 },
        { 0x83, 0x5D, 0x07 }, { 0x39, 0x2B, 0x00 }, { 0x14, 0x4C, 0x10 },
        { 0x0D, 0x50, 0x38 }, { 0x15, 0x15, 0x2A }, { 0x16, 0x20, 0x5A },
        { 0x69, 0x3C, 0x1C }, { 0xA8, 0x00, 0x0A }, { 0xDE, 0x51, 0x3D },
        { 0xD8, 0x6A, 0x1C }, { 0xFF, 0xE1, 0x26 }, { 0x9E, 0xE1, 0x2F },
        { 0x67, 0xB5, 0x0F }, { 0x1E, 0x1E, 0x30 }, { 0xDC, 0xFF, 0x6B },
        { 0x80, 0xFF, 0xBD }, { 0x9A, 0x99, 0xFF }, { 0x8E, 0x66, 0xFF },
        { 0x40, 0x40, 0x40 }, { 0x75, 0x75, 0x75 }, { 0xE0, 0xFF, 0xFF },
        { 0xA0, 0x00, 0x00 }, { 0x35, 0x00, 0x00 }, { 0x1A, 0xD0, 0x00 },
        { 0x07, 0x42, 0x00 }, { 0xB9, 0xB0, 0x00 }, { 0x3F, 0x31, 0x00 },
        { 0xB3, 0x5F, 0x00 }, { 0x4B, 0x15, 0x02 }
    };

    /**
     * Optimal 27-of-27 unique Novation Launchkey Mk3 palette mappings for all 8 built-in Bitwig 6.2
     * color palettes (Classic, Overcast, Demeter, Ice Pops, Kelvin, Madeira, Phobos, U-Bahn).
     */
    private static final int [] BITWIG_BUILT_IN_PALETTES =
    {
        // Classic
        0x545454, 117, 0x7A7A7A, 118, 0xC9C9C9, 2, 0x8689AC, 93, 0xA37943, 126, 0xC69F70, 8, 0x5761C6, 92, 0x848AE0, 44, 0x9549CB, 81,
        0xD93871, 95, 0xD92E24, 5, 0xFF5706, 84, 0xD99D10, 96, 0x739814, 111, 0x009D47, 76, 0x00A694, 66, 0x0099D9, 37, 0xBC76F0, 94,
        0xE16691, 56, 0xEC6157, 60, 0xFF833E, 9, 0xE4B74E, 109, 0xA0C04C, 110, 0x3EBB62, 29, 0x43D2B9, 90, 0x44C8FF, 36, 0xD1B9DB, 52,
        // Overcast
        0xA0A0A0, 2, 0x799DC3, 40, 0x82AAB3, 36, 0xC8A274, 8, 0xC1BA71, 12, 0xC3748A, 56, 0xB471B1, 52, 0x91BE7F, 16, 0x88A491, 89,
        0x848484, 118, 0x3180D3, 41, 0x459DAF, 37, 0xDF8B26, 96, 0xCFBF1E, 109, 0xD52653, 57, 0xB41FAB, 53, 0x65C73F, 75, 0x528D66, 76,
        0x626262, 117, 0x2A629F, 92, 0x387885, 66, 0xA76B22, 126, 0x9C8F1D, 97, 0xA02243, 106, 0x881D82, 82, 0x4F9734, 111, 0x426D50, 30,
        // Demeter
        0x72B298, 32, 0xBCD280, 110, 0xE5CE57, 109, 0xDD5715, 84, 0xBF4A2C, 107, 0xA03A42, 120, 0xF9605C, 60, 0xDA7F00, 108, 0x7C9E1D, 111,
        0x7B306B, 54, 0x454E7A, 42, 0x396F7F, 66, 0x70A979, 89, 0xB9CE83, 113, 0xD5C651, 13, 0xF4B76A, 8, 0x487355, 30, 0x4B29C2, 69,
        0xEF940C, 96, 0xDB5919, 9, 0xB63532, 5, 0x8B3852, 106, 0x78375E, 82, 0x454C80, 104, 0x156F74, 68, 0x548586, 38, 0x6C895D, 76,
        // Ice Pops
        0x5AB1F5, 40, 0x58D4EC, 36, 0x55FAF7, 32, 0x54ECB7, 28, 0xFE8ACF, 56, 0xFCA9A2, 4, 0xFAC874, 109, 0xEEE563, 12, 0xB1E898, 16,
        0x0E8EF0, 79, 0x0BC1E3, 37, 0x08F8F2, 90, 0x04E496, 77, 0xFE55B8, 95, 0xFB8277, 84, 0xF8AE36, 96, 0xE5D91C, 13, 0x8EDF69, 86,
        0x0B73C2, 92, 0x099CB7, 41, 0x06C8C3, 33, 0x05B779, 29, 0xCD4594, 82, 0xCB6861, 107, 0xC88D2C, 108, 0xBBAE14, 97, 0x73B455, 110,
        // Kelvin
        0x458BFF, 44, 0x45AFFC, 91, 0x5AD9FF, 36, 0x6FFEFF, 32, 0xFFFFA3, 12, 0xFFD293, 8, 0xF4A893, 107, 0xFF8593, 4, 0xFF6393, 95,
        0x1953FF, 79, 0x1988F9, 41, 0x33C6FF, 37, 0x4DFEFF, 90, 0xFFFF26, 13, 0xFFBC00, 109, 0xF27E00, 96, 0xFF4A00, 84, 0xFF1800, 60,
        0x153DBC, 45, 0x1564B7, 92, 0x2C91BC, 40, 0x42BBBC, 33, 0xDBBC1C, 97, 0xDB8A00, 126, 0xD05D00, 108, 0xDB3600, 9, 0xDB1200, 5,
        // Madeira
        0x641F99, 81, 0x993D91, 82, 0xED637C, 4, 0xFFA77D, 9, 0xFFE3A6, 8, 0x8BE8B8, 32, 0x58B4BA, 36, 0x7B7B94, 93, 0x666191, 92,
        0x4E0089, 69, 0x72116A, 58, 0xDE3654, 57, 0xE37D4B, 84, 0xF4C868, 109, 0x63C793, 28, 0x008A94, 66, 0x515273, 104, 0x3C3766, 46,
        0x380460, 50, 0x53154E, 54, 0xAC233B, 106, 0xC25E2D, 108, 0xCC9A2D, 96, 0x3BA56E, 77, 0x006E76, 68, 0x3C3D55, 42, 0x2A2748, 51,
        // Phobos
        0xFF7B7B, 60, 0xFFB37B, 108, 0xFFFF73, 12, 0x77FF6F, 88, 0x8F8FFF, 44, 0xFF7BFF, 52, 0xF3A3A3, 4, 0xBFA78F, 8, 0xB7B7B7, 2,
        0xE30000, 5, 0xFF7F1B, 96, 0xD7BB43, 109, 0x53AF47, 122, 0x5353FF, 79, 0xCF00CF, 53, 0xCB6B6B, 107, 0x937B63, 99, 0x838383, 118,
        0x9B0000, 120, 0xC34F00, 9, 0xAF7B1F, 126, 0x2F6323, 18, 0x0000CB, 45, 0x6F006B, 54, 0x972F2F, 106, 0x67533F, 105, 0x4F4F4F, 71,
        // U-Bahn
        0x24528A, 66, 0x7CAC4D, 110, 0x508DB7, 37, 0xEFD720, 13, 0x8E6EA8, 48, 0xD8A502, 97, 0x264F91, 92, 0x017A5B, 65, 0x7A542F, 99,
        0x8BD8F6, 36, 0x027B5A, 34, 0xD6441E, 60, 0x6D4B8D, 50, 0xEE6230, 9, 0x548BB4, 40, 0x734426, 105, 0xB91809, 5, 0xEED31F, 109,
        0xEDD622, 74, 0xEA7A20, 96, 0xFFFD50, 12, 0x9A744A, 126, 0x295288, 104, 0x7AAA4F, 111, 0xD8441D, 84, 0xB490C6, 116, 0x295286, 42
    };
    // @formatter:on

    private static final Map<Integer, Integer> BITWIG_PALETTE_MAP = HashMap.newHashMap (216);
    static
    {
        for (int i = 0; i < BITWIG_BUILT_IN_PALETTES.length; i += 2)
            BITWIG_PALETTE_MAP.put (Integer.valueOf (BITWIG_BUILT_IN_PALETTES[i]), Integer.valueOf (BITWIG_BUILT_IN_PALETTES[i + 1]));
    }


    /**
     * Constructor.
     */
    public LaunchkeyMk3ColorManager ()
    {
        this.registerColorIndex (AbstractFeatureGroup.BUTTON_COLOR_OFF, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (Scales.SCALE_COLOR_OFF, LAUNCHKEY_COLOR_BLACK);
        this.registerColorIndex (Scales.SCALE_COLOR_OCTAVE, LAUNCHKEY_COLOR_OCEAN_HI);
        this.registerColorIndex (Scales.SCALE_COLOR_NOTE, LAUNCHKEY_COLOR_WHITE);
        this.registerColorIndex (Scales.SCALE_COLOR_OUT_OF_SCALE, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (AbstractSequencerView.COLOR_STEP_HILITE_NO_CONTENT, LAUNCHKEY_COLOR_GREEN_LO);
        this.registerColorIndex (AbstractSequencerView.COLOR_STEP_HILITE_CONTENT, LAUNCHKEY_COLOR_GREEN_HI);
        this.registerColorIndex (AbstractSequencerView.COLOR_STEP_MUTED, LAUNCHKEY_COLOR_GREY_MD);
        this.registerColorIndex (AbstractSequencerView.COLOR_STEP_MUTED_CONT, LAUNCHKEY_COLOR_GREY_LO);
        this.registerColorIndex (AbstractSequencerView.COLOR_STEP_SELECTED, LAUNCHKEY_COLOR_WHITE);
        this.registerColorIndex (AbstractSequencerView.COLOR_NO_CONTENT, LAUNCHKEY_COLOR_BLACK);
        this.registerColorIndex (AbstractSequencerView.COLOR_NO_CONTENT_4, LAUNCHKEY_COLOR_BLACK);
        this.registerColorIndex (AbstractSequencerView.COLOR_CONTENT, LAUNCHKEY_COLOR_BLUE_HI);
        this.registerColorIndex (AbstractSequencerView.COLOR_CONTENT_CONT, LAUNCHKEY_COLOR_BLUE_ORCHID);
        this.registerColorIndex (AbstractSequencerView.COLOR_PAGE, LAUNCHKEY_COLOR_WHITE);
        this.registerColorIndex (AbstractSequencerView.COLOR_ACTIVE_PAGE, LAUNCHKEY_COLOR_GREEN);
        this.registerColorIndex (AbstractSequencerView.COLOR_SELECTED_PAGE, LAUNCHKEY_COLOR_BLUE_ORCHID);
        this.registerColorIndex (AbstractSequencerView.COLOR_RESOLUTION_OFF, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (AbstractDrumView.COLOR_PAD_OFF, LAUNCHKEY_COLOR_BLACK);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_RECORD, LAUNCHKEY_COLOR_RED_HI);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_PLAY, LAUNCHKEY_COLOR_GREEN_HI);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_SELECTED, LAUNCHKEY_COLOR_BLUE_HI);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_MUTED, LAUNCHKEY_COLOR_AMBER_LO);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_HAS_CONTENT, LAUNCHKEY_COLOR_YELLOW_HI);
        this.registerColorIndex (AbstractDrumView.COLOR_PAD_NO_CONTENT, LAUNCHKEY_COLOR_YELLOW_LO);

        this.registerColorIndex (AbstractPlayView.COLOR_PLAY, LAUNCHKEY_COLOR_GREEN_HI);
        this.registerColorIndex (AbstractPlayView.COLOR_RECORD, LAUNCHKEY_COLOR_RED_HI);
        this.registerColorIndex (AbstractPlayView.COLOR_OFF, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (AbstractSessionView.COLOR_SCENE, LAUNCHKEY_COLOR_GREEN_LO);
        this.registerColorIndex (AbstractSessionView.COLOR_SELECTED_SCENE, LAUNCHKEY_COLOR_GREEN_HI);
        this.registerColorIndex (AbstractSessionView.COLOR_SCENE_OFF, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (IPadGrid.GRID_OFF, LAUNCHKEY_COLOR_BLACK);

        this.registerColorIndex (DAWColor.COLOR_OFF, LAUNCHKEY_COLOR_BLACK);
        this.registerColorIndex (DAWColor.DAW_COLOR_DARK_GRAY, LAUNCHKEY_COLOR_GREY_LO);
        this.registerColorIndex (DAWColor.DAW_COLOR_GRAY, LAUNCHKEY_COLOR_GREY_CHARCOAL);
        this.registerColorIndex (DAWColor.DAW_COLOR_GRAY_HALF, LAUNCHKEY_COLOR_GREY_HALF);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_GRAY, LAUNCHKEY_COLOR_GREY_MD);
        this.registerColorIndex (DAWColor.DAW_COLOR_SILVER, LAUNCHKEY_COLOR_SILVER_ICE);
        this.registerColorIndex (DAWColor.DAW_COLOR_DARK_BROWN, LAUNCHKEY_COLOR_DARK_BROWN);
        this.registerColorIndex (DAWColor.DAW_COLOR_BROWN, LAUNCHKEY_COLOR_WARM_BROWN);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_BROWN, LAUNCHKEY_COLOR_RED_AMBER);
        this.registerColorIndex (DAWColor.DAW_COLOR_REDDISH_BROWN, LAUNCHKEY_COLOR_TERRACOTTA);
        this.registerColorIndex (DAWColor.DAW_COLOR_DARK_BLUE, LAUNCHKEY_COLOR_INDIGO);
        this.registerColorIndex (DAWColor.DAW_COLOR_PURPLE_BLUE, LAUNCHKEY_COLOR_PERIWINKLE);
        this.registerColorIndex (DAWColor.DAW_COLOR_PURPLE, LAUNCHKEY_COLOR_VIOLET);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_PURPLE, LAUNCHKEY_COLOR_LAVENDER);
        this.registerColorIndex (DAWColor.DAW_COLOR_PINK, LAUNCHKEY_COLOR_HOT_PINK);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_PINK, LAUNCHKEY_COLOR_MAGENTA_PINK);
        this.registerColorIndex (DAWColor.DAW_COLOR_RED, LAUNCHKEY_COLOR_RED_HI);
        this.registerColorIndex (DAWColor.DAW_COLOR_ROSE, LAUNCHKEY_COLOR_CORAL_ROSE);
        this.registerColorIndex (DAWColor.DAW_COLOR_ORANGE, LAUNCHKEY_COLOR_AMBER_HI);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_ORANGE, LAUNCHKEY_COLOR_GOLD_ORANGE);
        this.registerColorIndex (DAWColor.DAW_COLOR_MOSS_GREEN, LAUNCHKEY_COLOR_AQUAMARINE);
        this.registerColorIndex (DAWColor.DAW_COLOR_GREEN, LAUNCHKEY_COLOR_APPLE_GREEN);
        this.registerColorIndex (DAWColor.DAW_COLOR_COLD_GREEN, LAUNCHKEY_COLOR_TURQUOISE_LO);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_GREEN, LAUNCHKEY_COLOR_CHARTREUSE);
        this.registerColorIndex (DAWColor.DAW_COLOR_BLUISH_GREEN, LAUNCHKEY_COLOR_CYAN_HI);
        this.registerColorIndex (DAWColor.DAW_COLOR_GREEN_BLUE, LAUNCHKEY_COLOR_EMERALD_GREEN);
        this.registerColorIndex (DAWColor.DAW_COLOR_BLUE, LAUNCHKEY_COLOR_CYAN_SKY);
        this.registerColorIndex (DAWColor.DAW_COLOR_LIGHT_BLUE, LAUNCHKEY_COLOR_SKY_HI);

        this.registerColorIndex (ColorManager.BUTTON_STATE_OFF, 0);
        this.registerColorIndex (ColorManager.BUTTON_STATE_ON, 1);
        this.registerColorIndex (ColorManager.BUTTON_STATE_HI, 127);

        for (int i = 0; i < 128; i++)
            this.registerColor (i, ColorEx.fromRGB (DEFAULT_PALETTE[i][0], DEFAULT_PALETTE[i][1], DEFAULT_PALETTE[i][2]));
    }


    /** {@inheritDoc} */
    @Override
    public ColorEx getColor (final int colorIndex, final ButtonID buttonID)
    {
        switch (buttonID)
        {
            case CONTROL:
                return colorIndex == 127 ? ColorEx.GREEN : ColorEx.RED;

            case ROW1_1:
            case ROW1_2:
            case ROW1_3:
            case ROW1_4:
            case ROW1_5:
            case ROW1_6:
                return colorIndex == 127 ? ColorEx.GREEN : ColorEx.DARK_GREEN;

            case ROW2_1:
            case ROW2_2:
            case ROW2_3:
                return colorIndex == 127 ? ColorEx.ORANGE : ColorEx.DARK_ORANGE;

            default:
                return super.getColor (colorIndex, buttonID);
        }
    }


    /**
     * Resolve any Bitwig RGB color (from Classic, Overcast, Demeter, Ice Pops, Kelvin, Madeira,
     * Phobos, U-Bahn, or any custom user palette) directly to the closest Launchkey Mk3 128-color
     * palette index, preserving hue even on muted/desaturated palettes.
     *
     * @param color The Bitwig RGB color (0..1 per channel)
     * @return The Launchkey Mk3 color index (0..127)
     */
    public static int toLaunchkeyColorIndex (final ColorEx color)
    {
        if (color == null)
            return LAUNCHKEY_COLOR_BLACK;

        final int r = Math.clamp (Math.round ((float) (color.getRed () * 255.0)), 0, 255);
        final int g = Math.clamp (Math.round ((float) (color.getGreen () * 255.0)), 0, 255);
        final int b = Math.clamp (Math.round ((float) (color.getBlue () * 255.0)), 0, 255);

        final int rgbKey = (r << 16) | (g << 8) | b;
        final Integer exact = BITWIG_PALETTE_MAP.get (Integer.valueOf (rgbKey));
        if (exact != null)
            return exact.intValue ();

        // Tolerance check (+/- 2 per channel) for float rounding of built-in palette swatches
        int bestTolDist = 13;
        int bestTolIdx = -1;
        for (int i = 0; i < BITWIG_BUILT_IN_PALETTES.length; i += 2)
        {
            final int hex = BITWIG_BUILT_IN_PALETTES[i];
            final int dr = Math.abs (r - ((hex >> 16) & 0xFF));
            final int dg = Math.abs (g - ((hex >> 8) & 0xFF));
            final int db = Math.abs (b - (hex & 0xFF));
            if (dr <= 2 && dg <= 2 && db <= 2)
            {
                final int d = dr * dr + dg * dg + db * db;
                if (d < bestTolDist)
                {
                    bestTolDist = d;
                    bestTolIdx = BITWIG_BUILT_IN_PALETTES[i + 1];
                }
            }
        }
        if (bestTolIdx >= 0)
            return bestTolIdx;

        // Perceptual 3-tier HSV + RGB LED fallback for custom user palettes
        return matchPerceptualPaletteIndex (r / 255.0, g / 255.0, b / 255.0);
    }


    private static int matchPerceptualPaletteIndex (final double sr, final double sg, final double sb)
    {
        final double [] hsv = rgbToHsv (sr, sg, sb);
        final double sh = hsv[0];
        final double ss = hsv[1];
        final double sv = hsv[2];

        if (sv < 0.05)
            return LAUNCHKEY_COLOR_BLACK;

        if (ss < 0.06)
        {
            if (sv < 0.36)
                return LAUNCHKEY_COLOR_GREY_LO;
            if (sv < 0.48)
                return LAUNCHKEY_COLOR_GREY_CHARCOAL;
            if (sv < 0.60)
                return LAUNCHKEY_COLOR_GREY_HALF;
            if (sv < 0.85)
                return LAUNCHKEY_COLOR_GREY_MD;
            return LAUNCHKEY_COLOR_WHITE;
        }

        final double vLed;
        if (sv >= 0.70)
            vLed = 0.85 + 0.15 * ((sv - 0.70) / 0.30);
        else if (ss < 0.45 && sv >= 0.58)
            vLed = 0.85;
        else
            vLed = 0.25 + 0.50 * Math.pow (sv / 0.70, 1.6);

        final double sLed;
        if (ss < 0.50 && sv >= 0.58)
            sLed = 0.45 + 0.30 * (ss / 0.50);
        else
            sLed = Math.min (1.0, ss >= 0.50 ? 0.82 + 0.18 * ((ss - 0.50) / 0.50) : 0.82);

        final double [] targetRgb = hsvToRgb (sh, sLed, vLed);

        int bestIdx = LAUNCHKEY_COLOR_GREY_MD;
        double bestCost = Double.MAX_VALUE;
        for (int i = 1; i < 128; i++)
        {
            final double pr = DEFAULT_PALETTE[i][0] / 255.0;
            final double pg = DEFAULT_PALETTE[i][1] / 255.0;
            final double pb = DEFAULT_PALETTE[i][2] / 255.0;
            final double [] phsv = rgbToHsv (pr, pg, pb);
            if (phsv[1] < 0.12 || phsv[2] < 0.16)
                continue;

            final double rawDh = Math.abs (sh - phsv[0]);
            final double dh = Math.min (rawDh, 1.0 - rawDh);
            final double ds = Math.abs (sLed - phsv[1]);
            final double dv = Math.abs (vLed - phsv[2]);
            final double dr = targetRgb[0] - pr;
            final double dg = targetRgb[1] - pg;
            final double db = targetRgb[2] - pb;
            final double rgbDist = Math.sqrt (2.2 * dr * dr + 3.5 * dg * dg + 2.0 * db * db);
            final double cost = Math.pow (dh * 4.8, 2) + Math.pow (ds * 1.4, 2) + Math.pow (dv * 1.6, 2) + 0.25 * rgbDist;
            if (cost < bestCost)
            {
                bestCost = cost;
                bestIdx = i;
            }
        }
        return bestIdx;
    }


    private static double [] rgbToHsv (final double r, final double g, final double b)
    {
        final double max = Math.max (r, Math.max (g, b));
        final double min = Math.min (r, Math.min (g, b));
        final double d = max - min;
        final double s = max == 0.0 ? 0.0 : d / max;
        double h = 0.0;
        if (d > 0.0)
        {
            if (max == r)
                h = ((g - b) / d + (g < b ? 6.0 : 0.0)) / 6.0;
            else if (max == g)
                h = ((b - r) / d + 2.0) / 6.0;
            else
                h = ((r - g) / d + 4.0) / 6.0;
        }
        return new double [] { h, s, max };
    }


    private static double [] hsvToRgb (final double h, final double s, final double v)
    {
        if (s == 0.0)
            return new double [] { v, v, v };
        final double hh = (h - Math.floor (h)) * 6.0;
        final int sector = (int) Math.floor (hh);
        final double f = hh - sector;
        final double p = v * (1.0 - s);
        final double q = v * (1.0 - s * f);
        final double t = v * (1.0 - s * (1.0 - f));
        return switch (sector)
        {
            case 0 -> new double [] { v, t, p };
            case 1 -> new double [] { q, v, p };
            case 2 -> new double [] { p, v, t };
            case 3 -> new double [] { p, q, v };
            case 4 -> new double [] { t, p, v };
            default -> new double [] { v, p, q };
        };
    }
}
// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2027
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.framework.daw.data;

/**
 * Interface to a device.
 *
 * @author Jürgen Moßgraber
 */
public interface IDevice extends IItem
{
    /**
     * Returns true if the device is enabled.
     *
     * @return True if the device is enabled
     */
    boolean isEnabled ();


    /**
     * Check if the device is an instrument.
     *
     * @return True if the device is an instrument
     */
    default boolean isInstrument ()
    {
        return false;
    }


    /**
     * Get the name of the currently loaded preset.
     *
     * @return The preset name, or empty string if none
     */
    default String getPresetName ()
    {
        return "";
    }


    /**
     * Toggle the device on/off.
     */
    void toggleEnabledState ();


    /**
     * Delete the device.
     */
    void remove ();


    /**
     * Duplicate the device.
     */
    void duplicate ();
}
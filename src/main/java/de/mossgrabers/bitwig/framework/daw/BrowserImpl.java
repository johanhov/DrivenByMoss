// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.bitwig.framework.daw;

import com.bitwig.extension.controller.api.BrowserFilterColumn;
import com.bitwig.extension.controller.api.BrowserFilterItem;
import com.bitwig.extension.controller.api.BrowserFilterItemBank;
import com.bitwig.extension.controller.api.BrowserResultsItem;
import com.bitwig.extension.controller.api.BrowserResultsItemBank;
import com.bitwig.extension.controller.api.CursorBrowserResultItem;
import com.bitwig.extension.controller.api.CursorDevice;
import com.bitwig.extension.controller.api.CursorTrack;
import com.bitwig.extension.controller.api.InsertionPoint;
import com.bitwig.extension.controller.api.PopupBrowser;

import de.mossgrabers.bitwig.framework.daw.data.BrowserColumnImpl;
import de.mossgrabers.bitwig.framework.daw.data.BrowserColumnItemImpl;
import de.mossgrabers.bitwig.framework.daw.data.ChannelImpl;
import de.mossgrabers.bitwig.framework.daw.data.CursorDeviceImpl;
import de.mossgrabers.bitwig.framework.daw.data.DrumPadImpl;
import de.mossgrabers.bitwig.framework.daw.data.SlotImpl;
import de.mossgrabers.bitwig.framework.daw.data.Util;
import de.mossgrabers.framework.daw.AbstractBrowser;
import de.mossgrabers.framework.daw.IHost;
import de.mossgrabers.framework.daw.data.IBrowserColumn;
import de.mossgrabers.framework.daw.data.IBrowserColumnItem;
import de.mossgrabers.framework.daw.data.IChannel;
import de.mossgrabers.framework.daw.data.ICursorDevice;
import de.mossgrabers.framework.daw.data.IItem;


/**
 * Provides access to the device, preset, sample, ... browser.
 *
 * @author Jürgen Moßgraber
 */
public class BrowserImpl extends AbstractBrowser
{
    private static final int              COLLECTION_BANK_SIZE = 32;

    private final IHost                   host;
    private final CursorDevice            cursorDevice;
    private final CursorTrack             cursorTrack;
    private final PopupBrowser            browser;
    private final BrowserFilterColumn []  filterColumns;
    private final CursorBrowserResultItem cursorResult;
    private final BrowserResultsItemBank  resultsItemBank;
    private final BrowserResultsItemBank  firstResultBank;
    private final BrowserResultsItemBank  randomResultBank;
    private int                           selectResultSeq      = 0;
    private final BrowserFilterItem       smartCollectionWildcard;
    private final BrowserFilterItemBank   smartCollectionBank;
    private final BrowserFilterItem       locationWildcard;
    private final BrowserFilterItemBank   locationBank;


    /**
     * Constructor.
     *
     * @param host The host
     * @param browser The browser
     * @param cursorTrack The cursor track
     * @param cursorDevice The cursor device
     * @param numFilterColumnEntries The number of entries in a filter column page
     * @param numResults The number of entries in a results column page
     */
    public BrowserImpl (final IHost host, final PopupBrowser browser, final CursorTrack cursorTrack, final CursorDevice cursorDevice, final int numFilterColumnEntries, final int numResults)
    {
        super (numFilterColumnEntries, numResults);

        this.host = host;
        this.cursorTrack = cursorTrack;
        this.cursorDevice = cursorDevice;

        this.browser = browser;

        this.browser.exists ().addValueObserver (this::fireActiveObserver);
        this.browser.selectedContentTypeIndex ().markInterested ();
        this.browser.selectedContentTypeName ().markInterested ();
        this.browser.contentTypeNames ().markInterested ();
        this.browser.shouldAudition ().markInterested ();

        this.filterColumns = new BrowserFilterColumn []
        {
            // TODO API extension required - Remove this for the time being until the browser API
            // gets adapted to Bitwig 5
            // this.browser.smartCollectionColumn (),
            this.browser.locationColumn (),
            this.browser.fileTypeColumn (),
            this.browser.categoryColumn (),
            this.browser.tagColumn (),
            this.browser.creatorColumn (),
            this.browser.deviceTypeColumn (),
            this.browser.deviceColumn ()
        };

        this.columnData = this.createFilterColumns (this.filterColumns.length, numFilterColumnEntries);

        this.cursorResult = (CursorBrowserResultItem) this.browser.resultsColumn ().createCursorItem ();
        this.cursorResult.name ().markInterested ();

        this.resultsItemBank = (BrowserResultsItemBank) this.cursorResult.createSiblingsBank (this.numResults);
        this.resultData = this.createResultData (this.numResults);

        this.firstResultBank = this.browser.resultsColumn ().createItemBank (1);
        final BrowserResultsItem firstResult = this.firstResultBank.getItemAt (0);
        firstResult.exists ().markInterested ();
        firstResult.name ().markInterested ();
        firstResult.isSelected ().markInterested ();

        this.randomResultBank = this.browser.resultsColumn ().createItemBank (1);
        this.randomResultBank.itemCount ().markInterested ();
        final BrowserResultsItem randomResult = this.randomResultBank.getItemAt (0);
        randomResult.exists ().markInterested ();
        randomResult.name ().markInterested ();
        randomResult.isSelected ().markInterested ();

        this.smartCollectionWildcard = this.browser.smartCollectionColumn ().getWildcardItem ();
        this.smartCollectionWildcard.isSelected ().markInterested ();
        this.smartCollectionBank = this.browser.smartCollectionColumn ().createItemBank (COLLECTION_BANK_SIZE);
        for (int i = 0; i < COLLECTION_BANK_SIZE; i++)
        {
            final BrowserFilterItem item = this.smartCollectionBank.getItemAt (i);
            item.exists ().markInterested ();
            item.name ().markInterested ();
            item.isSelected ().markInterested ();
        }

        this.locationWildcard = this.browser.locationColumn ().getWildcardItem ();
        this.locationWildcard.isSelected ().markInterested ();
        this.locationBank = this.browser.locationColumn ().createItemBank (COLLECTION_BANK_SIZE);
        for (int i = 0; i < COLLECTION_BANK_SIZE; i++)
        {
            final BrowserFilterItem item = this.locationBank.getItemAt (i);
            item.exists ().markInterested ();
            item.name ().markInterested ();
            item.isSelected ().markInterested ();
        }
    }


    /** {@inheritDoc} */
    @Override
    public void enableObservers (final boolean enable)
    {
        Util.setIsSubscribed (this.browser.exists (), enable);
        Util.setIsSubscribed (this.browser.selectedContentTypeIndex (), enable);
        Util.setIsSubscribed (this.browser.selectedContentTypeName (), enable);
        Util.setIsSubscribed (this.browser.contentTypeNames (), enable);
        Util.setIsSubscribed (this.browser.shouldAudition (), enable);

        for (final IBrowserColumn column: this.columnData)
            column.enableObservers (enable);

        Util.setIsSubscribed (this.cursorResult.name (), enable);

        final BrowserResultsItem firstResult = this.firstResultBank.getItemAt (0);
        Util.setIsSubscribed (firstResult.exists (), enable);
        Util.setIsSubscribed (firstResult.name (), enable);
        Util.setIsSubscribed (firstResult.isSelected (), enable);

        Util.setIsSubscribed (this.randomResultBank.itemCount (), enable);
        final BrowserResultsItem randomResult = this.randomResultBank.getItemAt (0);
        Util.setIsSubscribed (randomResult.exists (), enable);
        Util.setIsSubscribed (randomResult.name (), enable);
        Util.setIsSubscribed (randomResult.isSelected (), enable);

        for (final IBrowserColumnItem item: this.resultData)
            item.enableObservers (enable);

        Util.setIsSubscribed (this.smartCollectionWildcard.isSelected (), enable);
        for (int i = 0; i < COLLECTION_BANK_SIZE; i++)
        {
            final BrowserFilterItem item = this.smartCollectionBank.getItemAt (i);
            Util.setIsSubscribed (item.exists (), enable);
            Util.setIsSubscribed (item.name (), enable);
            Util.setIsSubscribed (item.isSelected (), enable);
        }

        Util.setIsSubscribed (this.locationWildcard.isSelected (), enable);
        for (int i = 0; i < COLLECTION_BANK_SIZE; i++)
        {
            final BrowserFilterItem item = this.locationBank.getItemAt (i);
            Util.setIsSubscribed (item.exists (), enable);
            Util.setIsSubscribed (item.name (), enable);
            Util.setIsSubscribed (item.isSelected (), enable);
        }
    }


    /** {@inheritDoc} */
    @Override
    public boolean isPresetContentType ()
    {
        return this.getSelectedContentTypeIndex () == 1;
    }


    /** {@inheritDoc} */
    @Override
    public int getSelectedContentTypeIndex ()
    {
        return this.browser.selectedContentTypeIndex ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public void previousContentType ()
    {
        this.browser.selectedContentTypeIndex ().inc (-1);
    }


    /** {@inheritDoc} */
    @Override
    public void nextContentType ()
    {
        this.browser.selectedContentTypeIndex ().inc (1);
    }


    /** {@inheritDoc} */
    @Override
    public String getSelectedContentType ()
    {
        return "Result";
        // TODO API extension required - Currently not working in Bitwig 5, requires adaption to the
        // new browser
        // return this.browser.selectedContentTypeName ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public String [] getContentTypeNames ()
    {
        return this.browser.contentTypeNames ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean isPreviewEnabled ()
    {
        return this.browser.shouldAudition ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public void togglePreviewEnabled ()
    {
        this.browser.shouldAudition ().toggle ();
    }


    /** {@inheritDoc} */
    @Override
    public void setPreviewEnabled (final boolean isEnabled)
    {
        this.browser.shouldAudition ().set (isEnabled);
    }


    /** {@inheritDoc} */
    @Override
    public void replace (final IItem item)
    {
        final InsertionPoint insertionPoint;
        switch (item)
        {
            case final CursorDeviceImpl cursorDeviceImpl -> insertionPoint = cursorDeviceImpl.getCursorDevice ().replaceDeviceInsertionPoint ();
            case final SlotImpl slot -> insertionPoint = slot.getSlot ().replaceInsertionPoint ();
            case final DrumPadImpl drumPad -> insertionPoint = drumPad.getDrumPad ().insertionPoint ();
            default -> {
                return;
            }
        }

        final String name = item.getName ();
        this.infoText = "Replace: " + (name.isEmpty () ? "Empty" : name);

        this.browse (insertionPoint);
    }


    /** {@inheritDoc} */
    @Override
    public void addDevice (final IChannel channel)
    {
        this.infoText = "Add device to: " + channel.getName ();

        this.browse (((ChannelImpl) channel).getDeviceChain ().startOfDeviceChainInsertionPoint ());
    }


    /** {@inheritDoc} */
    @Override
    public void addDeviceToSelectedSlotChain (final ICursorDevice cursorDevice)
    {
        this.infoText = "Add device to: " + cursorDevice.getSelectedSlotChain ();

        this.browse (((CursorDeviceImpl) cursorDevice).getCursorSlot ().endOfDeviceChainInsertionPoint ());
    }


    /** {@inheritDoc} */
    @Override
    public void insertBeforeCursorDevice ()
    {
        this.infoText = INSERT_DEVICE_BEFORE + this.cursorDevice.name ().get ();

        this.browse (this.cursorDevice.exists ().get () ? this.cursorDevice.beforeDeviceInsertionPoint () : this.cursorTrack.startOfDeviceChainInsertionPoint ());
    }


    /** {@inheritDoc} */
    @Override
    public void insertAfterCursorDevice ()
    {
        this.infoText = INSERT_DEVICE_AFTER + this.cursorDevice.name ().get ();

        this.browse (this.cursorDevice.exists ().get () ? this.cursorDevice.afterDeviceInsertionPoint () : this.cursorTrack.endOfDeviceChainInsertionPoint ());
    }


    /** {@inheritDoc} */
    @Override
    public void toggleInsertionPoint ()
    {
        if (this.infoText.startsWith (INSERT_DEVICE_BEFORE))
            this.insertAfterCursorDevice ();
        else
            this.insertBeforeCursorDevice ();
    }


    /**
     * Insert a CLAP device directly by its CLAP ID (e.g. "com.jmoss.dsp-lab"), bypassing the
     * browser entirely. This reaches plug-ins that the popup browser's smart-collection column
     * cannot (the "Plug-ins" collection is not populated in the insertion popup). Inserts at the
     * end of the selected track's device chain, or after the cursor device if one exists.
     *
     * @param clapId The CLAP plugin ID
     */
    @Override
    public void insertClapDevice (final String clapId)
    {
        final InsertionPoint insertionPoint = this.cursorDevice.exists ().get () ? this.cursorDevice.afterDeviceInsertionPoint () : this.cursorTrack.endOfDeviceChainInsertionPoint ();
        if (insertionPoint != null)
            insertionPoint.insertCLAPDevice (clapId);
    }


    private void browse (final InsertionPoint insertionPoint)
    {
        this.stopBrowsing (false);

        if (insertionPoint == null)
            return;

        // Delay a bit to give the previous browser the chance to shutdown
        this.host.scheduleTask (insertionPoint::browse, 100);
    }


    /** {@inheritDoc} */
    @Override
    public void stopBrowsing (final boolean commitSelection)
    {
        if (commitSelection)
            this.browser.commit ();
        else
            this.browser.cancel ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean isActive ()
    {
        return this.browser.exists ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public void selectPreviousResult ()
    {
        this.cursorResult.selectPrevious ();
    }


    /** {@inheritDoc} */
    @Override
    public void selectNextResult ()
    {
        this.cursorResult.selectNext ();
    }


    /** {@inheritDoc} */
    @Override
    public void selectFirstResult ()
    {
        this.firstResultBank.scrollPosition ().set (0);
        final BrowserResultsItem first = this.firstResultBank.getItemAt (0);
        if (first.exists ().get ())
            first.isSelected ().set (true);
    }


    /** {@inheritDoc} */
    @Override
    public String getFirstResultName ()
    {
        final BrowserResultsItem first = this.firstResultBank.getItemAt (0);
        return first.exists ().get () ? first.name ().get () : "";
    }


    /** {@inheritDoc} */
    @Override
    public int getResultCount ()
    {
        return this.randomResultBank.itemCount ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public void selectResultAt (final int index)
    {
        final int count = this.getResultCount ();
        if (count <= 0)
            return;
        final int clamped = Math.max (0, Math.min (index, count - 1));
        final int anchor = count == 1 ? 0 : clamped > 0 ? clamped - 1 : 1;
        final boolean stepForward = clamped > 0;
        final int seq = ++this.selectResultSeq;
        this.randomResultBank.scrollPosition ().set (anchor);
        this.host.scheduleTask ( () -> {
            if (seq != this.selectResultSeq || !this.isActive ())
                return;
            final BrowserResultsItem item = this.randomResultBank.getItemAt (0);
            if (!item.exists ().get ())
                return;
            item.isSelected ().set (true);
            if (count > 1)
            {
                if (stepForward)
                    this.cursorResult.selectNext ();
                else
                    this.cursorResult.selectPrevious ();
            }
        }, 80);
    }


    /** {@inheritDoc} */
    @Override
    public String getSelectedResult ()
    {
        return this.cursorResult.name ().get ();
    }


    /**
     * Select the previous result page.
     */
    public void previousResultPage ()
    {
        this.resultsItemBank.scrollPageBackwards ();
    }


    /**
     * Select the next result page.
     */
    public void nextResultPage ()
    {
        this.resultsItemBank.scrollPageForwards ();
    }


    private IBrowserColumn [] createFilterColumns (final int count, final int numFilterColumnEntries)
    {
        final IBrowserColumn [] columns = new IBrowserColumn [count];
        for (int i = 0; i < count; i++)
            columns[i] = new BrowserColumnImpl (this.filterColumns[i], i, numFilterColumnEntries);
        return columns;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isSmartCollectionSelected (final String name)
    {
        final BrowserFilterItem item = this.findCollectionItem (this.smartCollectionBank, name);
        if (item != null)
            return item.isSelected ().get ();
        final BrowserFilterItem loc = this.findCollectionItem (this.locationBank, name);
        return loc != null && loc.isSelected ().get ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean toggleSmartCollection (final String name)
    {
        final BrowserFilterItem smart = this.findCollectionItem (this.smartCollectionBank, name);
        if (smart != null)
        {
            if (smart.isSelected ().get ())
            {
                this.smartCollectionWildcard.isSelected ().set (true);
                return false;
            }
            smart.isSelected ().set (true);
            return true;
        }

        final BrowserFilterItem loc = this.findCollectionItem (this.locationBank, name);
        if (loc != null)
        {
            if (loc.isSelected ().get ())
            {
                this.locationWildcard.isSelected ().set (true);
                return false;
            }
            loc.isSelected ().set (true);
            return true;
        }

        return false;
    }


    private BrowserFilterItem findCollectionItem (final BrowserFilterItemBank bank, final String name)
    {
        for (int i = 0; i < COLLECTION_BANK_SIZE; i++)
        {
            final BrowserFilterItem item = bank.getItemAt (i);
            if (item.exists ().get () && name.equalsIgnoreCase (item.name ().get ()))
                return item;
        }
        return null;
    }


    private IBrowserColumnItem [] createResultData (final int count)
    {
        final IBrowserColumnItem [] items = new IBrowserColumnItem [count];
        for (int i = 0; i < count; i++)
            items[i] = new BrowserColumnItemImpl (this.resultsItemBank.getItemAt (i), i);
        return items;
    }
}
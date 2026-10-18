/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.bdat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

// header, subHeaderPointers and pageBuffer are wired up by the parser after construction
// (setHeader,
// setSubHeaderPointers, the buffer load), so the constructor does not initialise them -- hence the
// Init suppression.
/**
 * One page of a SAS7BDAT file: its page header, its subheader pointers (loaded for metadata and
 * mixed pages), an in-memory copy of its bytes and, for the page types that can hold deleted rows,
 * the deleted-row markers. {@link ParserBdat} creates the metadata pages; the observation readers
 * create the later pages as they read them.
 * <p>
 * The page buffer has a single read position, so a page must not be used by two threads at once.
 */
@SuppressWarnings("NullAway.Init")
public class Page
{

    DatasetBdat dataset;

    long startByte;

    PageHeader header;

    List<SubHeaderPointer> subHeaderPointers;

    SeekableByteArrayInputStream pageBuffer;

    /**
     * Bit string marking deleted records: '0' = valid, '1' = deleted. Only populated for pages with
     * deleted records (Mixed2, Data2).
     */
    private @Nullable String deletedMarkers;

    /**
     * Creates an empty page of {@code dataset}; the reader sets its header, buffer and start offset
     * afterwards.
     *
     * @param dataset
     *            the dataset the page belongs to
     */
    public Page(DatasetBdat dataset)
    {
        this.dataset = dataset;
    }


    public void setHeader(PageHeader header)
    {
        this.header = header;
    }


    public long getStartByte()
    {
        return startByte;
    }


    /**
     * The page type decoded from the page header.
     *
     * @return the page type, or {@code null} when the stored type id is not a known one
     */
    public @Nullable PageType getPageType()
    {
        return header.getPageType();
    }


    /**
     * The block count from the page header: the rows in the page's data area plus, on a page that
     * has them, its subheaders.
     *
     * @return the block count
     */
    public long getBlockCount()
    {
        return header.blockCount;
    }


    /**
     * The number of entries in this page's subheader pointer table, from the page header.
     *
     * @return the subheader count
     */
    public int getSubHeaderCount()
    {
        return header.subHeaderCount;
    }


    public List<SubHeaderPointer> getSubHeaderPointers()
    {
        if (subHeaderPointers == null)
        {
            subHeaderPointers = new ArrayList<>();
        }
        return subHeaderPointers;
    }


    public void setSubHeaderPointers(List<SubHeaderPointer> subHeaderPointers)
    {
        this.subHeaderPointers = subHeaderPointers;
    }


    /**
     * Streams the loaded subheader pointers whose signature is {@link SubHeaderSignature#DATA},
     * i.e. the rows a compressed file stores as subheaders, in pointer order.
     *
     * @return the data subheader pointers
     */
    public Stream<SubHeaderPointer> getDataSubHeaderPointers()
    {
        return getSubHeaderPointers().stream()
                .filter(shp -> shp.getSignature() == SubHeaderSignature.DATA);
    }


    /**
     * Whether this page carries any observation row.
     * <p>
     * Observations reach a page two ways, and {@link #getTotalObservationCount()} is the sum of
     * both: block rows in the page's data area ({@link #getBlockObservationCount()}, non-zero for
     * {@code DATA}, {@code DATA2}, {@code MIXED1} and {@code MIXED2}) and compressed rows stored in
     * {@code DATA} subheaders ({@link #getHeaderObservationCount()}, which is how a compressed
     * {@code META} page carries data). This method is that same test, and asking it rather than
     * repeating the sum is the point of having it.
     * <p>
     * ⚠ It used to read {@code getPageType() == PageType.DATA && blockCount > 0}, which answered
     * <strong>false</strong> for three page types that do carry rows. The page type is a bit field:
     * ReadStat masks it with {@code SAS_PAGE_TYPE_MASK 0x0F00} before comparing
     * (<code>readstat_sas7bdat_read.c:923</code>), so {@code DATA2} (0x180) <em>is</em> a data page
     * and {@code MIXED2} (0x280) <em>is</em> a mix page -- the 0x80 bit only marks that the page
     * also holds deleted records. {@code MIXED1} (0x200) was excluded outright, and so was every
     * compressed {@code META} page. Corrected per owner ruling Q2, 2026-09-11.
     *
     * @return true if reading this page yields at least one observation
     */
    public Boolean hasObservations()
    {
        return getTotalObservationCount() > 0;
    }


    /**
     * The number of row slots on this page: {@link #getBlockObservationCount()} plus
     * {@link #getHeaderObservationCount()}. Deleted block rows are included.
     *
     * @return the row count of this page
     */
    public Long getTotalObservationCount()
    {
        return getBlockObservationCount() + getHeaderObservationCount();
    }


    /**
     * The number of rows in this page's data area, deleted rows included: on a mixed page the row
     * size subheader's mixed-page row count, capped at the dataset's row count; on a data page the
     * block count; 0 on any other page and on a page of unknown type.
     *
     * @return the block row count
     */
    public Long getBlockObservationCount()
    {

        PageType pt = getPageType();
        if (pt == null)
        {
            return 0L;
        }
        if (pt.mixed())
        {
            return Math.min(dataset.rowSizeSubHeader.getMixedPageRowCount(),
                    dataset.rowSizeSubHeader.getRowCount());
        }
        else if (pt.data)
        {
            return getBlockCount();
        }
        return 0L;
    }


    /**
     * The number of rows this page stores as data subheaders (compressed files).
     *
     * @return the count of loaded data subheader pointers
     */
    public Integer getHeaderObservationCount()
    {
        return (int) getDataSubHeaderPointers().count();
    }


    /**
     * Returns the byte offset within the page where block row data begins. On MIX pages the data
     * area follows the subheader pointers and may need 4 bytes of alignment padding to reach an
     * 8-byte boundary.
     * <p>
     * Some tools (notably Stat/Transfer) omit this padding. To handle both cases, the padding is
     * only applied when the 4 bytes at the candidate position look like filler (all zeros or all
     * spaces).
     */
    public long getDataAreaOffset()
    {
        // Memoized byte counts, not getXStruct().byteCount(): this runs once per page on every
        // worker thread and Struct.create allocates a fresh Struct plus token list each call.
        long offset = dataset.getPageHeaderByteCount()
                + ((long) dataset.getSubHeaderPointerByteCount() * getSubHeaderCount());
        long remainder = offset % 8;
        if (remainder != 0 && remainder != 4)
        {
            // On both shipped layouts remainder is 0 or 4 (64-bit: 40 + 24n = 0 mod 8; 32-bit:
            // 24 + 12n = 0 or 4 mod 8), and at remainder == 4 the three candidate readings of the
            // advance below - "+= remainder", "+= 4" and "+= 8 - remainder" - are identical, so
            // nothing distinguishes the original author's intent and no fixture can. If a header
            // or pointer size ever changes, silently guessing here would surface only as wrong
            // deleted-row flags in readDeletedMarkers(), so fail loudly instead (F-sas-10).
            throw new IllegalStateException("Unexpected data-area alignment remainder " + remainder
                    + " (offset " + offset + "); only 0 and 4 are known layouts");
        }
        if (remainder != 0 && pageBuffer != null)
        {
            pageBuffer.seek(offset);
            if (pageBuffer.available() >= 4)
            {
                byte[] pad = new byte[4];
                int padRead = pageBuffer.read(pad, 0, 4);
                if (padRead < 4)
                {
                    throw new IllegalStateException(
                            "short read in getDataAreaOffset: expected 4, got " + padRead);
                }
                boolean allZeros = pad[0] == 0 && pad[1] == 0 && pad[2] == 0 && pad[3] == 0;
                boolean allSpaces = pad[0] == 0x20 && pad[1] == 0x20 && pad[2] == 0x20
                        && pad[3] == 0x20;
                if (allZeros || allSpaces)
                {
                    offset += remainder;
                }
            }
        }
        return offset;
    }


    /**
     * Reads the deleted record bitmap from the page buffer. The bitmap is located after the
     * subheader pointers and row data, at an offset indicated by the deleted pointer in the page
     * header.
     *
     * Each bit corresponds to a data block row: '0' = valid record, '1' = deleted record.
     */
    public void readDeletedMarkers()
    {
        if (!header.hasDeletedRecords())
        {
            deletedMarkers = null;
            return;
        }

        int rowLength = dataset.rowSizeSubHeader.getRowLength().intValue();
        int numDataRows = header.blockCount - header.subHeaderCount;

        java.nio.ByteOrder byteOrder = dataset.header1.littleEndian
                ? java.nio.ByteOrder.LITTLE_ENDIAN
                : java.nio.ByteOrder.BIG_ENDIAN;
        long deletedPointer = header.getDeletedPointer(byteOrder);

        // Locate the bitmap from the SAME data-area start the row reader uses (which applies the
        // 4-byte alignment padding only when it is actually present). Computing the alignment
        // independently here could disagree with getDataAreaOffset() on non-SAS-written MIX pages
        // that omit the padding, reading the bitmap from the wrong offset.
        long bitmapOffset = getDataAreaOffset() + ((long) numDataRows * rowLength) + deletedPointer;

        int bitmapByteCount = (numDataRows + 7) / 8;

        pageBuffer.seek(bitmapOffset);
        byte[] bitmapBytes = new byte[bitmapByteCount];
        int bitmapRead = pageBuffer.read(bitmapBytes, 0, bitmapByteCount);
        if (bitmapRead < bitmapByteCount)
        {
            throw new IllegalStateException("short read in readDeletedMarkers: expected "
                    + bitmapByteCount + ", got " + bitmapRead);
        }

        StringBuilder sb = new StringBuilder(bitmapByteCount * 8);
        for (byte b : bitmapBytes)
        {
            sb.append(String.format("%8s", Integer.toString(b & 0xFF, 2)).replace(' ', '0'));
        }
        deletedMarkers = sb.toString();
    }


    /**
     * Returns whether the block row at the given index is deleted.
     *
     * @param blockIndex
     *            the zero-based index of the row within the data blocks
     * @return true if the row is deleted, false if valid
     */
    public boolean isBlockRowDeleted(long blockIndex)
    {
        if (deletedMarkers == null)
        {
            return false;
        }
        if (blockIndex < 0 || blockIndex >= deletedMarkers.length())
        {
            return false;
        }
        return deletedMarkers.charAt((int) blockIndex) == '1';
    }


    /**
     * Returns the deleted markers string, or null if not a page with deleted records.
     */
    public @Nullable String getDeletedMarkers()
    {
        return deletedMarkers;
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("[");
        builder.append(", getBlockCount()=");
        builder.append(getBlockCount());
        builder.append(", getSubHeaderCount()=");
        builder.append(getSubHeaderCount());
        builder.append(", startByte=");
        builder.append(startByte);
        builder.append(", subHeaderPointers=");
        builder.append(subHeaderPointers);
        builder.append("]");
        return builder.toString();
    }

}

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

import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenPrefix;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * The SAS7BDAT row size subheader (signature {@link SubHeaderSignature#ROW_SIZE}): the
 * dataset-level counts (row length, row count, deleted-row count, page size, rows per mixed page,
 * page counts, format and label subheaders on the first two pages carrying them) and the offsets
 * and lengths of the dataset label, creator software, creator process and compression-method text
 * in the first column text subheader. Its integer fields are 4 bytes wide in a 32-bit file
 * ({@link net.cumba.sasutils.bdat.x32.RowSizeSubHeader32}) and 8 in a 64-bit file
 * ({@link net.cumba.sasutils.bdat.x64.RowSizeSubHeader64}).
 */
@SuppressWarnings("NullAway.Init")
public abstract class RowSizeSubHeader extends SubHeader
{

    @StructToken(order = 137)
    public Short unknown14; // value 0

    @StructToken(order = 138)
    public Short unknown15; // value 0|8

    @StructToken(order = 139)
    public Short unknown16; // value 4

    /**
     * The text subheader index of the dataset label (SAS 9.4 writes 1 after a MODIFY puts the label
     * on an AMD page; measured FR-D14). 32-bit offset 350, 64-bit 678.
     */
    @StructToken(order = 140)
    public Short labelIndex;

    @StructToken(order = 150)
    public Short labelOffset; // 32-bit offset 352, 64-bit 680

    @StructToken(order = 160)
    public Short labelLength; // 32-bit offset 354, 64-bit 682

    @StructToken(order = 161)
    public Short unknown18; // value 0

    @StructToken(order = 162)
    public Short creatorSoftwareOffset; // value 20

    @StructToken(order = 170)
    public Short creatorSoftwareLength; // value of 8 indicates MXNAM and MXLAB valid := IMAXN

    @StructToken(order = 171)
    public Short unknown20; // value 0

    @StructToken(order = 180)
    public Short compressionMethodOffset;

    @StructToken(order = 190)
    public Short compressionMethodLength;

    @StructToken(order = 191)
    public Short unknown21; // value 0

    @StructToken(order = 192)
    public Short unknown22; // value 12

    @StructToken(order = 193)
    public Short unknown23; // value 8

    @StructToken(order = 194)
    public Short unknown24; // value 0

    @StructToken(order = 200)
    public Short creatorProcOffset; // offset 374

    @StructToken(order = 210)
    public Short creatorProcLength; // offset 374

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.Bytes,
                    constant = "000000000000000000000000000000000000000000000000000000000000000000000000",
                    validate = false)
    })
    @StructToken(order = 212)
    public Short unknown26; // value 4

    @StructToken(order = 213)
    public Short unknown27; // value 1

    @StructToken(order = 220)
    public Short columnTextHeadersCount; // offset 416

    @StructToken(order = 230)
    public Short columnNameMaxLength; // offset 418

    @StructToken(order = 240)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes, constant = "000000000000000000000000",
                    validate = false)
    })
    public Short columnLabelMaxLength; // offset 420

    @StructToken(order = 250)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes,
                    constant = "000000000000000000000000000000000000000000000000000000",
                    validate = false)
    })
    public Short fullPageRowsCount; // offset 434

    @StructToken(order = 251)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes, constant = "000000000000000000000000",
                    validate = false)
    })
    public Byte unknown28;

    public Short getLabelOffset()
    {
        return labelOffset;
    }


    public Short getLabelLength()
    {
        return labelLength;
    }


    public Short getCompressionMethodOffset()
    {
        return compressionMethodOffset;
    }


    public Short getCompressionMethodLength()
    {
        return compressionMethodLength;
    }


    public Short getCreatorProcOffset()
    {
        return creatorProcOffset;
    }


    public Short getCreatorProcLength()
    {
        return creatorProcLength;
    }


    public Short getUnknown14()
    {
        return unknown14;
    }


    public void setUnknown14(Short unknown14)
    {
        this.unknown14 = unknown14;
    }


    public Short getUnknown15()
    {
        return unknown15;
    }


    public void setUnknown15(Short unknown15)
    {
        this.unknown15 = unknown15;
    }


    public Short getUnknown16()
    {
        return unknown16;
    }


    public void setUnknown16(Short unknown16)
    {
        this.unknown16 = unknown16;
    }


    /**
     * The text subheader index of the dataset label.
     *
     * @return the index into {@link DatasetBdat#getStringSubHeaders()}
     */
    public Short getLabelIndex()
    {
        return labelIndex;
    }


    public void setLabelIndex(Short aLabelIndex)
    {
        this.labelIndex = aLabelIndex;
    }


    public Short getUnknown18()
    {
        return unknown18;
    }


    public void setUnknown18(Short unknown18)
    {
        this.unknown18 = unknown18;
    }


    public Short getCreatorSoftwareOffset()
    {
        return creatorSoftwareOffset;
    }


    public Short getCreatorSoftwareLength()
    {
        return creatorSoftwareLength;
    }


    public Short getUnknown20()
    {
        return unknown20;
    }


    public void setUnknown20(Short unknown20)
    {
        this.unknown20 = unknown20;
    }


    public Short getUnknown21()
    {
        return unknown21;
    }


    public void setUnknown21(Short unknown21)
    {
        this.unknown21 = unknown21;
    }


    public Short getUnknown22()
    {
        return unknown22;
    }


    public void setUnknown22(Short unknown22)
    {
        this.unknown22 = unknown22;
    }


    public Short getUnknown23()
    {
        return unknown23;
    }


    public void setUnknown23(Short unknown23)
    {
        this.unknown23 = unknown23;
    }


    public Short getUnknown24()
    {
        return unknown24;
    }


    public void setUnknown24(Short unknown24)
    {
        this.unknown24 = unknown24;
    }


    public Short getUnknown26()
    {
        return unknown26;
    }


    public void setUnknown26(Short unknown26)
    {
        this.unknown26 = unknown26;
    }


    public Short getUnknown27()
    {
        return unknown27;
    }


    public void setUnknown27(Short unknown27)
    {
        this.unknown27 = unknown27;
    }


    public Byte getUnknown28()
    {
        return unknown28;
    }


    public void setUnknown28(Byte unknown28)
    {
        this.unknown28 = unknown28;
    }


    public void setCreatorSoftwareOffset(Short creatorSoftwareOffset)
    {
        this.creatorSoftwareOffset = creatorSoftwareOffset;
    }


    public void setCreatorSoftwareLength(Short creatorSoftwareLength)
    {
        this.creatorSoftwareLength = creatorSoftwareLength;
    }


    public void setCompressionMethodOffset(Short compressionMethodOffset)
    {
        this.compressionMethodOffset = compressionMethodOffset;
    }


    public void setCompressionMethodLength(Short compressionMethodLength)
    {
        this.compressionMethodLength = compressionMethodLength;
    }


    public void setCreatorProcOffset(Short creatorProcOffset)
    {
        this.creatorProcOffset = creatorProcOffset;
    }


    public void setCreatorProcLength(Short creatorProcLength)
    {
        this.creatorProcLength = creatorProcLength;
    }


    public void setColumnTextHeadersCount(Short columnTextHeadersCount)
    {
        this.columnTextHeadersCount = columnTextHeadersCount;
    }


    public void setColumnNameMaxLength(Short columnNameMaxLength)
    {
        this.columnNameMaxLength = columnNameMaxLength;
    }


    public void setColumnLabelMaxLength(Short columnLabelMaxLength)
    {
        this.columnLabelMaxLength = columnLabelMaxLength;
    }


    public void setFullPageRowsCount(Short fullPageRowsCount)
    {
        this.fullPageRowsCount = fullPageRowsCount;
    }


    /**
     * Whether the rows are compressed: true when the compression-method text has a non-zero length.
     *
     * @return true for a compressed dataset
     */
    public Boolean getCompressed()
    {
        return compressionMethodLength > 0;
    }


    /**
     * The length in bytes of one uncompressed row.
     *
     * @return the row length
     */
    public abstract Long getRowLength();


    /**
     * The total number of rows, including the rows marked deleted.
     *
     * @return the row count
     */
    public abstract Long getRowCount();


    /**
     * The number of rows marked deleted; they are included in {@link #getRowCount()}.
     *
     * @return the deleted-row count
     */
    public abstract Long getDeletedRowCount();


    /**
     * The first of the two fields readers have called column counts. They are not a split of the
     * column count (that is {@link ColumnSizeSubHeader#getNumColumns()}): in files SAS 9.4 wrote,
     * this one is the number of format and label subheaders on the first page that carries any, and
     * {@link #getColumnCountP2()} the number on the second. Their sum is the column count only
     * while those subheaders fit on two pages.
     *
     * @return the first field
     */
    public abstract Long getColumnCountP1();


    /**
     * The second of the two fields readers have called column counts; see
     * {@link #getColumnCountP1()}.
     *
     * @return the second field
     */
    public abstract Long getColumnCountP2();


    /**
     * The page size in bytes as this subheader records it; the reader takes the page size from the
     * file header ({@link Header3#getPageSize()}).
     *
     * @return the page size
     */
    public abstract Long getPageSize();


    /**
     * The number of rows on a mixed page as this subheader records it;
     * {@link Page#getBlockObservationCount()} uses the smaller of it and the row count.
     *
     * @return the mixed-page row count
     */
    public abstract Long getMixedPageRowCount();


    /**
     * The page sequence value stored in this subheader; the reader does not use it.
     *
     * @return the stored page sequence value
     */
    public abstract Integer getPageSequence();


    /**
     * The count of pages with subheaders as this subheader records it; the reader does not use it.
     *
     * @return the stored count
     */
    public abstract Long getPagesWithSubHeadersCount();


    /**
     * The second copy of {@link #getPagesWithSubHeadersCount()} stored later in this subheader; the
     * reader does not use it.
     *
     * @return the stored count
     */
    public abstract Long getPagesWithSubHeadersCountDuplicate();


    /**
     * The page count as this subheader records it; the reader iterates over the file header's count
     * ({@link Header3#getPageCount()}) instead.
     *
     * @return the stored page count
     */
    public abstract Long getPageCount();

}

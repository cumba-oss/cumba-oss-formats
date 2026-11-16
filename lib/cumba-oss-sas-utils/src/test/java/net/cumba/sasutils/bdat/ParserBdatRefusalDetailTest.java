package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/**
 * What the BDAT parser says when it refuses a file, field by field (Pitest PF-formats round 2): the
 * row size subheader missing before a page needs it or after the metadata pages; a name, format or
 * dataset label in a text subheader the file does not hold, named by its column; a reference to
 * exactly one text subheader past the last; and which header field of a reopened source differs.
 * The files are SAS 9.4's own ({@code sas-oracle-amd/}, 64-bit little-endian), patched one field at
 * a time; every offset a patch uses is first checked against what the unpatched file parses to.
 */
class ParserBdatRefusalDetailTest
{

    private static final String DIR = "sas-oracle-amd/";

    /** The page type of a 64-bit page header. */
    private static final int PAGE_TYPE = 32;

    private static byte[] gunzip(String aMember) throws IOException
    {
        try (InputStream in = ParserBdatRefusalDetailTest.class
                .getResourceAsStream(DIR + aMember + ".sas7bdat.gz"))
        {
            assertNotNull(in, "fixture missing: " + DIR + aMember + ".sas7bdat.gz");
            try (InputStream gz = new GZIPInputStream(in))
            {
                return gz.readAllBytes();
            }
        }
    }


    private static ByteBuffer le(byte[] aBytes)
    {
        return ByteBuffer.wrap(aBytes).order(ByteOrder.LITTLE_ENDIAN);
    }


    private static DatasetBdat parse(byte[] aBytes) throws IOException
    {
        return new ParserBdat().parseDataset(new ByteArrayInputStream(aBytes));
    }


    private static String refusal(byte[] aBytes)
    {
        return assertThrows(IOException.class, () -> parse(aBytes)).getMessage();
    }


    /** The header length (64-bit, a1 = 4: offset 200), which is where page 1 begins. */
    private static int headerLength(byte[] aBytes)
    {
        return le(aBytes).getInt(200);
    }


    /** The offset of page 1's first subheader whose signature is {@code aSignature}. */
    private static int subHeader(byte[] aBytes, long aSignature)
    {
        ByteBuffer b = le(aBytes);
        int page = headerLength(aBytes);
        int count = b.getShort(page + 36) & 0xFFFF;
        for (int i = 0; i < count; i++)
        {
            int at = page + 40 + 24 * i;
            int offset = (int) b.getLong(at);
            if (aBytes[at + 16] != 1 && b.getLong(page + offset) == aSignature)
            {
                return page + offset;
            }
        }
        throw new AssertionError("no subheader " + Long.toHexString(aSignature) + " on page 1");
    }


    /** The offset of the three consecutive shorts (index, offset, length) inside a subheader. */
    private static int triple(byte[] aBytes, int aFrom, int aTo, short aIndex, short aOffset,
            short aLength)
    {
        ByteBuffer b = le(aBytes);
        for (int at = aFrom; at + 6 <= aTo; at += 2)
        {
            if (b.getShort(at) == aIndex && b.getShort(at + 2) == aOffset
                    && b.getShort(at + 4) == aLength)
            {
                return at;
            }
        }
        throw new AssertionError("reference triple not found");
    }

    // ==================== The row size subheader ====================


    /** A first page of a type that is neither META nor DATA needs the row size: refused by page. */
    @Test
    void aFirstPageThatNeedsTheRowSizeIsNamed() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        le(bytes).putShort(headerLength(bytes) + PAGE_TYPE, (short) -28672); // COMP

        assertEquals("Page 1 is read before the file holds no row size subheader; the file is not"
                + " a valid SAS7BDAT file", refusal(bytes));
    }


    /** A pure DATA first page ends the metadata pass with no row size: the pass is refused. */
    @Test
    void metadataPagesWithoutTheRowSizeAreRefused() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        le(bytes).putShort(headerLength(bytes) + PAGE_TYPE, (short) 256); // DATA

        assertEquals("The metadata pages hold no row size subheader; the file is not a valid"
                + " SAS7BDAT file", refusal(bytes));
    }

    // ==================== References into the text subheaders ====================


    /** Column 1's name in text subheader 7, of a file whose metadata pass read every page. */
    @Test
    void aNameInATextSubheaderTheFileLacksIsNamedByItsColumn() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        DatasetBdat parsed = parse(bytes);
        ColumnName name = parsed.columnNamesSubHeader.getColumnNames().get(0);
        int names = subHeader(bytes, -1L);
        int at = triple(bytes, names, names + 200, name.index, name.start, name.length);
        le(bytes).putShort(at, (short) 7);

        String m = refusal(bytes);
        assertTrue(
                m.startsWith("Column 1: its name is in text subheader 7, but the file holds only "),
                m);
    }


    /** Column 1's format in text subheader 7. */
    @Test
    void aFormatInATextSubheaderTheFileLacksIsNamedByItsColumn() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        FormatAndLabelSubHeader first = parse(bytes).getFormatAndLabelSubHeaders().findFirst()
                .orElseThrow();
        assertTrue(first.formatLength != 0, "column 1 of the fixture has a format");
        int fal = subHeader(bytes, 0xFFFFFFFFFFFFFBFEL);
        int at = triple(bytes, fal, fal + 64, first.formatIndex, first.formatOffset,
                first.formatLength);
        le(bytes).putShort(at, (short) 7);

        String m = refusal(bytes);
        assertTrue(m.startsWith("Column 1: its format is in text subheader 7, but the file holds"),
                m);
    }


    /** The dataset label in text subheader 7. */
    @Test
    void aDatasetLabelInATextSubheaderTheFileLacksIsNamed() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        RowSizeSubHeader rowSize = parse(bytes).rowSizeSubHeader;
        assertTrue(rowSize.labelLength != 0, "the fixture has a dataset label");
        int rs = subHeader(bytes, 0x00000000F7F7F7F7L);
        int at = triple(bytes, rs, rs + 808, rowSize.labelIndex, rowSize.labelOffset,
                rowSize.labelLength);
        le(bytes).putShort(at, (short) 7);

        String m = refusal(bytes);
        assertTrue(
                m.startsWith("The dataset label is in text subheader 7, but the file holds only"),
                m);
        assertFalse(m.contains("cannot be read again"), "every page was read: nothing is behind");
    }


    /** Exactly one text subheader past the last one the file holds is refused like any other. */
    @Test
    void aReferenceOnePastTheLastTextSubheaderIsRefused() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        DatasetBdat parsed = parse(bytes);
        short held = (short) parsed.getStringSubHeaders().count();
        RowSizeSubHeader rowSize = parsed.rowSizeSubHeader;
        int rs = subHeader(bytes, 0x00000000F7F7F7F7L);
        int at = triple(bytes, rs, rs + 808, rowSize.labelIndex, rowSize.labelOffset,
                rowSize.labelLength);
        le(bytes).putShort(at, held);

        assertEquals("The dataset label is in text subheader " + held + ", but the file holds only "
                + held + " text subheader(s)", refusal(bytes));
    }

    // ==================== A reopened source that is not the same file ====================


    private static String reopenedWith(int aField, byte[] aValue) throws IOException
    {
        byte[] bytes = gunzip("amd_labels_p8k");
        byte[] other = bytes.clone();
        System.arraycopy(aValue, 0, other, aField, aValue.length);
        IOException e = assertThrows(IOException.class, () -> new ParserBdat().parseDataset(null,
                null, new ByteArrayInputStream(bytes), () -> new ByteArrayInputStream(other)));
        return e.getMessage();
    }


    private static byte[] intLe(int aValue)
    {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(aValue).array();
    }


    private static byte[] longLe(long aValue)
    {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(aValue).array();
    }


    /**
     * Each header field the second read compares is named when it alone differs: header size (at
     * 200), page size (204), page count (208), created (168) and modified (176) timestamps.
     */
    @Test
    void eachChangedHeaderFieldOfAReopenedSourceIsNamed() throws IOException
    {
        byte[] bytes = gunzip("amd_labels_p8k");
        Header3 h = new ParserBdat().parseDataset(null, null, new ByteArrayInputStream(bytes),
                () -> new ByteArrayInputStream(bytes)).header3;
        int headerSize = h.headerSize;
        int pageSize = h.pageSize;
        long pageCount = h.getPageCount();
        double created = h.createdTimestamp;
        double modified = h.modifiedTimestamp;
        ByteBuffer b = le(bytes);
        assertEquals(headerSize, b.getInt(200));
        assertEquals(pageSize, b.getInt(204));
        assertEquals(pageCount, b.getLong(208));
        assertEquals(created, b.getDouble(168));
        assertEquals(modified, b.getDouble(176));

        String prefix = "The source changed between the two reads: the reopened source's ";
        assertEquals(
                prefix + "header size (" + (headerSize + 8) + " vs " + headerSize
                        + ") differs from the first read's",
                reopenedWith(200, intLe(headerSize + 8)));
        assertEquals(
                prefix + "page size (" + (pageSize + 8) + " vs " + pageSize
                        + ") differs from the first read's",
                reopenedWith(204, intLe(pageSize + 8)));
        assertEquals(
                prefix + "page count (" + (pageCount + 1) + " vs " + pageCount
                        + ") differs from the first read's",
                reopenedWith(208, longLe(pageCount + 1)));
        assertEquals(prefix + "created timestamp differs from the first read's",
                reopenedWith(168, longLe(Double.doubleToLongBits(created + 1))));
        assertEquals(prefix + "modified timestamp differs from the first read's",
                reopenedWith(176, longLe(Double.doubleToLongBits(modified + 1))));
    }
}

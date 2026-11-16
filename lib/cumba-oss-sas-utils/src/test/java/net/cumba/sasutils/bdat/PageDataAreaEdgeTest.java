package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Two edges of {@link Page} that {@code PageDeletedRowsTest} leaves open (Pitest PF-formats round
 * 2): the alignment padding when it is the last four bytes of the page buffer, and the first row of
 * the deleted-record bitmap. Built the same way, on the 32-bit host dataset whose data area starts
 * at 36 for one subheader pointer.
 */
class PageDataAreaEdgeTest
{

    private DatasetBdat dataset;

    @BeforeEach
    void parseHostDataset(@TempDir Path dir) throws IOException
    {
        Path file = dir.resolve("host.sas7bdat");
        try (InputStream in = PageDataAreaEdgeTest.class
                .getResourceAsStream("data_page_with_deleted_3x997.sas7bdat"))
        {
            assertNotNull(in, "fixture missing");
            Files.copy(in, file);
        }
        dataset = new ParserBdat().parseDataset(file.toFile());
        assertEquals(21, dataset.rowSizeSubHeader.getRowLength().intValue());
        assertEquals(24, dataset.getPageHeaderByteCount());
        assertEquals(12, dataset.getSubHeaderPointerByteCount());
    }


    private Page page(int aPageTypeId, byte[] aBuffer)
    {
        Page page = new Page(dataset);
        PageHeader header = new PageHeader()
        {

            @Override
            public long getDeletedPointer(ByteOrder aByteOrder)
            {
                return 100L;
            }
        };
        header.setPageTypeId((short) aPageTypeId);
        header.setBlockCount((short) 9);
        header.setSubHeaderCount((short) 1);
        page.setHeader(header);
        page.setSubHeaderPointers(new ArrayList<>());
        page.pageBuffer = new SeekableByteArrayInputStream(aBuffer);
        return page;
    }


    /** Padding that ends the buffer exactly (bytes 36..39 of 40) is still padding. */
    @Test
    void paddingThatEndsTheBufferIsSkipped()
    {
        assertEquals(40, page(PageType.MIXED1.id, new byte[40]).getDataAreaOffset());
    }


    /** Bit 7 of the first bitmap byte is row 0: 0x80 deletes row 0 and no other. */
    @Test
    void theFirstRowOfTheBitmapCanBeDeleted()
    {
        byte[] buffer = new byte[1024];
        buffer[40 + 8 * 21 + 100] = (byte) 0x80;
        Page page = page(PageType.MIXED2.id, buffer);
        page.readDeletedMarkers();

        assertEquals("10000000", page.getDeletedMarkers());
        assertTrue(page.isBlockRowDeleted(0));
        assertFalse(page.isBlockRowDeleted(1));
    }
}

package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.PositionAwareInputStream;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The BDAT reader's less-travelled entry points and contracts, on SAS 9.4's own files
 * ({@code sas-oracle-amd/}; Pitest PF-formats round 2): the stream overloads of
 * {@link ParserBdat#parseDataset}, the raw-text accessor of the debug log, the page producer
 * yielding observation pages only, the observation stream closing its file, the observation
 * iterator stopping at the dataset's row count, and the classifier probing a pointer exactly one
 * signature long.
 */
class BdatEntryPointsTest
{

    private static final String DIR = "sas-oracle-amd/";

    @TempDir
    Path dir;

    private static byte[] gunzip(String aMember) throws IOException
    {
        try (InputStream in = BdatEntryPointsTest.class
                .getResourceAsStream(DIR + aMember + ".sas7bdat.gz"))
        {
            assertNotNull(in, "fixture missing: " + DIR + aMember + ".sas7bdat.gz");
            try (InputStream gz = new GZIPInputStream(in))
            {
                return gz.readAllBytes();
            }
        }
    }


    private Path file(byte[] aBytes) throws IOException
    {
        Path file = Files.createTempFile(dir, "entry", ".sas7bdat");
        Files.write(file, aBytes);
        return file;
    }


    /** The library-and-stream overload reads the dataset. */
    @Test
    void theLibraryAndStreamOverloadParses() throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(null,
                new ByteArrayInputStream(gunzip("amd_base_p8k")));
        assertNotNull(dataset);
        assertEquals(12, dataset.getVariables().size());
    }


    /** A position-aware stream is used as it is and left open. */
    @Test
    void aPositionAwareStreamIsUsedAndLeftOpen() throws IOException
    {
        byte[] bytes = gunzip("amd_base_p8k");
        try (PositionAwareInputStream in = new PositionAwareInputStream(
                new ByteArrayInputStream(bytes)))
        {
            DatasetBdat dataset = new ParserBdat().parseDataset(null, null, in);
            assertNotNull(dataset);
            assertEquals(12, dataset.getVariables().size());
            long at = in.getPosition();
            assertTrue(at > 0, "the parse read from the stream itself");
            assertTrue(in.read() >= 0, "the stream is still open");
            assertEquals(at + 1, in.getPosition());
        }
    }


    /** The debug log's raw text of a slice is its bytes as ISO-8859-1. */
    @Test
    void theRawTextOfTheDatasetLabelIsItsBytes() throws IOException
    {
        DatasetBdat dataset = new ParserBdat()
                .parseDataset(new ByteArrayInputStream(gunzip("amd_zero_pdef")));
        RowSizeSubHeader rowSize = dataset.rowSizeSubHeader;
        Optional<String> label = dataset.getDataSetLabel();
        assertTrue(label.isPresent(), "the fixture has a dataset label");

        assertEquals(label, dataset.rawSubHeaderText(rowSize.getLabelIndex(),
                rowSize.getLabelOffset(), rowSize.getLabelLength()));
    }


    /** The producer yields the pages that carry observations, never a metadata-only page. */
    @Test
    void theProducerYieldsObservationPagesOnly() throws IOException
    {
        byte[] bytes;
        try (InputStream in = BdatEntryPointsTest.class
                .getResourceAsStream("mixed_formats2_85x55.sas7bdat"))
        {
            assertNotNull(in, "fixture missing: mixed_formats2_85x55.sas7bdat");
            bytes = in.readAllBytes();
        }
        DatasetBdat dataset = new ParserBdat().parseDataset(new ByteArrayInputStream(bytes));
        assertTrue(dataset.getPages().stream().anyMatch(p -> p.getTotalObservationCount() == 0),
                "the metadata pass holds a page without observations");

        BdatPageProducer producer = new BdatPageProducer(dataset,
                new PositionAwareInputStream(new ByteArrayInputStream(bytes)));
        int pages = 0;
        while (producer.hasNext())
        {
            Page page = producer.next();
            assertTrue(page.getTotalObservationCount() > 0, "page " + pages);
            pages++;
        }
        assertTrue(pages > 0);
    }


    /** Closing the observation stream closes the file it was handed. */
    @Test
    void closingTheObservationStreamClosesItsFile() throws IOException
    {
        Path file = file(gunzip("amd_base_p8k"));
        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        RandomAccessFileInputStream handle = new RandomAccessFileInputStream(
                new RandomAccessFile(file.toFile(), "r"), true);
        try (Stream<Observation> rows = dataset.streamObservations(handle))
        {
            assertEquals(5000, rows.count());
        }
        assertThrows(IOException.class, handle::read);
    }


    /**
     * The observation iterator stops at the dataset's row count, not at the pages' end: a row count
     * one short of the rows the pages hold yields one row fewer.
     */
    @Test
    void theIteratorStopsAtTheRowCount() throws IOException
    {
        byte[] bytes = gunzip("amd_base_p8k");
        DatasetBdat parsed = new ParserBdat().parseDataset(new ByteArrayInputStream(bytes));
        long rowCount = parsed.rowSizeSubHeader.getRowCount();
        assertEquals(5000, rowCount);
        // the row count field of page 1's row size subheader (64-bit LE)
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int at = -1;
        int page = b.getInt(200);
        for (int i = page; i + 8 <= page + parsed.header3.pageSize; i += 8)
        {
            if (b.getLong(i) == 0x00000000F7F7F7F7L)
            {
                at = i;
                break;
            }
        }
        assertTrue(at > 0, "row size subheader");
        int field = -1;
        for (int i = at; i < at + 120; i += 8)
        {
            if (b.getLong(i) == rowCount
                    && b.getLong(i - 8) == parsed.rowSizeSubHeader.getRowLength())
            {
                field = i;
                break;
            }
        }
        assertTrue(field > 0, "row count field");
        b.putLong(field, rowCount - 1);

        Path file = file(bytes);
        DatasetBdat shorter = new ParserBdat().parseDataset(file.toFile());
        assertEquals(rowCount - 1, shorter.getRowCount());
        try (Stream<Observation> rows = shorter.streamObservations(file.toFile()))
        {
            assertEquals(rowCount - 1, rows.count());
        }
    }


    /** A pointer exactly one signature (8 bytes) long is probed for one, and can be text. */
    @Test
    void aPointerExactlyOneSignatureLongIsProbed() throws IOException
    {
        byte[] bytes;
        try (InputStream in = BdatEntryPointsTest.class
                .getResourceAsStream("sas-oracle/run_char.sas7bdat"))
        {
            assertNotNull(in, "fixture missing: sas-oracle/run_char.sas7bdat");
            bytes = in.readAllBytes();
        }
        DatasetBdat dataset = new ParserBdat().parseDataset(new ByteArrayInputStream(bytes));
        assertEquals(8, dataset.header1.getIntegerLength(), "a 64-bit fixture");

        assertEquals(1, ParserBdat.collectTrailingText(dataset,
                metaPageWithOnePointer(dataset.header3.getPageSize(), 8), 0L));
        assertEquals(0,
                ParserBdat.collectTrailingText(dataset,
                        metaPageWithOnePointer(dataset.header3.getPageSize(), 7), 0L),
                "a shorter pointer is not probed");
    }


    /** A 64-bit LE META page, one uncompressed category-B pointer at 1000, column text inside. */
    private static byte[] metaPageWithOnePointer(int aPageSize, long aLength)
    {
        byte[] page = new byte[aPageSize];
        ByteBuffer b = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(32, (short) 0); // META
        b.putShort(34, (short) 1); // blocks
        b.putShort(36, (short) 1); // subheaders
        b.putLong(40, 1000L);
        b.putLong(48, aLength);
        page[56] = 0; // uncompressed
        page[57] = 1; // category B
        b.putLong(1000, -3L); // the column text signature 0xFFFFFFFFFFFFFFFD
        b.putShort(1008, (short) 80);
        return page;
    }


    /** The subheader setters wire the subheader to the dataset they are given to. */
    @Test
    void theColumnSubheaderSettersWireTheDataset()
    {
        DatasetBdat dataset = new DatasetBdat();
        ColumnNamesSubHeader names = new ColumnNamesSubHeader();
        ColumnAttributesSubHeader attributes = new ColumnAttributesSubHeader();

        dataset.setColumnNamesSubHeader(names);
        dataset.setColumnAttributesSubHeader(attributes);

        assertSame(dataset, names.getDataset());
        assertSame(dataset, attributes.getDataset());
    }


    /** The three-argument row reader reads one row of an uncompressed dataset as stored. */
    @Test
    void theThreeArgumentRowReaderReadsAStoredRow() throws IOException
    {
        DatasetBdat dataset = new ParserBdat()
                .parseDataset(new ByteArrayInputStream(gunzip("amd_base_p8k")));
        int rowLength = dataset.getRowLength().intValue();
        byte[] row = new byte[rowLength];
        for (int i = 0; i < rowLength; i++)
        {
            row[i] = (byte) (i + 1);
        }

        assertArrayEquals(row, ObservationIteratorBdat2.readRowFromStream(dataset,
                new ByteArrayInputStream(row), rowLength));
    }


    /**
     * A name the overriding charset cannot decode names the 1-based byte of the failure: GBK's B2
     * E2 is malformed UTF-8 at its first byte.
     */
    @Test
    void anUndecodableNameNamesItsFirstBadByteOneBased() throws IOException
    {
        DatasetBdat gbk = new ParserBdat().parseDataset(new File(
                System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/encoding/chinese_column_works.sas7bdat"));
        gbk.setTextCharset(StandardCharsets.UTF_8);

        UncheckedIOException e = assertThrows(UncheckedIOException.class,
                () -> gbk.getVariables().get(0).getName());
        assertTrue(e.getCause().getMessage().endsWith(" at byte 1)"), e.getCause().getMessage());
    }
}

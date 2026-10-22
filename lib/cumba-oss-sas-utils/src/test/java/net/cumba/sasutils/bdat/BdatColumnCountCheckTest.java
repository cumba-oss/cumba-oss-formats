package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The parser's column count check, driven by byte edits of a real 32-bit fixture
 * ({@code numeric1_15x4733}: 15 columns, all column metadata in the subheaders of page 0).
 *
 * <p>
 * The column count is the column size subheader's. {@link DatasetBdat#getVariables()} pairs every
 * column with a name, an attributes entry and a format and label subheader, so a file that
 * describes fewer of any of the three than it declares columns is refused while it is parsed, with
 * the counts named, instead of failing later with a bare {@code NoSuchElementException}. A file
 * with no column size subheader records no column count and is refused naming that subheader. Each
 * edit takes away exactly one entry of one kind, so each term of the check is needed on its own.
 * </p>
 */
class BdatColumnCountCheckTest
{

    private static final String FIXTURE = "numeric1_15x4733.sas7bdat";

    /** 32-bit page header: the subheader count at 20, the pointers from 24, 12 bytes each. */
    private static final int POINTER_COUNT_OFFSET = 20;

    private static final int FIRST_POINTER_OFFSET = 24;

    private static final int POINTER_SIZE = 12;

    private static final int COMPRESSION_TRUNCATED = 1;

    private static final int COLUMN_NAME_SIZE = 8;

    private static final int COLUMN_ATTRIBUTES_SIZE_32 = 12;

    @TempDir
    Path tempDir;

    @Test
    void theUneditedFixtureHasAsManyEntriesOfEachKindAsColumns() throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(write(fixtureBytes()));
        assertEquals(15L, dataset.getColumnCount());
        assertEquals(15, dataset.getVariables().size());
    }


    @Test
    void oneFormatAndLabelSubheaderTooFewIsRefusedNamingTheCounts() throws IOException
    {
        byte[] bytes = fixtureBytes();
        // The page's last real format and label pointer, marked truncated: its subheader is no
        // longer read, and the pointer gets no signature.
        bytes[lastPointer(bytes, SubHeaderSignature.FORMAT_AND_LABEL) + 8] = COMPRESSION_TRUNCATED;
        assertRefused(bytes,
                "Column Count Mismatch: 15 columns, but 15 names, 15 attributes and 14 formats and labels");
    }


    @Test
    void oneColumnNameTooFewIsRefusedNamingTheCounts() throws IOException
    {
        byte[] bytes = fixtureBytes();
        // The entry count of a names subheader follows from its pointer's length.
        shortenPointer(bytes, lastPointer(bytes, SubHeaderSignature.COLUMN_NAME), COLUMN_NAME_SIZE);
        assertRefused(bytes,
                "Column Count Mismatch: 15 columns, but 14 names, 15 attributes and 15 formats and labels");
    }


    @Test
    void oneColumnAttributesEntryTooFewIsRefusedNamingTheCounts() throws IOException
    {
        byte[] bytes = fixtureBytes();
        shortenPointer(bytes, lastPointer(bytes, SubHeaderSignature.COLUMN_ATTRIBUTES),
                COLUMN_ATTRIBUTES_SIZE_32);
        assertRefused(bytes,
                "Column Count Mismatch: 15 columns, but 15 names, 14 attributes and 15 formats and labels");
    }


    @Test
    void aFileWithoutAColumnSizeSubheaderIsRefusedNamingIt() throws IOException
    {
        byte[] bytes = fixtureBytes();
        bytes[lastPointer(bytes, SubHeaderSignature.COLUMN_SIZE) + 8] = COMPRESSION_TRUNCATED;
        assertRefused(bytes, "No column size subheader: the file does not record its column count");
    }


    private void assertRefused(byte[] aBytes, String aMessage) throws IOException
    {
        File file = write(aBytes);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new ParserBdat().parseDataset(file));
        assertEquals(aMessage, ex.getMessage());
    }


    /**
     * The byte offset of the last pointer on page 0 whose subheader carries {@code aSignature} and
     * that is not marked truncated.
     */
    private static int lastPointer(byte[] aBytes, SubHeaderSignature aSignature)
    {
        ByteBuffer buf = ByteBuffer.wrap(aBytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x22, aBytes[32], "fixture: a 32-bit file");
        assertEquals(1, aBytes[37], "fixture: little-endian");
        int page = buf.getInt(196);
        int count = Short.toUnsignedInt(buf.getShort(page + POINTER_COUNT_OFFSET));
        int found = -1;
        for (int i = 0; i < count; i++)
        {
            int pointer = page + FIRST_POINTER_OFFSET + i * POINTER_SIZE;
            int offset = buf.getInt(pointer);
            int length = buf.getInt(pointer + 4);
            if (length > 0 && aBytes[pointer + 8] != COMPRESSION_TRUNCATED
                    && aSignature == SubHeaderSignature.fromId((long) buf.getInt(page + offset)))
            {
                found = pointer;
            }
        }
        assertTrue(found >= 0, "fixture: page 0 holds a " + aSignature + " subheader");
        return found;
    }


    private static void shortenPointer(byte[] aBytes, int aPointer, int aBy)
    {
        ByteBuffer buf = ByteBuffer.wrap(aBytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(aPointer + 4, buf.getInt(aPointer + 4) - aBy);
    }


    private static byte[] fixtureBytes() throws IOException
    {
        try (InputStream in = BdatColumnCountCheckTest.class.getResourceAsStream(FIXTURE))
        {
            assertNotNull(in, "fixture missing: " + FIXTURE);
            return in.readAllBytes();
        }
    }


    private File write(byte[] aBytes) throws IOException
    {
        Path file = Files.createTempFile(tempDir, "edited", ".sas7bdat");
        Files.write(file, aBytes);
        return file.toFile();
    }
}

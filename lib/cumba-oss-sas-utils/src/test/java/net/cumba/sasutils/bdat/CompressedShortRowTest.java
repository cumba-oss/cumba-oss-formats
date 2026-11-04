package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.cumba.sasutils.Observation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A compressed row shorter than a subheader signature at the end of a page (finding CMP-F3,
 * PLAN-feature-bdat-compression): SAS packs a later page's rows from the page end, and a blank
 * 25-byte row encodes to 2 bytes, so a reader probing every pointer for an 8-byte signature reads
 * past the page. The fixture is written in SAS's compressed layout (see its README).
 */
class CompressedShortRowTest
{

    @Test
    void shortCompressedRowAtAPageEnd_reads(@TempDir Path aDir) throws IOException
    {
        Path file = aDir.resolve("blank25_c.sas7bdat");
        try (InputStream in = CompressedShortRowTest.class
                .getResourceAsStream("sas-short-row/blank25_c.sas7bdat.gz"))
        {
            assertNotNull(in, "fixture missing: sas-short-row/blank25_c.sas7bdat.gz");
            try (GZIPInputStream gz = new GZIPInputStream(in))
            {
                Files.write(file, gz.readAllBytes());
            }
        }
        assertTrue(hasShortRowAtAPageEnd(Files.readAllBytes(file)),
                "the fixture must hold a compressed row of < 8 bytes ending at a page end");
        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        assertEquals(CompressionAlgorithm.SASYZCRL, dataset.getCompressionAlgorithm());
        VariableBdat c = dataset.getVariables().get(0);
        List<String> rows = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(o -> rows.add(text(o.getValue(c)).strip()));
        }
        assertEquals(400, rows.size(), "rows");
        for (int i = 0; i < rows.size(); i++)
        {
            assertEquals(i % 50 == 7 ? "ABCDEFGHIJKLMNOPQRSTUVWXY" : "", rows.get(i), "row " + i);
        }
    }


    private static String text(Object aValue)
    {
        if (aValue == null)
        {
            return "";
        }
        return aValue instanceof byte[] b ? new String(b, StandardCharsets.UTF_8)
                : aValue.toString();
    }


    /** Whether a row page (after page 1) holds a compressed pointer of < 8 bytes at its end. */
    private static boolean hasShortRowAtAPageEnd(byte[] aFile)
    {
        ByteBuffer b = ByteBuffer.wrap(aFile).order(ByteOrder.LITTLE_ENDIAN);
        int headerLength = b.getInt(200);
        int pageSize = b.getInt(204);
        for (int base = headerLength + pageSize; base < aFile.length; base += pageSize)
        {
            if ((b.getShort(base + 32) & 0xFFFF) != 0)
            {
                continue;
            }
            int count = b.getShort(base + 36) & 0xFFFF;
            for (int i = 0; i < count; i++)
            {
                int at = base + 40 + 24 * i;
                long offset = b.getLong(at);
                long length = b.getLong(at + 8);
                if (aFile[at + 16] == 4 && length < 8 && offset + length == pageSize)
                {
                    return true;
                }
            }
        }
        return false;
    }
}

package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.cumba.sasutils.Observation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * SAS 9.4 writes the RLE command {@code 0x2n} - a literal longer than 8 255 bytes - and this reader
 * decodes it (PLAN-feature-bdat-compression CMP-16, finding CMP-F2). The oracle is SAS's own
 * {@code long2_c} (owner SAS step 3; the DATA step is in {@code sas-oracle-long/README.md}): its
 * first row holds {@code 0x22 0xE9}, a 9 001-byte literal, and the others run remainders just above
 * the run caps. Until the fix this reader threw {@code Unsupported RLE control byte 0x22}.
 */
class RealSasLongLiteralTest
{

    private static final String SAS_DIGEST = "02CED79073D83F639502C700DCE2381E";

    private static final int WIDTH = 12000;

    @Test
    void sasLongLiteralFile_decodesToSasDigestAndTheDataStepValues(@TempDir Path aDir)
        throws IOException
    {
        Path file = aDir.resolve("long2_c.sas7bdat");
        try (InputStream in = RealSasLongLiteralTest.class
                .getResourceAsStream("sas-oracle-long/long2_c.sas7bdat.gz"))
        {
            assertNotNull(in, "fixture missing: sas-oracle-long/long2_c.sas7bdat.gz");
            try (GZIPInputStream gz = new GZIPInputStream(in))
            {
                Files.write(file, gz.readAllBytes());
            }
        }
        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        assertEquals(CompressionAlgorithm.SASYZCRL, dataset.getCompressionAlgorithm(),
                "long2_c is COMPRESS=CHAR");
        List<VariableBdat> vars = dataset.getVariables();
        List<String[]> rows = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(o -> rows.add(new String[]
            {
                    text(o.getValue(vars.get(0))), text(o.getValue(vars.get(1)))
            }));
        }
        List<String[]> expected = expectedRows();
        assertEquals(expected.size(), rows.size(), "rows");
        MessageDigest md = md5();
        for (int i = 0; i < rows.size(); i++)
        {
            assertEquals(expected.get(i)[0], rows.get(i)[0].strip(), "row " + i + " t");
            assertEquals(expected.get(i)[1].strip(), rows.get(i)[1].strip(), "row " + i + " c");
            md.update((rows.get(i)[0].strip() + "|" + rows.get(i)[1].strip() + "|")
                    .getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(SAS_DIGEST, HexFormat.of().withUpperCase().formatHex(md.digest()),
                "SAS's value digest of long2_c");
    }


    /** The eight rows the step-3 DATA step writes. */
    static List<String[]> expectedRows()
    {
        List<String[]> rows = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        for (int k = 1; k <= 9000; k++)
        {
            lit.append((char) (65 + (7 * k) % 26));
        }
        rows.add(new String[]
        {
                "lit9000", lit.toString()
        });
        for (int n : new int[]
        {
                1041, 1042, 1057, 1058
        })
        {
            rows.add(new String[]
            {
                    "sp" + n, fill(' ', n)
            });
        }
        for (int n : new int[]
        {
                1042, 1043, 1044
        })
        {
            rows.add(new String[]
            {
                    "by" + n, fill('A', n)
            });
        }
        return rows;
    }


    /** {@code XY}, n fill characters, {@code YX}, then dashes to the 12 000-byte width. */
    private static String fill(char aFill, int aCount)
    {
        StringBuilder sb = new StringBuilder("XY");
        sb.append(String.valueOf(aFill).repeat(aCount)).append("YX");
        sb.append("-".repeat(WIDTH - sb.length()));
        return sb.toString();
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


    private static MessageDigest md5()
    {
        try
        {
            return MessageDigest.getInstance("MD5");
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }
}

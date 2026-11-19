package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.PositionAwareInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * SAS-written files whose metadata {@code PROC DATASETS MODIFY} moved to an AMD page after the data
 * pages (FR-D14, PLAN-bdat-amd-page-labels): the names, formats, labels and the data set label SAS
 * reports ({@code sas-oracle-amd/*.csv}, SAS's own output of the run that wrote the files) must be
 * what the parser reads. See {@code sas-oracle-amd/README.md}.
 */
class TrailingAmdPageTest
{

    private static final String DIR = "sas-oracle-amd/";

    private static final char BYTE_ORDER_MARK = (char) 0xFEFF;

    /** SAS's format text, e.g. {@code E8601DT26.6}, {@code $CHAR20.} or {@code BEST32.}. */
    private static final Pattern SAS_FORMAT = Pattern.compile("^(.*?[A-Za-z_])(\\d*)\\.(\\d*)$");

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(strings =
    {
            "amd_formats_p8k", "amd_formats_pdef", "amd_labels_p8k", "amd_labels_pdef",
            "amd_all_p8k", "amd_all_pdef", "amd_zero_p8k", "amd_zero_pdef"
    })
    void modifiedFile_readsWhatSasReports(String aMember) throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(materialise(aMember).toFile());
        assertColumnsAsSas(aMember, dataset);
        assertEquals(oracleTables().get(aMember), dataset.getDataSetLabel().orElse(""),
                aMember + ": data set label");
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "amd_base_p8k", "amd_base_pdef"
    })
    void unmodifiedControl_readsPlainNamesAndNoFormatsOrLabels(String aMember) throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(materialise(aMember).toFile());
        assertColumnsAsSas(aMember, dataset);
        List<String> names = new ArrayList<>();
        for (VariableBdat v : dataset.getVariables())
        {
            names.add(v.getName());
            assertNull(v.getLabel(), aMember + " " + v.getName() + ": label");
            assertNull(v.getFormatAndLabelSubHeader().getFormat(),
                    aMember + " " + v.getName() + ": format");
        }
        assertEquals(
                List.of("n1", "n2", "n3", "n4", "n5", "n6", "c1", "c2", "c3", "c4", "c5", "c6"),
                names);
        assertFalse(dataset.getDataSetLabel().isPresent(), aMember + ": data set label");
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "amd_base_p8k", "amd_base_pdef", "amd_formats_p8k", "amd_formats_pdef",
            "amd_labels_p8k", "amd_labels_pdef", "amd_all_p8k", "amd_all_pdef", "amd_zero_p8k",
            "amd_zero_pdef"
    })
    void rows_areSasRows_andTheTrailingPageYieldsNone(String aMember) throws IOException
    {
        Path file = materialise(aMember);
        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        int expected = aMember.startsWith("amd_zero") ? 0 : 5000;
        assertEquals(dataset.getMetadataPageCount(), dataset.getPages().size(),
                aMember + ": the pages the dataset holds are the metadata pass's");

        List<Observation> rows = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(rows::add);
        }
        assertEquals(expected, rows.size(), aMember + ": rows (observation iterator)");

        int producerRows = 0;
        BdatPageProducer producer = new BdatPageProducer(dataset,
                new PositionAwareInputStream(new ByteArrayInputStream(Files.readAllBytes(file))));
        while (producer.hasNext())
        {
            producerRows += PageDataExtractor.extractRows(dataset, producer.next()).rows().size();
        }
        assertEquals(expected, producerRows, aMember + ": rows (page producer)");

        if (expected > 0)
        {
            List<VariableBdat> variables = dataset.getVariables();
            for (Map.Entry<Integer, List<String>> sample : oracleRowSample().entrySet())
            {
                Observation o = rows.get(sample.getKey() - 1);
                List<String> got = new ArrayList<>();
                for (VariableBdat v : variables)
                {
                    got.add(cell(o.getValue(v)));
                }
                assertEquals(sample.getValue(), got, aMember + ": row " + sample.getKey());
            }
        }
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "amd_base_p8k", "amd_base_pdef", "amd_zero_p8k", "amd_zero_pdef", "amd_formats_p8k",
            "amd_formats_pdef", "amd_labels_p8k", "amd_labels_pdef", "amd_all_p8k", "amd_all_pdef"
    })
    void theSourceIsReadAgain_onlyForAFileWhoseTextIsBehindTheRows(String aMember)
        throws IOException
    {
        Path file = materialise(aMember);
        int[] opened = new int[1];
        BdatSourceReopener counting = () ->
        {
            opened[0]++;
            return Files.newInputStream(file);
        };
        DatasetBdat dataset;
        try (InputStream in = Files.newInputStream(file))
        {
            dataset = new ParserBdat().parseDataset(null, file.toFile(), in, counting);
        }
        boolean needsIt = !aMember.startsWith("amd_base") && !aMember.startsWith("amd_zero");
        assertEquals(needsIt ? 1 : 0, opened[0], aMember + ": reopened");
        assertColumnsAsSas(aMember, dataset);
        assertEquals(oracleTables().get(aMember), dataset.getDataSetLabel().orElse(""),
                aMember + ": data set label");
    }


    @Test
    void aReopenedSourceWithAnotherHeader_isRefused() throws IOException
    {
        Path file = materialise("amd_labels_p8k");
        byte[] other = gunzip("amd_labels_pdef");
        try (InputStream in = Files.newInputStream(file))
        {
            IOException e = assertThrows(IOException.class, () -> new ParserBdat()
                    .parseDataset(null, null, in, () -> new ByteArrayInputStream(other)));
            assertTrue(e.getMessage().contains("changed between the two reads"), e.getMessage());
        }
    }


    @Test
    void aCompressedFileWithNothingBehindItsRows_isNotReadAgain() throws IOException
    {
        // a SAS-written COMPRESS=CHAR file of RealSasCompressionTest's population
        byte[] bytes;
        try (InputStream in = TrailingAmdPageTest.class
                .getResourceAsStream("sas-oracle/run_char.sas7bdat"))
        {
            assertNotNull(in, "fixture missing: sas-oracle/run_char.sas7bdat");
            bytes = in.readAllBytes();
        }
        int[] opened = new int[1];
        DatasetBdat dataset = new ParserBdat().parseDataset(null, null,
                new ByteArrayInputStream(bytes), () ->
                {
                    opened[0]++;
                    return new ByteArrayInputStream(bytes);
                });
        assertTrue(dataset.getCompressed());
        assertEquals(0, opened[0]);
    }


    @Test
    void theSecondRead_stopsAtThePageHoldingTheTextItNeeds() throws IOException
    {
        // amd_labels_p8k with its last two pages swapped: the AMD page that holds the labels'
        // text (page 105) is now page 104, and a data page follows it. The second read stops once
        // that text is held: the page behind it is never taken from the reopened source.
        byte[] bytes = gunzip("amd_labels_p8k");
        int pageSize = 8192;
        int amd = bytes.length - pageSize;
        int before = amd - pageSize;
        ByteBuffer le = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x400, le.getShort(amd + 32), "the last page is the AMD page");
        assertEquals(0x100, le.getShort(before + 32), "a data page before it");
        byte[] swap = new byte[pageSize];
        System.arraycopy(bytes, amd, swap, 0, pageSize);
        System.arraycopy(bytes, before, bytes, amd, pageSize);
        System.arraycopy(swap, 0, bytes, before, pageSize);
        long[] taken = new long[1];
        BdatSourceReopener counting = () -> new FilterInputStream(new ByteArrayInputStream(bytes))
        {

            @Override
            public int read() throws IOException
            {
                int b = super.read();
                taken[0] += b < 0 ? 0 : 1;
                return b;
            }


            @Override
            public int read(byte[] aBuffer, int aOffset, int aLength) throws IOException
            {
                int n = super.read(aBuffer, aOffset, aLength);
                taken[0] += Math.max(n, 0);
                return n;
            }


            @Override
            public long skip(long aCount) throws IOException
            {
                long n = super.skip(aCount);
                taken[0] += n;
                return n;
            }
        };

        DatasetBdat dataset = new ParserBdat().parseDataset(null, null,
                new ByteArrayInputStream(bytes), counting);

        assertColumnsAsSas("amd_labels_p8k", dataset);
        assertEquals(bytes.length - pageSize, taken[0],
                "the reopened source is read up to the end of the page holding the text");
    }


    @Test
    void aCompressedRowThatBeginsLikeText_isNeverTakenForAText() throws IOException
    {
        byte[] bytes;
        try (InputStream in = TrailingAmdPageTest.class
                .getResourceAsStream("sas-oracle/run_char.sas7bdat"))
        {
            assertNotNull(in, "fixture missing: sas-oracle/run_char.sas7bdat");
            bytes = in.readAllBytes();
        }
        DatasetBdat dataset = new ParserBdat().parseDataset(new ByteArrayInputStream(bytes));
        assertTrue(dataset.getCompressed());
        assertEquals(8, dataset.header1.getIntegerLength(), "a 64-bit fixture");
        assertEquals(1, bytes[37], "a little-endian fixture (header byte 37)");
        int before = dataset.trailingTextSubHeaders.size();

        // a synthetic META page: one category-B pointer whose bytes begin with the text signature
        byte[] compressed = metaPageWithOnePointer(dataset.header3.getPageSize(), (byte) 4);
        assertEquals(0, ParserBdat.collectTrailingText(dataset, compressed, 0L),
                "a compressed row (compression 4) is skipped before any signature match");
        assertEquals(before, dataset.trailingTextSubHeaders.size());

        // the sensitivity arm: the same pointer uncompressed is a text subheader
        byte[] plain = metaPageWithOnePointer(dataset.header3.getPageSize(), (byte) 0);
        assertEquals(1, ParserBdat.collectTrailingText(dataset, plain, 0L));
        assertEquals(before + 1, dataset.trailingTextSubHeaders.size());
    }


    @Test
    void bareStream_ofAFileWhoseTextIsBehindTheRows_isRefused() throws IOException
    {
        IOException e = assertThrows(IOException.class,
                () -> new ParserBdat().parseDataset(gunzipStream("amd_labels_p8k")));
        String m = e.getMessage();
        assertTrue(m.contains("Column 1") && m.contains("label") && m.contains("text subheader 1")
                && m.contains("cannot be read again"), m);
        // a bare stream cannot tell trailing text from a corrupt index: the cause is a "may"
        assertTrue(m.contains("the text may lie after the data pages"), m);
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "amd_base_p8k", "amd_zero_pdef"
    })
    void bareStream_ofAFileWithNothingUnresolved_reads(String aMember) throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(gunzipStream(aMember));
        assertEquals(12, dataset.getVariables().size());
    }


    @Test
    void labelIndexNoTextSubheaderHolds_isRefusedAfterTheLastPage() throws IOException
    {
        byte[] bytes = gunzip("amd_labels_pdef");
        int fal = firstFormatAndLabelSubHeader(bytes);
        putShort(bytes, fal + 52, (short) 5);
        Path file = dir.resolve("label_index_5.sas7bdat");
        Files.write(file, bytes);
        IOException e = assertThrows(IOException.class,
                () -> new ParserBdat().parseDataset(file.toFile()));
        String m = e.getMessage();
        assertTrue(m.contains("Column 1") && m.contains("label") && m.contains("text subheader 5")
                && !m.contains("cannot be read again"), m);
    }


    @Test
    void labelSliceOverrunningItsTextSubheaderByOneByte_isRefused() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        int fal = firstFormatAndLabelSubHeader(bytes);
        DatasetBdat unpatched = new ParserBdat().parseDataset(new ByteArrayInputStream(bytes));
        FormatAndLabelSubHeader first = unpatched.getVariables().get(0)
                .getFormatAndLabelSubHeader();
        int textLength = unpatched.getStringSubHeaders().skip(first.getLabelIndex()).findFirst()
                .orElseThrow().getString().length();
        // offsets count the 2-byte length field: the slice [offset - 2, offset - 2 + length)
        int overrun = textLength + 2 - first.getLabelLength() + 1;
        putShort(bytes, fal + 54, (short) overrun);
        assertRefusedSlice(bytes, first.getLabelIndex(), overrun, first.getLabelLength());
    }


    @Test
    void labelSliceStartingInsideTheLengthField_isRefused() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        int fal = firstFormatAndLabelSubHeader(bytes);
        short index = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(fal + 52);
        short length = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(fal + 56);
        putShort(bytes, fal + 54, (short) 1);
        assertRefusedSlice(bytes, index, 1, length);
    }


    @Test
    void dataSetLabel_usesItsTextIndex_withoutThePass() throws IOException
    {
        // amd_zero_pdef's AMD page is read by the metadata loop itself (no rows stop it)
        DatasetBdat dataset = new ParserBdat().parseDataset(materialise("amd_zero_pdef").toFile());
        assertEquals((short) 1, dataset.rowSizeSubHeader.getLabelIndex());
        assertEquals(oracleTables().get("amd_zero_pdef"), dataset.getDataSetLabel().orElse(""));
    }


    @Test
    void compressedFileWithItsFormatsOnATrailingAmdPage_readsThem() throws IOException
    {
        Path file = dir.resolve("54-class.sas7bdat");
        try (InputStream in = TrailingAmdPageTest.class.getResourceAsStream("54-class.sas7bdat"))
        {
            assertNotNull(in, "fixture missing: 54-class.sas7bdat");
            Files.write(file, in.readAllBytes());
        }
        int[] opened = new int[1];
        DatasetBdat dataset;
        try (InputStream in = Files.newInputStream(file))
        {
            dataset = new ParserBdat().parseDataset(null, file.toFile(), in, () ->
            {
                opened[0]++;
                return Files.newInputStream(file);
            });
        }
        assertEquals(1, opened[0], "reopened");
        assertTrue(dataset.getCompressed());
        Map<String, String> formats = new HashMap<>();
        for (VariableBdat v : dataset.getVariables())
        {
            FormatAndLabelSubHeader f = v.getFormatAndLabelSubHeader();
            formats.put(v.getName(), f.getFormat() + " " + f.formatDigits + "." + f.formatDecimals);
        }
        assertEquals("F 4.0", formats.get("Age"));
        assertEquals("F 8.2", formats.get("Height"));
        List<String> rows = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(o ->
            {
                List<String> row = new ArrayList<>();
                for (VariableBdat v : dataset.getVariables())
                {
                    row.add(display(o.getValue(v)));
                }
                rows.add(String.join("|", row));
            });
        }
        assertEquals(19, rows.size());
        assertEquals("Alfred|M|14|69|112.5", rows.get(0));
        assertEquals("William|M|15|66.5|112", rows.get(18));

        try (InputStream in = Files.newInputStream(file))
        {
            IOException e = assertThrows(IOException.class,
                    () -> new ParserBdat().parseDataset(in));
            assertTrue(e.getMessage().contains("cannot be read again"), e.getMessage());
        }
    }


    /**
     * The row size subheader's references into text subheader 0 (compression method, creator
     * process, creator software) are checked at load like the column text: a slice past the text or
     * with a negative length is an IOException naming the item, never a raw
     * StringIndexOutOfBoundsException. The compression method also pins the end-of-meta-page path,
     * which evaluated it at the default log level before the check ran.
     */
    @ParameterizedTest
    @ValueSource(strings =
    {
            "compression method", "creator process", "creator software"
    })
    void rowSizeTextSlicePastTextSubheaderZero_isRefused(String aItem) throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        int at = rowSizeFieldOffset(bytes, aItem);
        int textLength = textSubheaderZeroLength(bytes);
        short offset = (short) 12;
        short length = (short) (textLength + 1);
        putShort(bytes, at, offset);
        putShort(bytes, at + 2, length);
        assertRefusedRowSizeSlice(bytes, aItem, offset, length);
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "compression method", "creator process", "creator software"
    })
    void rowSizeTextSliceWithANegativeLength_isRefused(String aItem) throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        int at = rowSizeFieldOffset(bytes, aItem);
        short offset = (short) 12;
        short length = (short) -1;
        putShort(bytes, at, offset);
        putShort(bytes, at + 2, length);
        assertRefusedRowSizeSlice(bytes, aItem, offset, length);
    }


    /** A META page before the row size subheader is read must not dereference the missing one. */
    @Test
    void aFileWithoutARowSizeSubheader_isRefusedAsAnIOException() throws IOException
    {
        byte[] bytes = gunzip("amd_zero_pdef");
        int rowSize = rowSizeSubHeader(bytes);
        // an unknown signature: the pointer is skipped, so no row size subheader is ever read
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(rowSize, 0x0123456789ABCDEFL);
        IOException e = assertThrows(IOException.class,
                () -> new ParserBdat().parseDataset(new ByteArrayInputStream(bytes)));
        assertTrue(e.getMessage().contains("row size subheader"), e.getMessage());
    }


    @Test
    void aNegativeTextSubheaderIndex_isRefusedNamingIt() throws IOException
    {
        DatasetBdat dataset = new ParserBdat().parseDataset(gunzipStream("amd_zero_pdef"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> dataset.getSubHeaderString(-1, 12, 4));
        assertTrue(e.getMessage().contains("text subheader index -1"), e.getMessage());
    }

    // ---------------------------------------------------------------------------------------------


    private static void assertRefusedRowSizeSlice(byte[] aBytes, String aItem, int aOffset,
            int aLength)
    {
        IOException e = assertThrows(IOException.class,
                () -> new ParserBdat().parseDataset(new ByteArrayInputStream(aBytes)));
        String m = e.getMessage();
        assertTrue(m.contains("The " + aItem) && m.contains("text subheader 0")
                && m.contains("offset " + aOffset) && m.contains("length " + aLength), m);
    }


    /**
     * The offset of an item's offset field in page 1's row size subheader (64-bit LE; its length
     * field follows), checked against what the unpatched file parses to.
     */
    private static int rowSizeFieldOffset(byte[] aFile, String aItem) throws IOException
    {
        RowSizeSubHeader parsed = new ParserBdat()
                .parseDataset(new ByteArrayInputStream(aFile)).rowSizeSubHeader;
        int field;
        short offset;
        short length;
        switch (aItem)
        {
        case "creator software" ->
        {
            field = 686;
            offset = parsed.creatorSoftwareOffset;
            length = parsed.creatorSoftwareLength;
        }
        case "compression method" ->
        {
            field = 692;
            offset = parsed.compressionMethodOffset;
            length = parsed.compressionMethodLength;
        }
        case "creator process" ->
        {
            field = 704;
            offset = parsed.creatorProcOffset;
            length = parsed.creatorProcLength;
        }
        default -> throw new AssertionError(aItem);
        }
        int at = rowSizeSubHeader(aFile) + field;
        ByteBuffer b = ByteBuffer.wrap(aFile).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(offset, b.getShort(at), aItem + " offset field");
        assertEquals(length, b.getShort(at + 2), aItem + " length field");
        return at;
    }


    private static int textSubheaderZeroLength(byte[] aFile) throws IOException
    {
        return new ParserBdat().parseDataset(new ByteArrayInputStream(aFile)).getStringSubHeaders()
                .findFirst().orElseThrow().getString().length();
    }


    /** The offset of the row size subheader on page 1 (64-bit LE). */
    private static int rowSizeSubHeader(byte[] aFile)
    {
        ByteBuffer b = ByteBuffer.wrap(aFile).order(ByteOrder.LITTLE_ENDIAN);
        int headerLength = b.getInt(200);
        int count = b.getShort(headerLength + 36) & 0xFFFF;
        for (int i = 0; i < count; i++)
        {
            int at = headerLength + 40 + 24 * i;
            int offset = (int) b.getLong(at);
            if (aFile[at + 16] != 1 && b.getLong(headerLength + offset) == 0x00000000F7F7F7F7L)
            {
                return headerLength + offset;
            }
        }
        throw new AssertionError("no row size subheader on page 1");
    }


    private static void assertRefusedSlice(byte[] aBytes, int aIndex, int aOffset, int aLength)
    {
        IOException e = assertThrows(IOException.class,
                () -> new ParserBdat().parseDataset(new ByteArrayInputStream(aBytes)));
        String m = e.getMessage();
        assertTrue(m.contains("Column 1") && m.contains("label")
                && m.contains("text subheader " + aIndex) && m.contains("offset " + aOffset)
                && m.contains("length " + aLength), m);
    }


    private void assertColumnsAsSas(String aMember, DatasetBdat aDataset)
    {
        List<String[]> expected = oracleColumns(aMember);
        List<VariableBdat> variables = aDataset.getVariables();
        assertEquals(expected.size(), variables.size(), aMember + ": columns");
        for (int i = 0; i < variables.size(); i++)
        {
            VariableBdat v = variables.get(i);
            String[] sas = expected.get(i);
            String where = aMember + " column " + (i + 1);
            assertEquals(sas[2], v.getName(), where + ": name");
            FormatAndLabelSubHeader f = v.getFormatAndLabelSubHeader();
            if (sas[6].isEmpty())
            {
                assertNull(f.getFormat(), where + ": format");
            }
            else
            {
                Matcher m = SAS_FORMAT.matcher(sas[6]);
                assertTrue(m.matches(), sas[6]);
                assertEquals(m.group(1), f.getFormat(), where + ": format name");
                assertEquals(m.group(2).isEmpty() ? 0 : Integer.parseInt(m.group(2)),
                        f.formatDigits.intValue(), where + ": format width");
                assertEquals(m.group(3).isEmpty() ? 0 : Integer.parseInt(m.group(3)),
                        f.formatDecimals.intValue(), where + ": format decimals");
            }
            assertEquals(sas[8].isEmpty() ? null : sas[8], v.getLabel(), where + ": label");
        }
    }


    /** SAS's {@code PROC CONTENTS} rows of one member, in column order. */
    private static List<String[]> oracleColumns(String aMember)
    {
        List<String[]> rows = new ArrayList<>();
        for (String[] r : csv("fr-d14-amd-columns.csv"))
        {
            if (r[0].equalsIgnoreCase(aMember))
            {
                rows.add(r);
            }
        }
        return rows;
    }


    /** The data set label per member, lower-case member names. */
    private static Map<String, String> oracleTables()
    {
        Map<String, String> labels = new HashMap<>();
        for (String[] r : csv("fr-d14-amd-tables.csv"))
        {
            labels.put(r[0].toLowerCase(Locale.ROOT), r[14]);
        }
        return labels;
    }


    /** Row number to its cells: numerics as SAS's {@code HEX16.}, character values trimmed. */
    private static Map<Integer, List<String>> oracleRowSample()
    {
        Map<Integer, List<String>> rows = new HashMap<>();
        for (String[] r : csv("fr-d14-amd-rows-sample.csv"))
        {
            rows.put(Integer.parseInt(r[0]), List.of(r).subList(1, r.length));
        }
        return rows;
    }


    private static String cell(Object aValue)
    {
        if (aValue instanceof Number n)
        {
            return String.format(Locale.ROOT, "%016X", Double.doubleToRawLongBits(n.doubleValue()));
        }
        return display(aValue);
    }


    private static String display(Object aValue)
    {
        if (aValue == null)
        {
            return "";
        }
        if (aValue instanceof byte[] b)
        {
            return new String(b, StandardCharsets.UTF_8).strip();
        }
        if (aValue instanceof Double d && d == Math.rint(d))
        {
            return Long.toString(d.longValue());
        }
        return aValue.toString().strip();
    }


    /** A CSV of SAS's output (UTF-8 with a byte order mark), header row dropped. */
    private static List<String[]> csv(String aName)
    {
        List<String[]> rows = new ArrayList<>();
        try (InputStream in = TrailingAmdPageTest.class.getResourceAsStream(DIR + aName))
        {
            assertNotNull(in, "fixture missing: " + DIR + aName);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK)
            {
                text = text.substring(1);
            }
            List<String> lines = text.lines().toList();
            for (int i = 1; i < lines.size(); i++)
            {
                if (!lines.get(i).isEmpty())
                {
                    rows.add(splitCsv(lines.get(i)));
                }
            }
        }
        catch (IOException e)
        {
            throw new AssertionError(e);
        }
        return rows;
    }


    private static String[] splitCsv(String aLine)
    {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < aLine.length(); i++)
        {
            char c = aLine.charAt(i);
            if (quoted && c == '"' && i + 1 < aLine.length() && aLine.charAt(i + 1) == '"')
            {
                cell.append('"');
                i++;
            }
            else if (c == '"')
            {
                quoted = !quoted;
            }
            else if (c == ',' && !quoted)
            {
                cells.add(cell.toString());
                cell.setLength(0);
            }
            else
            {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells.toArray(new String[0]);
    }


    /** The offset of the first format and label subheader (column 1's) on page 1 (64-bit LE). */
    private static int firstFormatAndLabelSubHeader(byte[] aFile)
    {
        ByteBuffer b = ByteBuffer.wrap(aFile).order(ByteOrder.LITTLE_ENDIAN);
        int headerLength = b.getInt(200);
        int count = b.getShort(headerLength + 36) & 0xFFFF;
        for (int i = 0; i < count; i++)
        {
            int at = headerLength + 40 + 24 * i;
            int offset = (int) b.getLong(at);
            if (aFile[at + 16] != 1 && b.getLong(headerLength + offset) == 0xFFFFFFFFFFFFFBFEL)
            {
                return headerLength + offset;
            }
        }
        throw new AssertionError("no format and label subheader on page 1");
    }


    /** A 64-bit little-endian META page with one category-B pointer at 1000, 100 bytes. */
    private static byte[] metaPageWithOnePointer(int aPageSize, byte aCompression)
    {
        byte[] page = new byte[aPageSize];
        ByteBuffer b = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(32, (short) 0); // META
        b.putShort(34, (short) 1); // blocks
        b.putShort(36, (short) 1); // subheaders
        b.putLong(40, 1000L);
        b.putLong(48, 100L);
        page[56] = aCompression;
        page[57] = 1; // category B
        b.putLong(1000, -3L); // the column text signature 0xFFFFFFFFFFFFFFFD
        b.putShort(1008, (short) 80);
        return page;
    }


    private static void putShort(byte[] aBytes, int aAt, short aValue)
    {
        ByteBuffer.wrap(aBytes).order(ByteOrder.LITTLE_ENDIAN).putShort(aAt, aValue);
    }


    private Path materialise(String aMember) throws IOException
    {
        Path file = dir.resolve(aMember + ".sas7bdat");
        if (!Files.exists(file))
        {
            Files.write(file, gunzip(aMember));
        }
        return file;
    }


    private static byte[] gunzip(String aMember) throws IOException
    {
        try (InputStream in = gunzipStream(aMember))
        {
            return in.readAllBytes();
        }
    }


    private static InputStream gunzipStream(String aMember) throws IOException
    {
        InputStream in = TrailingAmdPageTest.class
                .getResourceAsStream(DIR + aMember + ".sas7bdat.gz");
        assertNotNull(in, "fixture missing: " + DIR + aMember + ".sas7bdat.gz");
        return new GZIPInputStream(in);
    }
}

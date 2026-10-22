package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.VariableType;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Reads 4500-column datasets SAS 9.4 wrote ({@code sas-oracle-wide/}, see the README there) and
 * checks them against what the generating program {@code wide_columns.sas} defines and what SAS's
 * own {@code PROC CONTENTS} reported for them.
 *
 * <p>
 * Their column names and attributes do not fit one subheader each, so SAS splits them over several
 * subheaders. The load-bearing fact is the row size subheader's pair of "column count" fields: in
 * these files they do not add up to the column count. SAS stores there how many column format and
 * label subheaders sit on the first and on the second page that carries any (1185 + 1488 in
 * {@code wide_4500}, with 4500 columns); only the column size subheader holds the column count. A
 * reader that takes the sum of the two fields for the column count refuses every such file.
 *
 * <p>
 * {@code wide_4500_p4k} is the same data written with {@code bufsize=4096} (28 KiB pages), so the
 * metadata spans 20 pages (156 + 325 in the two fields). Each metadata page ends with a subheader
 * pointer SAS marks truncated; on the first page that pointer's offset lands on bytes that read as
 * the column text signature. A reader that gives a truncated pointer a signature lists a column
 * text subheader it never read, and every later text index is off by one.
 */
class RealSasWideColumnsTest
{

    private static final String ORACLE = "sas-oracle-wide/";

    private static final int NUMERIC = 3000;

    private static final int CHARACTER = 1500;

    private static final int ROWS = 3;

    @ParameterizedTest
    @CsvSource(
    {
            "wide_4500, 1185, 1488, 2", "wide_4500_p4k, 156, 325, 2"
    })
    void sasWrittenWideDatasetReadsAsSasDefinedIt(String aName, long aFieldOne, long aFieldTwo,
            int aTextSubHeaders, @TempDir Path aDir)
        throws IOException
    {
        File file = materialise(aDir, aName);
        DatasetBdat dataset = new ParserBdat().parseDataset(file);

        // The precondition that makes this file a test of the column count at all: the two
        // row-size fields are what SAS wrote and their sum is not the column count.
        RowSizeSubHeader rowSize = dataset.rowSizeSubHeader;
        assertEquals(aFieldOne, rowSize.getColumnCountP1(), aName + ": first row-size field");
        assertEquals(aFieldTwo, rowSize.getColumnCountP2(), aName + ": second row-size field");
        assertNotEquals(NUMERIC + CHARACTER, aFieldOne + aFieldTwo,
                aName + ": the fields must not add up to the column count");

        // Every column text subheader the dataset lists is one the parser read; the names,
        // labels and formats index into this list.
        List<TextSubHeader> texts = dataset.getStringSubHeaders().toList();
        assertEquals(aTextSubHeaders, texts.size(), aName + ": column text subheaders");
        assertTrue(texts.stream().allMatch(Objects::nonNull),
                aName + ": every column text subheader was read");

        assertEquals(NUMERIC + CHARACTER, dataset.getColumnCount(), aName + ": column count");
        assertEquals(NUMERIC + CHARACTER, dataset.getVariableCount(), aName + ": variable count");
        assertEquals(ROWS, dataset.getRowCount(), aName + ": row count");
        // PROC CONTENTS: the last column c1500 starts at 28497 and is 3 bytes long; SAS pads the
        // row to a multiple of 8.
        assertEquals(28_504L, dataset.getRowLength(), aName + ": row length");

        List<VariableBdat> variables = dataset.getVariables();
        assertEquals(NUMERIC + CHARACTER, variables.size(), aName + ": variables");
        for (int i = 0; i < NUMERIC; i++)
        {
            VariableBdat v = variables.get(i);
            String where = aName + " column " + (i + 1);
            assertEquals(numericName(i + 1), v.getName(), where);
            assertEquals(VariableType.NUMERIC, v.getType(), where);
            assertEquals(8, v.getLength(), where);
            assertEquals(8L * i, v.getOffset(), where);
        }
        for (int j = 0; j < CHARACTER; j++)
        {
            VariableBdat v = variables.get(NUMERIC + j);
            String where = aName + " column " + (NUMERIC + j + 1);
            assertEquals(characterName(j + 1), v.getName(), where);
            assertEquals(VariableType.CHARACTER, v.getType(), where);
            assertEquals(3, v.getLength(), where);
            assertEquals(8L * NUMERIC + 3L * j, v.getOffset(), where);
        }

        List<List<Object>> rows = readAll(dataset, file);
        assertEquals(ROWS, rows.size(), aName + ": rows read");
        for (int r = 1; r <= ROWS; r++)
        {
            assertEquals(expectedRow(r), rows.get(r - 1), aName + " row " + r);
        }
    }


    /** The values {@code wide_columns.sas} assigns to row {@code aRow} (1-based). */
    private static List<Object> expectedRow(int aRow)
    {
        List<Object> row = new ArrayList<>(NUMERIC + CHARACTER);
        for (int i = 1; i <= NUMERIC; i++)
        {
            row.add((double) (aRow * 10_000 + i));
        }
        for (int i = 1; i <= CHARACTER; i++)
        {
            row.add(String.format(Locale.ROOT, "%03d", (aRow * 7 + i) % 1000));
        }
        return row;
    }


    private static String numericName(int aIndex)
    {
        return String.format(Locale.ROOT, "n%04d", aIndex);
    }


    private static String characterName(int aIndex)
    {
        return String.format(Locale.ROOT, "c%04d", aIndex);
    }


    private static List<List<Object>> readAll(DatasetBdat aDataset, File aFile) throws IOException
    {
        List<VariableBdat> variables = aDataset.getVariables();
        List<List<Object>> rows = new ArrayList<>();
        try (Stream<Observation> observations = aDataset.streamObservations(aFile))
        {
            observations.forEach(obs ->
            {
                List<Object> row = new ArrayList<>(variables.size());
                variables.forEach(v -> row.add(obs.getValue(v)));
                rows.add(row);
            });
        }
        return rows;
    }


    /** Unpacks the gzipped fixture; the fixture is the SAS-written file, byte for byte. */
    private static File materialise(Path aDir, String aName) throws IOException
    {
        Path file = aDir.resolve(aName + ".sas7bdat");
        try (InputStream raw = RealSasWideColumnsTest.class
                .getResourceAsStream(ORACLE + aName + ".sas7bdat.gz"))
        {
            assertNotNull(raw, "fixture missing: " + ORACLE + aName + ".sas7bdat.gz");
            try (InputStream in = new GZIPInputStream(raw))
            {
                Files.copy(in, file);
            }
        }
        return file.toFile();
    }
}

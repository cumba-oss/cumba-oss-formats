package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.Variable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Deleted rows on the first page that holds rows, a MIX page with deleted rows (type 640), which
 * the parser reads while it reads the metadata - its deleted-row map is read there too, or the
 * deleted rows come back as live ones.
 *
 * <p>
 * {@code numeric3_deleted_8x37} is EPAM parso's {@code all_rand_normal_with_deleted2.sas7bdat}
 * (32-bit, one MIX page of 37 row slots, five of them deleted: 0, 9, 14, 23 and 30, one in each of
 * the map's first four bytes) and {@code numeric3_8x37} parso's {@code all_rand_normal.sas7bdat},
 * the same 37 rows with none deleted (NOTICE-test-fixtures.md). The undeleted file is the oracle:
 * the rows read are exactly its rows without those five. Its first column as ReadStat reads it
 * (pyreadstat 1.3.3): 0 to 10, then 20 to 100, 200 to 1000 and 2000 to 9000 in steps of the decade.
 * </p>
 */
class MixedPageDeletedRowsTest
{

    private static final int[] DELETED =
    {
            30, 23, 14, 9, 0
    };

    @Test
    void theDeletedRowsOfAMixPageReadWithTheMetadataAreSkipped(@TempDir Path aDir)
        throws IOException
    {
        List<List<Object>> expected = rows(aDir, "numeric3_8x37");
        assertEquals(37, expected.size());
        assertEquals(
                List.of(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 20.0, 30.0, 40.0,
                        50.0, 60.0, 70.0, 80.0, 90.0, 100.0, 200.0, 300.0, 400.0, 500.0, 600.0,
                        700.0, 800.0, 900.0, 1000.0, 2000.0, 3000.0, 4000.0, 5000.0, 6000.0, 7000.0,
                        8000.0, 9000.0),
                firstColumn(expected), "the oracle's first column, as ReadStat reads it");
        for (int index : DELETED)
        {
            expected.remove(index);
        }

        List<List<Object>> read = rows(aDir, "numeric3_deleted_8x37");

        assertEquals(32, read.size());
        assertEquals(expected, read);
    }


    private static List<List<Object>> rows(Path aDir, String aName) throws IOException
    {
        Path file = aDir.resolve(aName + ".sas7bdat");
        try (InputStream in = MixedPageDeletedRowsTest.class
                .getResourceAsStream(aName + ".sas7bdat"))
        {
            assertNotNull(in, "fixture missing: " + aName);
            Files.write(file, in.readAllBytes());
        }
        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        List<List<Object>> rows = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(o ->
            {
                List<Object> row = new ArrayList<>();
                for (Variable v : dataset.getVariables())
                {
                    row.add(o.getValue(v));
                }
                rows.add(row);
            });
        }
        return rows;
    }


    private static List<Object> firstColumn(List<List<Object>> aRows)
    {
        List<Object> column = new ArrayList<>();
        for (List<Object> row : aRows)
        {
            column.add(row.get(0));
        }
        return column;
    }
}

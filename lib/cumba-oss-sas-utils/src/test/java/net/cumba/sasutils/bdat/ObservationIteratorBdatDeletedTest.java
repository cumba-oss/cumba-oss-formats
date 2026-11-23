package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.Variable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Regression for the legacy {@link ObservationIteratorBdat} (the iterator behind the public
 * {@code Dataset.streamObservations()} API): it must skip deleted records, not surface them as live
 * observations.
 */
class ObservationIteratorBdatDeletedTest
{

    @Test
    void streamObservationsSkipsDeletedRecords(@TempDir Path aDir) throws IOException
    {
        Path file = aDir.resolve("deleted.sas7bdat");
        Files.write(file, load("data_page_with_deleted_3x997"));

        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        assertTrue(dataset.getDeletedObservationCount() > 0,
                "fixture must declare deleted records");

        long expected = dataset.getRowCount() - dataset.getDeletedObservationCount();
        long actual;
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            actual = observations.count();
        }

        assertEquals(expected, actual,
                "streamObservations() must skip the deleted records, not emit them");
    }


    /**
     * Regression for the page-advance loop ({@code advanceToNextNonEmptyPage}): when an entire
     * storage page is deleted, {@link ObservationIteratorBdat.DataBlockIterator} skips all of its
     * rows, so that page yields an <em>empty</em> chained iterator. The iterator must keep
     * advancing to subsequent pages instead of terminating early (which would silently drop the
     * live rows that follow the fully-deleted page).
     *
     * <p>
     * The fixture {@code data_pages_fully_deleted_then_live.sas7bdat} was written by SAS 9.4: 1000
     * rows of 104 bytes on 14 uncompressed 8192-byte pages (78 rows per data page), then ids
     * 201&ndash;500 deleted in place with {@code PROC SQL DELETE}. Pages 3, 4 and 5 are entirely
     * deleted and pages 6&ndash;13 still hold live rows, so the loop-back branch is taken three
     * times in a row. The oracle is SAS itself: {@code data_pages_fully_deleted_then_live-ids.csv}
     * is the id sequence SAS read back from the file (NOTICE-test-fixtures.md). The single-page
     * {@code data_page_with_deleted_3x997} does not exercise the loop-back branch.
     * </p>
     */
    @Test
    void streamObservationsSpansFullyDeletedPage(@TempDir Path aDir) throws IOException
    {
        assertStreamsTheRowsSasReads(aDir, "data_pages_fully_deleted_then_live");
    }


    /**
     * The second shape from the same SAS run: ids 1&ndash;300 deleted in place with a DATA step
     * {@code MODIFY} / {@code REMOVE}, so the first page that holds rows (the mix page 0) and the
     * data pages 1, 2 and 3 are entirely deleted, and the live rows start on page 4. The iterator
     * must cross the deleted mix page and three deleted data pages before its first observation.
     */
    @Test
    void streamObservationsSpansDeletedLeadingPages(@TempDir Path aDir) throws IOException
    {
        assertStreamsTheRowsSasReads(aDir, "data_pages_deleted_from_first_row");
    }


    /**
     * Streams the fixture and asserts it yields exactly the rows SAS read back from the same file:
     * the ids of {@code <aName>-ids.csv} in that order, each with the {@code val} and {@code txt}
     * the SAS program wrote for it ({@code val = id * 1.5}; {@code txt = cats('row ',
     * put(id, z4.), ' ', repeat('abcdefghij', 6))}, and {@code REPEAT(s, 6)} yields seven copies).
     * The physical and deleted counts are the ones SAS's {@code dictionary.tables} reported.
     */
    private static void assertStreamsTheRowsSasReads(Path aDir, String aName) throws IOException
    {
        Path file = aDir.resolve(aName + ".sas7bdat");
        Files.write(file, load(aName));
        List<Long> sasIds = sasIds(aName);
        assertEquals(700, sasIds.size(), "SAS read back 700 live rows");

        DatasetBdat dataset = new ParserBdat().parseDataset(file.toFile());
        assertEquals(1000L, dataset.getRowCount(), "SAS nobs: rows including the deleted ones");
        assertEquals(300L, dataset.getDeletedObservationCount(), "SAS delobs");
        assertEquals(14L, dataset.getPageCount(), "SAS npage");
        Map<String, Variable> byName = new HashMap<>();
        for (Variable v : dataset.getVariables())
        {
            byName.put(v.getName(), v);
        }
        Variable id = byName.get("id");
        Variable val = byName.get("val");
        Variable txt = byName.get("txt");
        assertNotNull(id, "variable id");
        assertNotNull(val, "variable val");
        assertNotNull(txt, "variable txt");

        List<Long> ids = new ArrayList<>();
        try (Stream<Observation> observations = dataset.streamObservations(file.toFile()))
        {
            observations.forEach(o ->
            {
                double idValue = ((Number) requireValue(o, id)).doubleValue();
                long rowId = (long) idValue;
                assertEquals((double) rowId, idValue, "id is integral");
                ids.add(rowId);
                assertEquals(rowId * 1.5d, ((Number) requireValue(o, val)).doubleValue(),
                        "val of id " + rowId);
                assertEquals(String.format("row%04d", rowId) + "abcdefghij".repeat(7),
                        requireValue(o, txt), "txt of id " + rowId);
            });
        }

        assertEquals(sasIds, ids, "iteration must span the fully-deleted pages and emit exactly "
                + "the live rows SAS reads, in SAS's order");
    }


    private static Object requireValue(Observation aObservation, Variable aVariable)
    {
        Object value = aObservation.getValue(aVariable);
        assertNotNull(value, "value of " + aVariable.getName());
        return value;
    }


    /** The {@code id} column of the SAS-written {@code <aName>-ids.csv} (UTF-8 with a BOM). */
    private static List<Long> sasIds(String aName) throws IOException
    {
        List<Long> ids = new ArrayList<>();
        try (InputStream in = ObservationIteratorBdatDeletedTest.class
                .getResourceAsStream(aName + "-ids.csv"))
        {
            assertNotNull(in, "SAS id list missing: " + aName);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            List<String> lines = text.replace("\uFEFF", "").lines().toList();
            assertEquals("id,row_ok", lines.get(0), "SAS id list header");
            for (String line : lines.subList(1, lines.size()))
            {
                String[] cells = line.split(",", -1);
                assertEquals("1", cells[1], "SAS's own value check for id " + cells[0]);
                ids.add(Long.parseLong(cells[0]));
            }
        }
        return ids;
    }


    private static byte[] load(String aName) throws IOException
    {
        try (InputStream in = ObservationIteratorBdatDeletedTest.class
                .getResourceAsStream(aName + ".sas7bdat"))
        {
            assertNotNull(in, "fixture missing: " + aName);
            return in.readAllBytes();
        }
    }
}

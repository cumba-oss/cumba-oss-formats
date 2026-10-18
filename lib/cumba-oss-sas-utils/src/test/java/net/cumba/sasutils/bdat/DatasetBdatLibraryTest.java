package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.cumba.sasutils.Dataset;
import net.cumba.sasutils.Observation;
import org.junit.jupiter.api.Test;

/**
 * A SAS7BDAT library is a directory of files, one dataset each. A dataset of such a library reads
 * its observations from its own file; the library's file is the directory.
 */
class DatasetBdatLibraryTest
{

    private static File resources(String aPath)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/" + aPath);
    }


    @Test
    void datasetOfADirectoryLibraryStreamsItsOwnFile() throws IOException
    {
        LibraryBdat lib = new ParserBdat().parseLibrary(resources("bdatlib"));
        Map<String, Long> rows = new TreeMap<>();
        for (Dataset ds : lib.getDatasets())
        {
            try (Stream<Observation> obs = ds.streamObservations())
            {
                rows.put(ds.getName().trim(), obs.count());
            }
        }
        // Keyed by the dataset name stored in each file; the counts are the ones the fixture file
        // names encode (lib1_15x24 holds MIXED_DATA_ONE, 24 rows, ...).
        assertEquals(
                Map.of("MIXED_DATA_ONE", 24L, "CPS", 4733L, "MIXED_DATA_TWO", 50L, "CRIME", 630L),
                uppercaseKeys(rows));
    }


    @Test
    void parsingOneFileGivesALibraryHoldingThatDataset() throws IOException
    {
        DatasetBdat ds = new ParserBdat().parseDataset(resources("bdatlib/lib1_15x24.sas7bdat"));
        LibraryBdat lib = ds.getLibrary();
        assertNotNull(lib);
        assertEquals(List.of(ds), lib.getDatasets());
        // The library's timestamps are its datasets'; with no dataset they were absent.
        assertEquals(ds.getCreated(), lib.getCreated());
    }


    @Test
    void aTimestampThatIsNoDateIsAbsent() throws IOException
    {
        DatasetBdat ds = new ParserBdat().parseDataset(resources("bdatlib/lib1_15x24.sas7bdat"));
        ds.getHeader3().createdTimestamp = Double.NaN;
        // Absent rather than 1960-01-01T00:00; the library skips it instead of failing.
        assertNull(ds.getCreated());
        LibraryBdat lib = ds.getLibrary();
        assertNotNull(lib);
        assertNull(lib.getCreated());
        assertEquals(ds.getModified(), lib.getModified());
    }


    private static Map<String, Long> uppercaseKeys(Map<String, Long> aRows)
    {
        Map<String, Long> out = new TreeMap<>();
        aRows.forEach((k, v) -> out.put(k.toUpperCase(java.util.Locale.ROOT), v));
        return out;
    }
}

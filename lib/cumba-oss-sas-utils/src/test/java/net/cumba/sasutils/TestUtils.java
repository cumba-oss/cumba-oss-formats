package net.cumba.sasutils;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.mutable.MutableLong;
import org.junit.jupiter.api.Assertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Format-independent assertions for the SAS reader tests. A subclass supplies
 * {@link #getLibrary(File)} for its format; the helpers parse a fixture, check row and column
 * counts and dump every observation to a {@code ;}-separated CSV file under {@code target/} of the
 * directory named by the {@code projectBasedir} system property, for inspection.
 */
public abstract class TestUtils
{

    private static final Logger LOGGER = LoggerFactory.getLogger(TestUtils.class);

    /**
     * Parses {@code file} with the parser of the format under test.
     *
     * @param file
     *            the fixture file
     * @return the parsed library
     * @throws IOException
     *             if the file cannot be read
     */
    public abstract Library getLibrary(File file) throws IOException;


    /**
     * Parses {@code file} and dumps every dataset to CSV without checking row or column counts.
     *
     * @param file
     *            the fixture file
     * @return the parsed library
     * @throws Exception
     *             whatever parsing or the dump throws, after logging it
     */
    public Library assertLibraryToCsv(File file) throws Exception
    {
        return assertLibraryToCsv(file, null, null);
    }


    /**
     * Parses {@code file}, then checks every dataset against the expected counts while dumping it
     * to CSV (see {@link #assertDatasetToCsv(Dataset, File, Long, Integer)}).
     *
     * @param file
     *            the fixture file
     * @param expectedRows
     *            the row count every dataset must have, or {@code null} for unchecked
     * @param expectedColumns
     *            the column count every dataset must have, or {@code null} for unchecked
     * @return the parsed library
     * @throws Exception
     *             whatever parsing, the checks or the dump throw, after logging it
     */
    public Library assertLibraryToCsv(File file, Long expectedRows, Integer expectedColumns)
        throws Exception
    {
        try
        {
            Library library = getLibrary(file);
            assertLibraryToCsv(library, file, expectedRows, expectedColumns);
            return library;
        }
        catch (Exception e)
        {
            LOGGER.error("", e);
            throw e;
        }

    }


    /**
     * Checks every dataset of {@code library} against the expected counts while dumping it to CSV
     * (see {@link #assertDatasetToCsv(Dataset, File, Long, Integer)}).
     *
     * @param library
     *            the library parsed from {@code file}
     * @param file
     *            the file the library was parsed from; observations are re-read from it
     * @param expectedRows
     *            the row count every dataset must have, or {@code null} for unchecked
     * @param expectedColumns
     *            the column count every dataset must have, or {@code null} for unchecked
     * @throws IOException
     *             if reading the observations or writing the CSV file fails
     */
    public void assertLibraryToCsv(Library library, File file, Long expectedRows,
            Integer expectedColumns)
        throws IOException
    {
        for (Dataset dataset : library.getDatasets())
        {
            assertDatasetToCsv(dataset, file, expectedRows, expectedColumns);
        }
    }


    /**
     * Checks the first dataset of {@code library}. When the dataset reports a row count in its
     * metadata, the live row count (for SAS7BDAT: the count minus deleted rows) must equal
     * {@code expectedRows}; a dataset whose {@link Dataset#getRowCount()} throws
     * {@link UnsupportedOperationException} is skipped for this check. Then, with {@code csv}, the
     * dataset is dumped and checked as in
     * {@link #assertDatasetToCsv(Dataset, File, Long, Integer)}; without it only the metadata
     * column count is checked.
     *
     * @param library
     *            the library parsed from {@code file}
     * @param file
     *            the file the library was parsed from
     * @param expectedRows
     *            the expected row count, or {@code null} for unchecked; compared whenever the
     *            dataset reports one
     * @param expectedColumns
     *            the expected column count, or {@code null} for unchecked
     * @param csv
     *            {@code true} to read every observation and dump it to CSV
     * @throws IOException
     *             if reading the observations or writing the CSV file fails
     */
    public void assertLibrarySingleDataset(Library library, File file, Long expectedRows,
            Integer expectedColumns, boolean csv)
        throws IOException
    {
        Dataset dataset = library.getDatasets().get(0);
        try
        {
            Long rc = dataset.getRowCount();
            // A fixture whose name carries no <columns>x<rows> shape has no expected count
            // (TestFile: null means unchecked); comparing null to the count failed every such
            // fixture - the @Disabled testExportAll / testLarge sweeps read exactly those.
            if (rc != null && expectedRows != null)
            {
                // getRowCount() is the total physical row count (live + deleted); the fixture
                // filename encodes the live (non-deleted) count, so subtract deleted observations
                // where the dataset exposes them.
                long live = rc;
                if (dataset instanceof net.cumba.sasutils.bdat.DatasetBdat bdat)
                {
                    Long deleted = bdat.getDeletedObservationCount();
                    if (deleted != null)
                    {
                        live = rc - deleted;
                    }
                }
                Assertions.assertEquals(expectedRows, live);
            }
        }
        catch (UnsupportedOperationException ignored)
        {
            // Row count is optional; some providers don't expose it without iterating.
        }

        if (csv)
        {
            assertDatasetToCsv(dataset, file, expectedRows, expectedColumns);
        }
        else if (expectedColumns != null)
        {
            // Without the CSV pass the column count is still checkable from the metadata.
            Assertions.assertEquals(expectedColumns, dataset.getVariables().size(),
                    "Expected " + expectedColumns + " columns in metadata");
        }
    }


    /**
     * Reads every observation of {@code dataset} and writes it to
     * {@code target/<file name>_<dataset name>_out.csv}: a header line of variable names, then one
     * line per observation, separated by {@code ;}, with numbers as plain decimals ({@code NaN}
     * kept) and missing values empty. Checks the column count in the metadata and in every row, and
     * the total row count, for each expectation that is not {@code null}.
     *
     * @param dataset
     *            the dataset to read
     * @param file
     *            the file the dataset was parsed from; observations are read from it
     * @param expectedRows
     *            the expected row count, or {@code null} for unchecked
     * @param expectedColumns
     *            the expected column count, or {@code null} for unchecked
     * @throws IOException
     *             if reading the observations or writing the CSV file fails
     */
    public void assertDatasetToCsv(Dataset dataset, File file, Long expectedRows,
            Integer expectedColumns)
        throws IOException
    {

        LOGGER.info("file: {} member: {}", file, dataset);

        if (expectedColumns != null)
        {
            Assertions.assertEquals(expectedColumns, dataset.getVariables().size(),
                    "Expected " + expectedColumns + " columns but only found "
                            + dataset.getVariables().size() + " in metadata");
        }

        File outFile = new File(System.getProperty("projectBasedir"),
                "target/" + file.getName() + "_" + dataset.getName().trim() + "_out.csv");

        LOGGER.info("outFile: {}", outFile);

        MutableLong rows = new MutableLong(0);

        try (PrintWriter pw = new PrintWriter(outFile, StandardCharsets.UTF_8))
        {
            // header
            pw.println(dataset.getVariables().stream().map(Variable::getName)
                    .collect(Collectors.joining(";")));

            LOGGER.info("iterating observations");

            // The stream owns the file handle (its onClose closes it): close it, or the fixture
            // stays open - and locked on Windows - until the JVM exits.
            try (Stream<Observation> observations = dataset.streamObservations(file))
            {
                observations.forEach(obs ->
                {
                    List<Object> vals = new ArrayList<>(obs.getValues().values());

                    if (expectedColumns != null)
                    {
                        Assertions.assertEquals(expectedColumns, vals.size(),
                                "Expected " + expectedColumns + " columns but only found "
                                        + vals.size() + " at row " + rows.longValue());
                    }
                    for (int i = 0; i < vals.size(); i++)
                    {
                        Object val = vals.get(i);
                        if (val instanceof Double d)
                        {
                            String s = d.isNaN() ? "NaN"
                                    : new BigDecimal(d.toString()).stripTrailingZeros()
                                            .toPlainString();
                            vals.set(i, s);
                        }
                    }

                    pw.println(vals.stream().map(v -> v == null ? "" : v.toString())
                            .collect(Collectors.joining(";")));
                    rows.increment();
                });
            }
        }

        if (expectedRows != null)
        {
            Assertions.assertEquals(expectedRows, rows.longValue(),
                    "Expected " + expectedRows + " rows but found " + rows.longValue());
        }

    }


    /**
     * Same as {@code assertFixture(test, true)}: checks the fixture including the CSV dump.
     *
     * @param test
     *            the fixture with its expected shape
     * @throws IOException
     *             if reading the fixture or writing the CSV file fails
     */
    public void assertFixture(TestFile test) throws IOException
    {
        assertFixture(test, true);
    }


    /**
     * Parses the fixture's file and checks its first dataset against the fixture's expected shape
     * (see {@link #assertLibrarySingleDataset(Library, File, Long, Integer, boolean)}).
     *
     * @param test
     *            the fixture with its expected shape
     * @param csv
     *            {@code true} to read every observation and dump it to CSV
     * @throws IOException
     *             if reading the fixture or writing the CSV file fails
     */
    public void assertFixture(TestFile test, boolean csv) throws IOException
    {
        Library library = getLibrary(test.file);
        assertLibrarySingleDataset(library, test.file, test.rows, test.columns, csv);
    }


    /**
     * Picks the one fixture of a name out of a prefix match: {@code <name>_<columns>x<rows>.<ext>}
     * or {@code <name>.<ext>}, so {@code numeric3} is never {@code numeric3_deleted_8x37} and
     * {@code doubles} never {@code doubles2_20x50}, whatever order the directory was listed in.
     *
     * @param aCandidates
     *            the files whose name starts with {@code aName}
     * @param aName
     *            the fixture's name, without its shape and extension
     * @param aExtension
     *            the extension, without the dot
     * @return the fixture
     * @throws IllegalArgumentException
     *             when no file or more than one has that name
     */
    public static File exactFixture(Collection<File> aCandidates, String aName, String aExtension)
    {
        Pattern exact = Pattern
                .compile(Pattern.quote(aName) + "(_\\d+x\\d+)?\\." + Pattern.quote(aExtension));
        List<File> named = aCandidates.stream().filter(f -> exact.matcher(f.getName()).matches())
                .toList();
        if (named.size() != 1)
        {
            throw new IllegalArgumentException("expected exactly one fixture named " + aName + " ("
                    + aName + "_<columns>x<rows>." + aExtension + "), found " + named + " among "
                    + aCandidates);
        }
        return named.get(0);
    }
}

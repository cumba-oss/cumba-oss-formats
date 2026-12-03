package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.cumba.sasutils.Library;
import net.cumba.sasutils.TestFile;
import net.cumba.sasutils.TestUtils;
import org.apache.commons.lang3.NotImplementedException;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class BdatTest extends TestUtils
{

    private static final Logger LOGGER = LoggerFactory.getLogger(BdatTest.class);

    ParserBdat parser = new ParserBdat();

    @Test
    void testNumeric1() throws IOException
    {
        assertFixture(new TestFile(findFile("numeric1")));
    }


    @Test
    void testFolder() throws IOException
    {
        File lib = new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdatlib");
        LibraryBdat library = parser.parseLibrary(lib);

        LOGGER.info("library: {}", library);
        LOGGER.info("created: {}", library.getCreated());
        LOGGER.info("modified: {}", library.getModified());

        assertNotNull(library);
    }


    @Test
    void testDoubles1() throws IOException
    {
        assertFixture(new TestFile(findFile("doubles")));
    }


    @Test
    void testDoubles2() throws IOException
    {
        assertFixture(new TestFile(findFile("doubles2")));
    }


    @Test
    void testNumeric64BigEndian() throws IOException
    {
        assertFixture(new TestFile(findFile("64_numeric4")));
    }


    @Test
    void testExtend1() throws IOException
    {
        assertFixture(new TestFile(findFile("extend_no")));
    }


    @Test
    void testExtend2() throws IOException
    {
        assertFixture(new TestFile(findFile("extend_yes")));
    }


    @Test
    void testNumeric2() throws IOException
    {
        assertFixture(new TestFile(findFile("numeric2")), false);
    }


    @Test
    void testNumeric3() throws IOException
    {
        assertFixture(new TestFile(findFile("numeric3")));
    }


    @Test
    void testPercents() throws IOException
    {
        assertFixture(new TestFile(findFile("percents")), true);
    }


    @Test
    void fileWithLabel() throws IOException
    {
        assertFixture(new TestFile(findFile("file_with_label")));
    }


    @Test
    void testCompDeleted() throws IOException
    {
        assertFixture(new TestFile(findFile("comp_deleted")));
    }


    @Test
    void testDeleted() throws IOException
    {
        assertFixture(new TestFile(findFile("data_page_with_deleted")));
    }


    @Test
    void testMixed1() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed1")));
    }


    @Test
    void testMixed3() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed3")));
    }


    @Test
    void testMixed4() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed4")), false);
    }


    @Test
    void testMixedMisc() throws IOException
    {
        assertFixture(new TestFile(findFile("mix_data_misc")), false);
    }


    @Test
    void testMixedFormats() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed_formats")));
    }


    @Test
    void testMixedFormats2() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed_formats2")));
    }


    @Test
    void testMixed2() throws IOException
    {
        assertFixture(new TestFile(findFile("mixed2")), true);
    }


    @Test
    void testDatasetWithTime() throws IOException
    {
        assertFixture(new TestFile(findFile("time")));
    }


    @Test
    void testDatasetNames() throws IOException
    {
        List<File> files = findFiles("");
        List<String> datasetnames = new ArrayList<>();
        for (File file : files)
        {
            try
            {
                Library library = getLibrary(file);
                library.getDatasets().forEach(d ->
                {
                    datasetnames.add(file.getName() + " = " + d.getName());
                });
            }
            catch (NotImplementedException e)
            {
                LOGGER.warn("error on " + file, e);
            }
        }
        LOGGER.info("names: {}", datasetnames);
        assertNotNull(datasetnames);
    }


    @Override
    public Library getLibrary(File file) throws IOException
    {
        return parser.parseLibrary(file);
    }


    /**
     * The one {@code .sas7bdat} fixture named {@code <name>_<columns>x<rows>.sas7bdat} (or
     * {@code <name>.sas7bdat}). Never the first of a prefix match: {@link File#listFiles()} has no
     * order, so {@code numeric3} picked {@code numeric3_deleted_8x37} on macOS and
     * {@code numeric3_8x37} on Linux (v0.7.0 tag build, 2026-12-02); none or several fail.
     */
    public File findFile(String name)
    {
        return exactFixture(findFiles(name), name, "sas7bdat");
    }


    /**
     * The {@code .sas7bdat} fixtures whose name starts with {@code prefix}. Only that extension:
     * the fixture directory also holds {@code NOTICE-test-fixtures.md}, which is not a library.
     */
    public List<File> findFiles(String prefix)
    {
        List<File> files = new ArrayList<>();
        File folder = new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat");
        if (folder.exists() && folder.listFiles() != null)
        {
            for (File file : folder.listFiles())
            {
                if (file.getName().startsWith(prefix) && file.getName().endsWith(".sas7bdat"))
                {
                    files.add(file);
                }
            }
        }
        folder = new File(System.getProperty("projectBasedir"),
                "src/ignore/resources/net/cumba/sasutils/bdat");
        if (folder.exists() && folder.listFiles() != null)
        {
            for (File file : folder.listFiles())
            {
                if (file.getName().startsWith(prefix) && file.getName().endsWith(".sas7bdat"))
                {
                    files.add(file);
                }
            }
        }
        if (files.isEmpty())
        {
            throw new IllegalArgumentException("File with prefix: " + prefix + " not found");
        }
        return files;
    }

}

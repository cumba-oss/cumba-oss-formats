package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.cumba.sasutils.bdat.DatasetBdat;
import net.cumba.sasutils.bdat.LibraryBdat;
import net.cumba.sasutils.bdat.ParserBdat;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * Pins the accessors of the format-independent core classes ({@link Dataset}, {@link Library},
 * {@link Observation}, {@link SasConstants}) against a real BDAT fixture.
 *
 * <p>
 * {@code file_with_label_2x2.sas7bdat} is used throughout because it is the smallest fixture: 2
 * columns x 2 rows.
 */
class SasUtilsCoreAccessorTest
{

    private static final String SMALL = "file_with_label_2x2.sas7bdat";

    private static File fixture(String name)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/" + name);
    }

    // ------------------------------------------------------------------- Dataset


    @Test
    void getLibraryReturnsTheLibraryThatWasHandedToTheConstructor() throws IOException
    {
        DatasetBdat parsed = new ParserBdat().parseDataset(fixture(SMALL));
        Library library = parsed.getLibrary();
        assertEquals(fixture(SMALL), library.getFile());
        // Same instance on every call - it is a plain field read, not a lookup.
        assertSame(library, parsed.getLibrary());

        assertNull(new DatasetBdat((LibraryBdat) null).getLibrary());
    }


    @Test
    void streamObservationsWithoutAFileReadsThroughTheLibrarysOwnFile() throws IOException
    {
        DatasetBdat parsed = new ParserBdat().parseDataset(fixture(SMALL));
        List<Observation> observations = new ArrayList<>();
        try (Stream<Observation> stream = parsed.streamObservations())
        {
            stream.forEach(observations::add);
        }
        // The fixture name encodes the shape: 2 columns x 2 rows.
        assertEquals(2, observations.size());
        assertEquals(2, observations.get(0).getValues().size());
    }


    @Test
    void streamObservationsFailsWhenTheDatasetHasNoLibraryToReadFrom()
    {
        DatasetBdat orphan = new DatasetBdat((LibraryBdat) null);
        assertThrows(IllegalStateException.class, orphan::streamObservations);
    }

    // ------------------------------------------------------------------- Library


    @Test
    void getFileReturnsTheFileTheLibraryWasOpenedOn() throws IOException
    {
        File file = fixture(SMALL);
        LibraryBdat library = new ParserBdat().parseLibrary(file);
        assertEquals(file, library.getFile());
        assertSame(library.getFile(), library.getFile());
    }

    // --------------------------------------------------------------- Observation


    @Test
    void getValuesExposesEveryValuePutOnTheObservationInInsertionOrder() throws IOException
    {
        DatasetBdat parsed = new ParserBdat().parseDataset(fixture(SMALL));
        Variable first = parsed.getVariables().get(0);
        Variable second = parsed.getVariables().get(1);

        Observation observation = new Observation();
        observation.putValue(first, 1.0d);
        observation.putValue(second, null);

        Map<Variable, Object> values = observation.getValues();
        assertEquals(2, values.size());
        assertEquals(List.of(first, second), new ArrayList<>(values.keySet()));
        assertEquals(1.0d, values.get(first));
        assertNull(values.get(second));
        // getValue() and getValues() must agree; both read the same map.
        assertEquals(1.0d, observation.getValue(first));
    }


    @Test
    void getValuesOfAParsedObservationIsKeyedByTheDatasetsOwnVariables() throws IOException
    {
        DatasetBdat parsed = new ParserBdat().parseDataset(fixture(SMALL));
        try (Stream<Observation> stream = parsed.streamObservations())
        {
            Observation first = stream.findFirst().orElseThrow();
            assertEquals(new ArrayList<>(parsed.getVariables()),
                    new ArrayList<>(first.getValues().keySet()));
        }
    }

    // -------------------------------------------------------------- SasConstants


    @Test
    void peekBytesReturnsTheBytesAndLeavesThePosition() throws IOException
    {
        ByteArrayInputStream in = new ByteArrayInputStream(
                "ABCDEFGH".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals('A', in.read());
        assertEquals("BCDE",
                new String(SasConstants.peekBytes(in, 4), StandardCharsets.ISO_8859_1));
        assertEquals('B', in.read());
    }


    @Test
    void peekBytesReturnsAShortTailInsteadOfFailing() throws IOException
    {
        ByteArrayInputStream in = new ByteArrayInputStream(
                "ABC".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals('A', in.read());
        assertEquals("BC", new String(SasConstants.peekBytes(in, 8), StandardCharsets.ISO_8859_1));
        assertEquals('B', in.read());
        assertEquals(0, SasConstants.peekBytes(new ByteArrayInputStream(new byte[0]), 8).length);
    }


    @Test
    void debugBytesReadsNothingWhileDebugIsOff() throws IOException
    {
        // The test classpath has no SLF4J provider (src/test/resources/logback.xml has no
        // logback to read it), so every logger is the no-op one.
        assertFalse(LoggerFactory.getLogger(SasConstants.class).isDebugEnabled(),
                "an SLF4J provider with DEBUG on for SasConstants is on the test classpath");
        try (InputStream untouchable = new InputStream()
        {

            @Override
            public int read()
            {
                throw new AssertionError("a logging peek read the stream with DEBUG off");
            }


            @Override
            public int read(byte[] aBuffer, int aOffset, int aLength)
            {
                throw new AssertionError("a logging peek read the stream with DEBUG off");
            }


            @Override
            public synchronized void mark(int aReadLimit)
            {
                throw new AssertionError("a logging peek marked the stream with DEBUG off");
            }
        })
        {
            SasConstants.debugBytes(untouchable, 8);
        }
    }

}

package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A bare {@code NaN}, {@code Infinity} or {@code -Infinity} token in a row is not JSON, and one
 * such cell used to fail the whole parse. It is read as the non-finite {@code double} it spells, so
 * the caller can store that one cell as an error (owner ruling CX-D48 O6, 2026-11-10: JSON has no
 * NaN value; the 2026-09-25 precedent: a bad cell is never a failed load). The quoted text
 * {@code "NaN"} stays the string it is. Both routes are covered: the single-threaded parse and the
 * parallel NDJSON chunks.
 */
class DataSetJsonTableParserNonNumericTokenTest
{

    private static final String META = """
            {"datasetJSONCreationDateTime":"2026-11-10T00:00:00","datasetJSONVersion":"1.1.0",
             "itemGroupOID":"IG.NAN","name":"NAN","label":"NaN","records":5,
             "columns":[{"itemOID":"IT.V","name":"V","label":"V","dataType":"double"}]""";

    private static final String[] ROWS =
    {
            "[1.5]", "[NaN]", "[Infinity]", "[-Infinity]", "[\"NaN\"]"
    };

    @TempDir
    Path tmp;

    private static void assertRead(List<Object> aValues)
    {
        assertEquals(5, aValues.size());
        assertEquals(1.5, aValues.get(0));
        assertTrue(Double.isNaN((Double) aValues.get(1)), "NaN");
        assertEquals(Double.POSITIVE_INFINITY, aValues.get(2));
        assertEquals(Double.NEGATIVE_INFINITY, aValues.get(3));
        assertEquals("NaN", aValues.get(4), "a quoted NaN is text");
    }


    @Test
    void bareNonNumericTokensAreReadNotAParseFailure() throws IOException
    {
        String json = META + ",\"rows\":[" + String.join(",", ROWS) + "]}";
        List<Object> values = new ArrayList<>();
        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        parser.setHandlerMetadata(_ -> 0);
        parser.setHandlerRow((_, _, aValues) ->
        {
            values.add(aValues[0]);
            return 0;
        });

        parser.parseDataSet(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));

        assertRead(values);
    }


    @Test
    void bareNonNumericTokensAreReadInParallelChunks() throws IOException
    {
        Path f = tmp.resolve("nan.ndjson");
        Files.writeString(f, META + "}\n" + String.join("\n", ROWS) + "\n", StandardCharsets.UTF_8);
        List<Object> values = Collections.synchronizedList(new ArrayList<>());
        Map<Integer, List<Object>> chunks = new ConcurrentSkipListMap<>();
        DataSetJsonTableParallelParser parser = new DataSetJsonTableParallelParser();
        parser.setMinBytesForParallel(0L);
        parser.setParallelism(2);
        parser.setHandlerMetadata(_ -> 0);
        parser.setHandlerRow((_, _, aValues) ->
        {
            values.add(aValues[0]);
            return 0;
        });
        // calls for one chunk are serial and in file order; chunks follow file order by index
        parser.setHandlerChunkRows((aChunk, _, aCount, aRows) ->
        {
            List<Object> chunk = chunks.computeIfAbsent(aChunk, _ -> new ArrayList<>());
            for (int i = 0; i < aCount; i++)
            {
                chunk.add(aRows[i][0]);
            }
            return 0;
        });

        parser.parseDataSet(f);

        chunks.values().forEach(values::addAll);
        assertRead(values);
    }
}

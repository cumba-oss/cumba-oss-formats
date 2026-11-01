package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests that exercise the File, Path and URL entry points of
 * {@link DataSetJsonTableParser#parseDataSet(java.io.File)},
 * {@link DataSetJsonTableParser#parseDataSet(java.nio.file.Path)} and
 * {@link DataSetJsonTableParser#parseDataSet(java.net.URL)}.
 */
class DataSetJsonTableParserFileSourcesTest
{

    private static final String SIMPLE_JSON = """
            {"datasetJSONCreationDateTime":"2025-01-01T00:00:00",
             "datasetJSONVersion":"1.1.0",
             "itemGroupOID":"IG.DM",
             "name":"DM",
             "label":"Demographics",
             "records":1,
             "columns":[{"itemOID":"IT.V","name":"V","label":"V","dataType":"string"}],
             "rows":[["x"]]}
            """;

    @Test
    void testParseDataSetFromFile(@TempDir Path tmp) throws IOException
    {
        File f = tmp.resolve("simple.json").toFile();
        Files.write(f.toPath(), SIMPLE_JSON.getBytes(StandardCharsets.UTF_8));

        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();
        AtomicInteger rows = new AtomicInteger();

        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, n, _) ->
        {
            rows.addAndGet(n);
            return 0;
        });

        parser.parseDataSet(f);

        assertNotNull(table.get());
        assertEquals("DM", table.get().getName());
        assertEquals(1, rows.get());
    }


    @Test
    void testParseDataSetFromPath(@TempDir Path tmp) throws IOException
    {
        Path p = tmp.resolve("simple-path.json");
        Files.writeString(p, SIMPLE_JSON);

        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();

        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, _, _) -> 0);

        parser.parseDataSet(p);

        assertNotNull(table.get());
        assertEquals("DM", table.get().getName());
    }


    @Test
    void testParseDataSetFromUrl(@TempDir Path tmp) throws IOException
    {
        Path p = tmp.resolve("simple-url.json");
        Files.writeString(p, SIMPLE_JSON);
        URL url = p.toUri().toURL();

        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();

        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, _, _) -> 0);

        parser.parseDataSet(url);

        assertNotNull(table.get());
        assertEquals("DM", table.get().getName());
    }


    /**
     * A zip replaced during the session is read afresh through {@code parseDataSet(URL)}. With
     * {@code URL.openStream()} a {@code jar:} URL left the archive in {@code JarURLConnection}'s
     * JVM-wide cache after close, and the re-read returned the OLD dataset (measured on Linux; on
     * Windows the {@code delete} below failed on the cached handle). PLAN-jar-url-stream-cache.
     */
    @Test
    void testParseDataSetFromAReplacedZipReadsItAfresh(@TempDir Path tmp) throws IOException
    {
        Path zip = tmp.resolve("bundle.zip");
        writeZip(zip, SIMPLE_JSON);
        URL url = URI.create("jar:" + zip.toUri() + "!/dm.json").toURL();
        assertEquals("DM", parseName(url));

        Files.delete(zip);
        writeZip(zip, SIMPLE_JSON.replace("\"name\":\"DM\"", "\"name\":\"AE\""));

        assertEquals("AE", parseName(url), "the replaced zip must be read, not the cached one");
    }


    private static void writeZip(Path aZip, String aJson) throws IOException
    {
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(
                Files.newOutputStream(aZip)))
        {
            zos.putNextEntry(new java.util.zip.ZipEntry("dm.json"));
            zos.write(aJson.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
    }


    private static String parseName(URL aUrl) throws IOException
    {
        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();
        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, _, _) -> 0);
        parser.parseDataSet(aUrl);
        assertNotNull(table.get());
        return table.get().getName();
    }


    @Test
    void testParseDataSetFromGzipFile(@TempDir Path tmp) throws IOException
    {
        Path p = tmp.resolve("simple.json.gz");
        try (var out = Files.newOutputStream(p); GZIPOutputStream gz = new GZIPOutputStream(out))
        {
            gz.write(SIMPLE_JSON.getBytes(StandardCharsets.UTF_8));
        }

        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();

        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, _, _) -> 0);

        parser.parseDataSet(p.toFile());

        assertNotNull(table.get());
    }


    @Test
    void testParseDataSetFromPathOfMissingFile(@TempDir Path tmp)
    {
        Path missing = tmp.resolve("does-not-exist.json");
        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        assertThrows(IOException.class, () -> parser.parseDataSet(missing));
    }

    // ---- HTTP: gzip negotiated and decoded (PLAN-testdata-hosting-gzip B2) ----


    /**
     * Starts a loopback server that answers {@code /dm.json} with the gzip of {@link #SIMPLE_JSON}
     * and {@code Content-Encoding: aEncoding}, unconditionally (the shape of a gz-only file under
     * nginx gzip_static), and records each request's {@code Accept-Encoding} ("" when absent).
     */
    private static HttpServer serveGzip(String aEncoding, List<String> aAcceptEncodings)
        throws IOException
    {
        HttpServer server = HttpServer
                .create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/dm.json", exchange ->
        {
            // try-with-resources closes the exchange exactly once
            try (exchange)
            {
                String accept = exchange.getRequestHeaders().getFirst("Accept-Encoding");
                aAcceptEncodings.add(accept == null ? "" : accept);
                byte[] out = gzip(SIMPLE_JSON.getBytes(StandardCharsets.UTF_8));
                exchange.getResponseHeaders().set("Content-Encoding", aEncoding);
                exchange.sendResponseHeaders(200, out.length);
                exchange.getResponseBody().write(out);
            }
        });
        server.start();
        return server;
    }


    private static URL urlOf(HttpServer aServer) throws IOException
    {
        return URI.create("http://127.0.0.1:" + aServer.getAddress().getPort() + "/dm.json")
                .toURL();
    }


    /** The bytes {@code openStream} hands its caller: the decoding is asserted, not sniffed. */
    private static byte[] openedBytes(URL aUrl) throws IOException
    {
        try (InputStream in = DataSetJsonTableParser.openStream(aUrl, Path::of))
        {
            return in.readAllBytes();
        }
    }


    @Test
    void theUrlFormAsksAnHttpServerForGzipAndReadsTheGzipBody() throws IOException
    {
        // The request header is the discriminating assertion here: parseDataSet(InputStream)
        // sniffs gzip magic bytes, so the body would parse either way (TD-P2).
        List<String> acceptEncodings = new CopyOnWriteArrayList<>();
        HttpServer server = serveGzip("gzip", acceptEncodings);
        try
        {
            assertEquals("DM", parseName(urlOf(server)));
            assertEquals(List.of("gzip"), acceptEncodings,
                    "the request carried Accept-Encoding: gzip");
        }
        finally
        {
            server.stop(0);
        }
    }


    @Test
    void openStreamHandsTheCallerTheDecodedBytesOfAGzipEncodedBody() throws IOException
    {
        // Byte level, below parseDataSet's gzip sniffing: as URIHelperGzipTest in cumba-help.
        HttpServer server = serveGzip("gzip", new CopyOnWriteArrayList<>());
        try
        {
            assertArrayEquals(SIMPLE_JSON.getBytes(StandardCharsets.UTF_8),
                    openedBytes(urlOf(server)));
        }
        finally
        {
            server.stop(0);
        }
    }


    @Test
    void anXGzipContentEncodingIsDecodedAsGzip() throws IOException
    {
        // RFC 9110 §8.4.1.3: a recipient SHOULD treat x-gzip as gzip
        HttpServer server = serveGzip("x-gzip", new CopyOnWriteArrayList<>());
        try
        {
            assertArrayEquals(SIMPLE_JSON.getBytes(StandardCharsets.UTF_8),
                    openedBytes(urlOf(server)));
        }
        finally
        {
            server.stop(0);
        }
    }


    @Test
    void aBrokenGzipHeaderClosesTheBodyBeforeItThrows() throws IOException
    {
        AtomicBoolean closed = new AtomicBoolean();
        InputStream in = new ByteArrayInputStream("not gzip".getBytes(StandardCharsets.UTF_8))
        {

            @Override
            public void close() throws IOException
            {
                closed.set(true);
                super.close();
            }
        };

        IOException e = assertThrows(IOException.class,
                () -> DataSetJsonTableParser.decode(in, "GZIP"));
        assertTrue(e instanceof ZipException || e instanceof EOFException, e.toString());
        assertTrue(closed.get(), "the connection's stream is closed, not leaked");
    }


    @Test
    void aCloseFailureAfterABrokenGzipHeaderIsKeptAsSuppressed()
    {
        IOException closeFailure = new IOException("close failed");
        InputStream in = new ByteArrayInputStream("not gzip".getBytes(StandardCharsets.UTF_8))
        {

            @Override
            public void close() throws IOException
            {
                throw closeFailure;
            }
        };

        IOException e = assertThrows(IOException.class,
                () -> DataSetJsonTableParser.decode(in, "gzip"));
        assertEquals(List.of(closeFailure), List.of(e.getSuppressed()));
    }


    @Test
    void aValidGzipBodyDecodesAndAnyOtherEncodingPassesThrough() throws IOException
    {
        byte[] body = SIMPLE_JSON.getBytes(StandardCharsets.UTF_8);
        try (InputStream decoded = DataSetJsonTableParser
                .decode(new ByteArrayInputStream(gzip(body)), "gzip"))
        {
            assertArrayEquals(body, decoded.readAllBytes());
        }
        try (InputStream plain = new ByteArrayInputStream(body))
        {
            assertSame(plain, DataSetJsonTableParser.decode(plain, null));
            assertSame(plain, DataSetJsonTableParser.decode(plain, "identity"));
        }
    }


    private static byte[] gzip(byte[] aBytes) throws IOException
    {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bos))
        {
            gz.write(aBytes);
        }
        return bos.toByteArray();
    }

    // testRoundTripJsonPrettyPrintedRead moved to
    // net.cumba.cdisc.dsj.writer.DataSetJsonWriterRoundTripTest — it builds its fixture
    // through DsjTableWriter, which lives in the writer module. The dependency runs
    // writer -> reader, never the reverse.
}

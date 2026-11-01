package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link DataSetJsonTableParser#parseDataSet(URL)} reads a {@code file:} URL with a host (a Windows
 * UNC path) through {@code Path.of}, as {@code URIHelper.openStream} does for a URI; every other
 * URL keeps its {@code URLConnection} route (PLAN-file-uri-unc-access FU1b). Linux cannot make a
 * UNC share and its {@code Path.of} refuses every authority, so the host route is driven through
 * the package-private resolver seam, as in {@code cumba-help}'s {@code URIHelperHostRouteTest}.
 */
class DataSetJsonTableParserHostRouteTest
{

    private static final String JSON = """
            {"datasetJSONCreationDateTime":"2025-01-01T00:00:00",
             "datasetJSONVersion":"1.1.0",
             "itemGroupOID":"IG.DM",
             "name":"DM",
             "label":"Demographics",
             "records":1,
             "columns":[{"itemOID":"IT.V","name":"V","label":"V","dataType":"string"}],
             "rows":[["x"]]}
            """;

    private static final byte[] CONTENT = JSON.getBytes(StandardCharsets.UTF_8);

    /** A host that never resolves: the host route must not touch the network. */
    private static final String HOST_URL = "file://share-host.invalid/share/dm.json";

    @TempDir
    Path tmp;

    private final List<URI> resolved = new ArrayList<>();

    /** A resolver standing in for Windows' {@code Path.of}: every host URI maps to the target. */
    private Function<URI, Path> resolverTo(Path aTarget)
    {
        return u ->
        {
            resolved.add(u);
            return aTarget;
        };
    }


    private static Path neverCalled(URI aUri)
    {
        return fail("the resolver must not be asked for " + aUri);
    }


    private static byte[] readAll(URL aUrl, Function<URI, Path> aResolver) throws IOException
    {
        try (InputStream in = DataSetJsonTableParser.openStream(aUrl, aResolver))
        {
            return in.readAllBytes();
        }
    }


    private Path file() throws IOException
    {
        return Files.write(tmp.resolve("dm.json"), CONTENT);
    }


    @Test
    void aFileUrlWithAHostOpensThroughTheResolver() throws IOException
    {
        Path target = file();

        assertArrayEquals(CONTENT, readAll(URI.create(HOST_URL).toURL(), resolverTo(target)));
        assertEquals(List.of(URI.create(HOST_URL)), resolved);
    }


    @Test
    void theFragmentIsStrippedBeforeTheResolverSeesTheUri() throws IOException
    {
        Path target = file();

        assertArrayEquals(CONTENT,
                readAll(URI.create(HOST_URL + "#DM").toURL(), resolverTo(target)));
        assertEquals(List.of(URI.create(HOST_URL)), resolved,
                "Path.of refuses a fragment, so it is dropped first");
    }


    @Test
    @SuppressWarnings("deprecation") // new URL(String): the only way to build the raw form
    void aRawUrlThatIsNotAValidUriKeepsTheHostRoute() throws IOException
    {
        // The raw form File.toURL gives: a space is not quoted, so URL.toURI() refuses the URL.
        // Rebuilt from its components, the URI keeps the host instead of dropping to
        // URLConnection, which would ask share-host.invalid over FTP.
        Path target = file();
        URL raw = new URL("file://share-host.invalid/share/my dm.json#DM");

        assertArrayEquals(CONTENT, readAll(raw, resolverTo(target)));
        assertEquals(List.of(URI.create("file://share-host.invalid/share/my%20dm.json")), resolved,
                "the space is quoted and the fragment dropped");
    }


    @Test
    void aMissingFileOnTheHostRouteIsReportedAsNotFound() throws IOException
    {
        Path missing = tmp.resolve("ae.json");
        URL url = URI.create(HOST_URL).toURL();

        FileNotFoundException e = assertThrows(FileNotFoundException.class,
                () -> readAll(url, resolverTo(missing)));
        assertEquals(missing + " (not found)", e.getMessage());
        assertInstanceOf(NoSuchFileException.class, e.getCause());
    }


    @Test
    void aFileUrlWithoutAHostNeverReachesTheResolver() throws IOException
    {
        assertArrayEquals(CONTENT,
                readAll(file().toUri().toURL(), DataSetJsonTableParserHostRouteTest::neverCalled));
    }


    @Test
    void aHostTheResolverRefusesKeepsTheUrlConnectionRoute() throws IOException
    {
        // what Path.of does with every authority off Windows: today's URLConnection result stays
        URL localhost = URI.create("file://localhost" + file().toUri().getRawPath()).toURL();
        Function<URI, Path> refusing = u ->
        {
            resolved.add(u);
            throw new IllegalArgumentException("URI has an authority component");
        };

        assertArrayEquals(CONTENT, readAll(localhost, refusing));
        assertEquals(1, resolved.size(), "the host route was tried first");
    }


    @Test
    void aJarUrlNeverReachesTheResolver() throws IOException
    {
        Path zip = tmp.resolve("study.zip");
        try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(
                Files.newOutputStream(zip)))
        {
            out.putNextEntry(new java.util.zip.ZipEntry("dm.json"));
            out.write(CONTENT);
            out.closeEntry();
        }

        assertArrayEquals(CONTENT, readAll(URI.create("jar:" + zip.toUri() + "!/dm.json").toURL(),
                DataSetJsonTableParserHostRouteTest::neverCalled));
    }


    @Test
    void aLocalhostFileUrlStillParsesThroughThePublicForm() throws IOException
    {
        // The owner's FU-Q1 condition: on Linux / macOS Path.of refuses file://localhost/..., so
        // the public form keeps the URLConnection route, which opens it as the local path.
        URL localhost = URI.create("file://localhost" + file().toUri().getRawPath()).toURL();
        DataSetJsonTableParser parser = new DataSetJsonTableParser();
        AtomicReference<DsjTable> table = new AtomicReference<>();
        parser.setHandlerMetadata(t ->
        {
            table.set(t);
            return 0;
        });
        parser.setHandlerRows((_, _, _, _) -> 0);

        parser.parseDataSet(localhost);

        assertNotNull(table.get());
        assertEquals("DM", table.get().getName());
    }
}

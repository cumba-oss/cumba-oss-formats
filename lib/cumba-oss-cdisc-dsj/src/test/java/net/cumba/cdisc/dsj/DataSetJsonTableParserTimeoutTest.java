package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * {@link DataSetJsonTableParser#openStream(URL, java.util.function.Function)} never waits without
 * bound on the {@code URLConnection} route: a server that accepts and stays silent — before its
 * headers or in the middle of its body — fails the open or the read with a
 * {@link SocketTimeoutException} naming the URL (PACK N URL-TIMEOUT-2, the twin of
 * {@code URIHelperTimeoutTest} in {@code cumba-help}: a hanging Dataset-JSON open over http(s)
 * could never be aborted).
 * <p>
 * Each test is bounded by a JUnit {@link Timeout} on a separate thread (a blocked socket read
 * ignores the interrupt a same-thread timeout relies on), so code without the timeouts reads red as
 * a timeout instead of hanging the build. The silent server is a raw {@link ServerSocket}: it holds
 * every accepted socket open until the test ends.
 * </p>
 */
class DataSetJsonTableParserTimeoutTest
{

    /** The read timeout the tests inject: short, so a red run is quick and a green one quicker. */
    private static final int READ_TIMEOUT = 300;

    private ServerSocket server;

    /** Counted down when the test ends: the server then closes the socket it holds. */
    private final CountDownLatch release = new CountDownLatch(1);

    /** Counted down when the acceptor thread has ended. */
    private final CountDownLatch acceptorEnded = new CountDownLatch(1);

    @AfterEach
    void stopServer() throws Exception
    {
        release.countDown();
        if (server != null)
        {
            server.close();
            assertTrue(acceptorEnded.await(5, TimeUnit.SECONDS), "the acceptor must end");
        }
    }


    /**
     * Starts a server that accepts, writes {@code aPrefix} (possibly nothing) and then never sends
     * another byte.
     */
    private URL silentServer(String aUserInfo, String aPrefix) throws IOException
    {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread acceptor = new Thread(() ->
        {
            try
            {
                while (!server.isClosed())
                {
                    try (Socket s = server.accept())
                    {
                        OutputStream out = s.getOutputStream();
                        out.write(aPrefix.getBytes(StandardCharsets.US_ASCII));
                        out.flush();
                        release.await();
                    }
                }
            }
            catch (IOException | InterruptedException closed)
            {
                // the server socket was closed (or the thread interrupted): the test is over
                acceptorEnded.countDown();
            }
            acceptorEnded.countDown();
        }, "DataSetJsonTableParserTimeoutTest-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
        return URI.create("http://" + aUserInfo + "127.0.0.1:" + server.getLocalPort() + "/dm.json")
                .toURL();
    }


    private static InputStream open(URL aURL) throws IOException
    {
        return DataSetJsonTableParser.openStream(aURL, Path::of,
                DataSetJsonTableParser.CONNECT_TIMEOUT_MILLIS, READ_TIMEOUT);
    }


    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aServerSilentBeforeItsHeadersFailsTheOpenNamingTheUrl() throws IOException
    {
        URL url = silentServer("", "");
        long start = System.nanoTime();

        SocketTimeoutException e = assertThrows(SocketTimeoutException.class, () -> open(url));

        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertTrue(millis < 10_000,
                "the open must end on the read timeout, took " + millis + " ms");
        assertTrue(e.getMessage().startsWith(url + ": "), e.getMessage());
        assertTrue(e.getMessage().contains("read timeout " + READ_TIMEOUT + " ms"), e.getMessage());
        assertInstanceOf(SocketTimeoutException.class, e.getCause());
    }


    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aServerSilentInTheMiddleOfItsBodyFailsTheReadNamingTheUrl() throws IOException
    {
        URL url = silentServer("",
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"da");

        try (InputStream in = open(url))
        {
            // the body bytes that did arrive pass through every read form, each answering what it
            // read: a bulk read answering 0 would spin a caller's read loop until the test's limit
            byte[] head = new byte[2];
            int got = 0;
            while (got < head.length)
            {
                int n = in.read(head, got, head.length - got);
                assertTrue(n > 0, "a bulk read of an arrived byte answered " + n);
                got += n;
            }
            assertEquals("{\"", new String(head, StandardCharsets.US_ASCII));
            assertEquals(1, in.skip(1), "the skipped 'd'");
            assertEquals('a', in.read());

            SocketTimeoutException e = assertThrows(SocketTimeoutException.class, in::read);

            assertTrue(e.getMessage().startsWith(url + ": "), e.getMessage());
            assertInstanceOf(SocketTimeoutException.class, e.getCause());
            SocketTimeoutException bulk = assertThrows(SocketTimeoutException.class,
                    () -> in.read(new byte[8], 0, 8));
            assertTrue(bulk.getMessage().startsWith(url + ": "), bulk.getMessage());
            SocketTimeoutException skip = assertThrows(SocketTimeoutException.class,
                    () -> in.skip(8));
            assertTrue(skip.getMessage().startsWith(url + ": "), skip.getMessage());
        }
    }


    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void theMessageDropsTheUserInfo() throws IOException
    {
        URL url = silentServer("reader:s3cret@", "");

        SocketTimeoutException e = assertThrows(SocketTimeoutException.class, () -> open(url));

        assertFalse(e.getMessage().contains("s3cret"), e.getMessage());
        assertFalse(e.getMessage().contains("reader"), e.getMessage());
        assertTrue(
                e.getMessage()
                        .startsWith("http://127.0.0.1:" + server.getLocalPort() + "/dm.json: "),
                e.getMessage());
    }


    @Test
    void theProductionTimeoutsAreBounded()
    {
        assertEquals(15_000, DataSetJsonTableParser.CONNECT_TIMEOUT_MILLIS);
        assertEquals(60_000, DataSetJsonTableParser.READ_TIMEOUT_MILLIS);
    }


    @Test
    void theConnectionCarriesBothTimeouts() throws IOException
    {
        // nothing is connected: openConnection only builds the object
        URL url = URI.create("http://127.0.0.1:1/dm.json").toURL();
        URLConnection plain = url.openConnection();
        assertEquals(0, plain.getConnectTimeout(), "the JDK default (wait forever) this overrides");
        assertEquals(0, plain.getReadTimeout(), "the JDK default (wait forever) this overrides");

        URLConnection c = DataSetJsonTableParser.connection(url, 1_234, 5_678);

        assertEquals(1_234, c.getConnectTimeout());
        assertEquals(5_678, c.getReadTimeout());
        assertFalse(c.getUseCaches());
        assertEquals("gzip", c.getRequestProperty("Accept-Encoding"));
    }
}

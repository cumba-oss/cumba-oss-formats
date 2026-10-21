package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A member cut off right after its NAMESTR records - no padding, no OBS header - is refused with
 * the parser's own message, as an {@link IOException} (owner ruling 2026-10-21: malformed XPT fails
 * as an I/O error; it was an {@code IllegalStateException}). The debug peek in front of the
 * OBS-header check used to read 79 bytes unconditionally and failed first, with a bare
 * {@code EOFException}. The file is a real XPT fixture truncated after its 17th namestr.
 */
class ParserXptTruncatedMemberTest
{

    private static final int RECORD = 80;

    private static final int NAMESTR = 140;

    @TempDir
    Path tmp;

    @Test
    void aMemberWithoutItsObsHeaderIsRefusedByName() throws IOException
    {
        byte[] bytes = Files.readAllBytes(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/numeric_17x10109.xpt").toPath());
        String head = new String(bytes, 0, 1000, StandardCharsets.US_ASCII);
        int namestrHeader = head.indexOf("HEADER RECORD*******NAMESTR HEADER RECORD");
        assertEquals(0, namestrHeader % RECORD, "the NAMESTR header record was found");
        // The variable count is the second 5-digit field after the "!!!!!!!" run.
        int counts = head.indexOf("!!!!!!!", namestrHeader) + 7;
        assertEquals(17, Integer.parseInt(head.substring(counts + 5, counts + 10)));
        int end = namestrHeader + RECORD + 17 * NAMESTR;
        Path file = tmp.resolve("no-obs-header.xpt");
        Files.write(file, Arrays.copyOf(bytes, end));

        XptFormatException e = assertThrows(XptFormatException.class,
                () -> new ParserXpt().parseLibrary(file.toFile()));
        assertTrue(e.getMessage().contains("observation header not found"), e.getMessage());
    }
}

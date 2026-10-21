package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A member whose header declares 136-byte NAMESTR records (the VAX/VMS layout) is refused with a
 * message saying so, as an {@link IOException} (owner ruling 2026-10-21: malformed XPT fails as an
 * I/O error; it was an {@code IllegalStateException}); only the standard 140-byte layout is read.
 * The file is a real XPT fixture with the declared size changed from 0140 to 0136 in its member
 * header.
 */
class ParserXptDescriptor136Test
{

    @TempDir
    Path tmp;

    @Test
    void a136ByteNamestrMemberIsRefusedByName() throws IOException
    {
        byte[] bytes = Files.readAllBytes(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/numeric_17x10109.xpt").toPath());
        String head = new String(bytes, 0, 400, StandardCharsets.US_ASCII);
        int member = head.indexOf("MEMBER  HEADER RECORD");
        int size = head.indexOf("0140  ", member);
        bytes[size + 2] = '3';
        bytes[size + 3] = '6';
        Path file = tmp.resolve("vms136.xpt");
        Files.write(file, bytes);

        XptFormatException e = assertThrows(XptFormatException.class,
                () -> new ParserXpt().parseLibrary(file.toFile()));
        assertEquals("XPT member declares 136-byte NAMESTR records; only the standard 140-byte"
                + " layout is supported (136 is the VAX/VMS layout)", e.getMessage());
    }
}

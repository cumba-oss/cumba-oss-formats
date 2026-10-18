package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * A malformed RDC row fails with an {@link IOException}, as {@link RleCompressor} does for a
 * malformed RLE row, never with an unchecked array index exception: the readers report an
 * {@code IOException} as an unreadable file.
 */
class RdcCompressorMalformedTest
{

    private final Compressor compressor = new RdcCompressor();

    @Test
    void truncatedControlWord()
    {
        // A control word is two bytes; the row ends after one.
        IOException e = assertThrows(IOException.class, () -> compressor.decompressRow(4, new byte[]
        {
                0x00
        }));
        assertInstanceOf(ArrayIndexOutOfBoundsException.class, e.getCause());
    }


    @Test
    void backReferenceBeforeTheStartOfTheRow()
    {
        // Control bit 1 = command; 0x30 = short pattern (cmd 3), offset 0 + 3 + (0x00 << 4) = 3,
        // but nothing has been written yet.
        assertThrows(IOException.class, () -> compressor.decompressRow(8, new byte[]
        {
                (byte) 0x80, 0x00, 0x30, 0x00
        }));
    }


    @Test
    void runLongerThanTheRow()
    {
        // Short RLE (cmd 0) of 0x0F + 3 = 18 bytes into a 4-byte row.
        assertThrows(IOException.class, () -> compressor.decompressRow(4, new byte[]
        {
                (byte) 0x80, 0x00, 0x0F, 0x41
        }));
    }


    @Test
    void literalPastTheEndOfTheRow()
    {
        // Control bits 0 = literals; three literals into a 2-byte row.
        assertThrows(IOException.class, () -> compressor.decompressRow(2, new byte[]
        {
                0x00, 0x00, 0x41, 0x42, 0x43
        }));
    }
}

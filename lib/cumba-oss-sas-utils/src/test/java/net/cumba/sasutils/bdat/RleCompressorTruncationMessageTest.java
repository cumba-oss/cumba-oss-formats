package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * A literal or copy command that runs past its row, or past the row it decodes into, is refused
 * with an {@link IOException} naming the position, the control byte and both counts exactly (Pitest
 * PF-formats round 2: a bound off by one or two reached {@code System.arraycopy} and failed with an
 * unchecked index error instead).
 */
class RleCompressorTruncationMessageTest
{

    private final RleCompressor compressor = new RleCompressor();

    private String refusal(int aResultLength, byte[] aRow)
    {
        return assertThrows(IOException.class, () -> compressor.decompressRow(aResultLength, aRow))
                .getMessage();
    }


    /** 0x00 0x00: a literal of 0 + 64 bytes, of which the row holds 3. */
    @Test
    void aLiteralPastTheEndOfTheRow()
    {
        assertEquals("Truncated RLE literal at position 0: control byte 0x0 needs 64 source bytes"
                + " but only 3 remain", refusal(64, new byte[]
        {
                0x00, 0x00, 1, 2, 3
        }));
    }


    /**
     * A one-byte copy (0x80 'X'), then the same literal, whole in the row, into a row of 10 bytes
     * of which the copy took one.
     */
    @Test
    void aLiteralPastTheEndOfTheResult()
    {
        byte[] row = Arrays.copyOf(new byte[]
        {
                (byte) 0x80, 'X', 0x00, 0x00
        }, 4 + 64);
        assertEquals("Truncated RLE literal at position 2: control byte 0x0 needs 64 result bytes"
                + " but only 9 remain", refusal(10, row));
    }


    /** 0x82: a copy of 2 + 1 bytes, of which the row holds 2: one byte short. */
    @Test
    void aCopyOneBytePastTheEndOfTheRow()
    {
        assertEquals("Truncated RLE copy at position 0: control byte 0x82 needs 3 source bytes but"
                + " only 2 remain", refusal(3, new byte[]
        {
                (byte) 0x82, 1, 2
        }));
    }
}

package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import net.cumba.sasutils.TextDecodingException.Truncation;
import org.junit.jupiter.api.Test;

/**
 * The truncation finding of {@link StrictText#decode}: only a VALID unfinished multi-byte character
 * at the end of the text counts (owner ruling XU-Q8). A byte that cannot start or continue a
 * character, or one the charset cannot map, is no cut character wherever it sits, so it gets no
 * "probably truncated" hint (XPT review MED-1).
 */
class StrictTextTest
{

    private static TextDecodingException failing(Charset aCharset, int... aBytes)
    {
        byte[] bytes = new byte[aBytes.length];
        for (int i = 0; i < aBytes.length; i++)
        {
            bytes[i] = (byte) aBytes[i];
        }
        return assertThrows(TextDecodingException.class,
                () -> StrictText.decode(bytes, 0, bytes.length, aCharset));
    }


    @Test
    void aLeadAndAContinuationByteCutAtTheEndAreACutCharacter()
    {
        // "A" + the first two bytes of U+2026 (E2 80 A6)
        TextDecodingException e = failing(StandardCharsets.UTF_8, 0x41, 0xE2, 0x80);

        assertEquals(Truncation.CUT, e.getTruncation());
        assertTrue(e.isAtEnd());
        assertEquals("E2 80", e.getHexBytes());
        assertEquals(1, e.getByteOffset());
        assertEquals("bytes E2 80 at byte 2 cannot be decoded with charset UTF-8", e.getMessage());
        assertTrue(StrictText.truncationHint(e).contains("probably truncated"),
                StrictText.truncationHint(e));
    }


    @Test
    void aContinuationByteAtTheEndIsNoTruncation()
    {
        // 92 cannot start a UTF-8 character: windows-1252 text, not a cut one
        TextDecodingException e = failing(StandardCharsets.UTF_8, 0x4F, 0x92);

        assertEquals(Truncation.NONE, e.getTruncation());
        assertFalse(e.isAtEnd());
        assertEquals("", StrictText.truncationHint(e));
    }


    @Test
    void aHighByteInUsAsciiIsNoTruncation()
    {
        TextDecodingException e = failing(StandardCharsets.US_ASCII, 0x41, 0xE9);

        assertEquals(Truncation.NONE, e.getTruncation());
        assertEquals("E9", e.getHexBytes());
    }


    @Test
    void anUnmappableByteAtTheEndIsNoTruncation()
    {
        // 81 is unassigned in windows-1252: unmappable, never malformed
        TextDecodingException e = failing(Charset.forName("windows-1252"), 0x41, 0x81);

        assertEquals(Truncation.NONE, e.getTruncation());
    }


    @Test
    void aLoneLeadByteAtTheEndMayBeTruncationOrTheWrongCharset()
    {
        // windows-1252 "Café" read as UTF-8 ends with E9, a UTF-8 lead byte
        TextDecodingException e = failing(StandardCharsets.UTF_8, 0x43, 0x61, 0x66, 0xE9);

        assertEquals(Truncation.LEAD_BYTE, e.getTruncation());
        assertFalse(e.isAtEnd(), "no \"probably truncated\" for a lone lead byte");
        String hint = StrictText.truncationHint(e);
        assertTrue(hint.contains("may have been truncated") && hint.contains("charset is wrong"),
                hint);
    }


    @Test
    void anUnfinishedCharacterInTheMiddleIsNoTruncation()
    {
        TextDecodingException e = failing(StandardCharsets.UTF_8, 0x41, 0xE2, 0x80, 0x20);

        assertEquals(Truncation.NONE, e.getTruncation());
    }


    @Test
    void theFindingIsRelativeToTheDecodedSlice()
    {
        // the slice [1, 4) ends inside E2 80; the byte after the slice does not count
        byte[] bytes =
        {
                0x20, 0x41, (byte) 0xE2, (byte) 0x80, (byte) 0xA6
        };
        TextDecodingException e = assertThrows(TextDecodingException.class,
                () -> StrictText.decode(bytes, 1, 3, StandardCharsets.UTF_8));

        assertEquals(Truncation.CUT, e.getTruncation());
        assertEquals(1, e.getByteOffset());
    }
}

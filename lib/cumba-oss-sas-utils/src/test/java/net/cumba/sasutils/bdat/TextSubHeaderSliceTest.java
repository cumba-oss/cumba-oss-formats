package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * {@link TextSubHeader#holdsSlice(int, int)} at its three bounds (FR-D14 AM-D5): the stored offset
 * counts the 2-byte length field, so offset 2 is the text's first byte; a slice may be empty and
 * may end exactly at the text's end (Pitest PF-formats round 2).
 */
class TextSubHeaderSliceTest
{

    private final TextSubHeader text = new TextSubHeader("ABCDE");

    @Test
    void theLengthFieldIsTwoBytes()
    {
        assertEquals(2, TextSubHeader.STRUCT.byteCount());
    }


    @Test
    void aSliceFromTheFirstTextByteIsHeld()
    {
        assertTrue(text.holdsSlice(2, 1));
        assertFalse(text.holdsSlice(1, 1), "offset 1 starts inside the length field");
    }


    @Test
    void aSliceEndingAtTheTextEndIsHeld()
    {
        assertTrue(text.holdsSlice(2, 5));
        assertTrue(text.holdsSlice(6, 1));
        assertFalse(text.holdsSlice(2, 6), "one byte past the end");
        assertFalse(text.holdsSlice(7, 1), "starts at the end");
    }


    @Test
    void anEmptySliceIsHeldANegativeOneIsNot()
    {
        assertTrue(text.holdsSlice(4, 0));
        assertTrue(text.holdsSlice(7, 0), "the empty slice at the end");
        assertFalse(text.holdsSlice(4, -1));
    }
}

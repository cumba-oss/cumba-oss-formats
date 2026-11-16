package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * {@link StrictText#decode} sizes its output for the charset's most chars per byte: GB18030's
 * decoder declares 2, and a slice of ASCII text in it decodes whole (Pitest PF-formats round 2: an
 * output buffer sized by bytes / 2 cut the text short without any error).
 */
class StrictTextWideCharsetTest
{

    @Test
    void anAsciiSliceDecodesWholeInGb18030() throws TextDecodingException
    {
        Charset gb18030 = Charset.forName("GB18030");
        assertEquals(2.0f, gb18030.newDecoder().maxCharsPerByte());
        byte[] bytes = "xxABCDEFGHxx".getBytes(StandardCharsets.US_ASCII);

        assertEquals("ABCDEFGH", StrictText.decode(bytes, 2, 8, gb18030));
    }
}

/*
 * Added by P300 as part of this module, which is derived from theshoeshiner/sas-utils
 * (https://github.com/theshoeshiner/sas-utils), licensed under the Apache License, Version 2.0.
 * This file has no upstream counterpart. See this module's README.md for the full attribution
 * notice.
 */
package net.cumba.sasutils;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.util.Locale;

/**
 * Decodes metadata text of a SAS file strictly: bytes the charset cannot decode (malformed or
 * unmappable input) are reported as a {@link TextDecodingException}, never replaced by U+FFFD. A
 * byte sequence cut off at the end of the text is malformed like any other (owner ruling XU-Q8).
 * Used for the XPT labels ({@code ParserXpt}) and the SAS7BDAT metadata strings
 * ({@code DatasetBdat}); the character VALUES are decoded by the datatable provider.
 */
public final class StrictText
{

    /** The most bytes a message quotes in hex. */
    public static final int MAX_QUOTED_BYTES = 8;

    private StrictText()
    {
    }


    /**
     * Decodes {@code aLength} bytes from {@code aOffset} with {@code aCharset}, strictly.
     *
     * @param aBytes
     *            the bytes
     * @param aOffset
     *            the first byte
     * @param aLength
     *            the number of bytes
     * @param aCharset
     *            the charset
     * @return the text
     * @throws TextDecodingException
     *             if the bytes do not decode; it names the offset (relative to {@code aOffset}),
     *             the bytes and the charset
     */
    public static String decode(byte[] aBytes, int aOffset, int aLength, Charset aCharset)
        throws TextDecodingException
    {
        CharsetDecoder decoder = aCharset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer in = ByteBuffer.wrap(aBytes, aOffset, aLength);
        CharBuffer out = CharBuffer
                .allocate((int) Math.ceil(aLength * (double) decoder.maxCharsPerByte()) + 1);
        CoderResult result = decoder.decode(in, out, true);
        if (!result.isError())
        {
            result = decoder.flush(out);
        }
        if (result.isError())
        {
            int at = in.position();
            int end = aOffset + aLength;
            throw new TextDecodingException(at - aOffset,
                    hex(aBytes, at, Math.min(result.length(), end - at)),
                    at + result.length() >= end, aCharset);
        }
        out.flip();
        return out.toString();
    }


    /**
     * Up to {@value #MAX_QUOTED_BYTES} bytes from {@code aFrom} (at least one) as upper-case hex
     * pairs separated by a space.
     *
     * @param aBytes
     *            the bytes
     * @param aFrom
     *            the first byte to quote
     * @param aLength
     *            how many bytes to quote
     * @return the hex text, for example {@code "E2 80"}
     */
    public static String hex(byte[] aBytes, int aFrom, int aLength)
    {
        int end = Math.min(aBytes.length, aFrom + Math.min(Math.max(aLength, 1), MAX_QUOTED_BYTES));
        StringBuilder b = new StringBuilder();
        for (int i = aFrom; i < end; i++)
        {
            if (b.length() > 0)
            {
                b.append(' ');
            }
            b.append(String.format(Locale.ROOT, "%02X", aBytes[i] & 0xFF));
        }
        return b.toString();
    }
}

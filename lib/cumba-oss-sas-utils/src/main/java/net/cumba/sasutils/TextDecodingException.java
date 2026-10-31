/*
 * Added by P300 as part of this module, which is derived from theshoeshiner/sas-utils
 * (https://github.com/theshoeshiner/sas-utils), licensed under the Apache License, Version 2.0.
 * This file has no upstream counterpart. See this module's README.md for the full attribution
 * notice.
 */
package net.cumba.sasutils;

import java.io.IOException;
import java.nio.charset.Charset;

/**
 * Signals that SAS metadata text cannot be decoded with the charset it is read with
 * ({@link StrictText}). It carries the offset of the first undecodable byte, those bytes in hex,
 * whether they run to the end of the text, and the charset, so a caller can name the field, the
 * charset and the remedy. It is an {@link IOException}: a file whose text does not decode cannot be
 * read (owner ruling XU-Q1, 2026-10-29).
 */
public class TextDecodingException extends IOException
{

    private static final long serialVersionUID = 1L;

    private final int byteOffset;

    private final String hexBytes;

    private final boolean atEnd;

    private final String charsetName;

    /**
     * Creates the exception for undecodable bytes.
     *
     * @param aByteOffset
     *            the 0-based offset of the first undecodable byte within the text
     * @param aHexBytes
     *            the undecodable bytes in hex
     * @param aAtEnd
     *            whether the undecodable bytes run to the end of the text
     * @param aCharset
     *            the charset that cannot decode them
     */
    public TextDecodingException(int aByteOffset, String aHexBytes, boolean aAtEnd,
            Charset aCharset)
    {
        this("bytes " + aHexBytes + " at byte " + (aByteOffset + 1) + " cannot be decoded with"
                + " charset " + aCharset.name(), aByteOffset, aHexBytes, aAtEnd, aCharset);
    }


    /**
     * Creates the exception with a message of the caller's, naming where the text was read.
     *
     * @param aMessage
     *            the message
     * @param aByteOffset
     *            the 0-based offset of the first undecodable byte within the text
     * @param aHexBytes
     *            the undecodable bytes in hex
     * @param aAtEnd
     *            whether the undecodable bytes run to the end of the text
     * @param aCharset
     *            the charset that cannot decode them
     */
    public TextDecodingException(String aMessage, int aByteOffset, String aHexBytes, boolean aAtEnd,
            Charset aCharset)
    {
        super(aMessage);
        this.byteOffset = aByteOffset;
        this.hexBytes = aHexBytes;
        this.atEnd = aAtEnd;
        this.charsetName = aCharset.name();
    }


    /**
     * Returns the 0-based offset of the first undecodable byte within the text.
     *
     * @return the offset
     */
    public int getByteOffset()
    {
        return byteOffset;
    }


    /**
     * Returns the undecodable bytes as upper-case hex pairs (at most
     * {@value StrictText#MAX_QUOTED_BYTES}).
     *
     * @return the hex text, for example {@code "E2 80"}
     */
    public String getHexBytes()
    {
        return hexBytes;
    }


    /**
     * Tells whether the undecodable bytes run to the end of the text: a multi-byte character cut
     * off there, most likely by a writer that truncated the value by bytes.
     *
     * @return {@code true} if they reach the end
     */
    public boolean isAtEnd()
    {
        return atEnd;
    }


    /**
     * Returns the name of the charset that cannot decode the bytes.
     *
     * @return the charset name
     */
    public String getCharsetName()
    {
        return charsetName;
    }
}

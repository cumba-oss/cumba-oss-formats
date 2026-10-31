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
 * whether the text ends inside an unfinished multi-byte character ({@link Truncation}), and the
 * charset, so a caller can name the field, the charset and the remedy. It is an
 * {@link IOException}: a file whose text does not decode cannot be read (owner ruling XU-Q1,
 * 2026-10-29).
 */
public class TextDecodingException extends IOException
{

    private static final long serialVersionUID = 1L;

    private final int byteOffset;

    private final String hexBytes;

    private final Truncation truncation;

    private final String charsetName;

    /**
     * Creates the exception for undecodable bytes.
     *
     * @param aByteOffset
     *            the 0-based offset of the first undecodable byte within the text
     * @param aHexBytes
     *            the undecodable bytes in hex
     * @param aTruncation
     *            whether, and how plainly, the text ends inside an unfinished multi-byte character
     * @param aCharset
     *            the charset that cannot decode them
     */
    public TextDecodingException(int aByteOffset, String aHexBytes, Truncation aTruncation,
            Charset aCharset)
    {
        this("bytes " + aHexBytes + " at byte " + (aByteOffset + 1) + " cannot be decoded with"
                + " charset " + aCharset.name(), aByteOffset, aHexBytes, aTruncation, aCharset);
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
     * @param aTruncation
     *            whether, and how plainly, the text ends inside an unfinished multi-byte character
     * @param aCharset
     *            the charset that cannot decode them
     */
    public TextDecodingException(String aMessage, int aByteOffset, String aHexBytes,
            Truncation aTruncation, Charset aCharset)
    {
        super(aMessage);
        this.byteOffset = aByteOffset;
        this.hexBytes = aHexBytes;
        this.truncation = aTruncation;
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
     * Tells whether the text ends inside a multi-byte character cut after its second byte or later
     * ({@link Truncation#CUT}): most likely a writer truncated the value by bytes. A lone lead byte
     * at the end ({@link Truncation#LEAD_BYTE}) is not counted: it is as likely the wrong charset.
     *
     * @return {@code true} for {@link Truncation#CUT}
     */
    public boolean isAtEnd()
    {
        return truncation == Truncation.CUT;
    }


    /**
     * Tells whether, and how plainly, the text ends inside an unfinished multi-byte character.
     *
     * @return the truncation finding
     */
    public Truncation getTruncation()
    {
        return truncation;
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

    /**
     * Whether undecodable text ends inside an unfinished multi-byte character. Only malformed input
     * can be truncated: bytes the charset cannot map, or a byte that cannot start or continue a
     * character, are never a cut character, wherever they sit.
     */
    public enum Truncation
    {
        /** The bytes are not an unfinished character at the end of the text. */
        NONE,
        /**
         * The text ends with the first byte of a multi-byte character and nothing after it: cut
         * after that byte, or text in another charset (windows-1252 {@code Café} read as UTF-8 ends
         * with {@code E9}, a UTF-8 lead byte).
         */
        LEAD_BYTE,
        /**
         * The text ends with a lead byte and at least one valid continuation byte, short of a whole
         * character: almost surely cut by a writer that truncated the value by bytes.
         */
        CUT
    }
}

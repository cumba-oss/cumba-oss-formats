/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.bdat;

import java.io.IOException;

/**
 * Decompresses rows compressed with Ross Data Compression (RDC), the method SAS names {@code
 * SASYZCR2}: an LZ77-style coder driven by 16-bit control words, with short and long byte runs and
 * back-references. Stateless. Malformed input (a truncated control word or operand, a run or
 * literal past the end of the row, a back-reference before its start) fails with an
 * {@link IOException}, as {@link RleCompressor} does.
 */
public class RdcCompressor implements Compressor
{

    @Override
    public byte[] decompressRow(final int resultLength, final byte[] srcRow) throws IOException
    {
        try
        {
            return decode(resultLength, srcRow);
        }
        catch (ArrayIndexOutOfBoundsException e)
        {
            // Every malformation indexes past one of the two arrays; the readers report an
            // IOException as an unreadable file, an unchecked exception as a crash.
            throw new IOException("Malformed RDC-compressed row (" + srcRow.length
                    + " bytes, expanding to " + resultLength + "): " + e.getMessage(), e);
        }
    }


    private static byte[] decode(final int resultLength, final byte[] srcRow)
    {

        int srcLength = srcRow.length;
        byte[] outRow = new byte[resultLength];
        int srcOffset = 0;
        int outOffset = 0;
        int ctrlBits = 0;
        int ctrlMask = 0;
        while (srcOffset < srcLength)
        {

            ctrlMask >>= 1;
            if (ctrlMask == 0)
            {
                ctrlBits = ((srcRow[srcOffset] & 0xff) << 8) | (srcRow[srcOffset + 1] & 0xff);
                srcOffset += 2;
                ctrlMask = 0x8000;
            }

            // just copy this char if control bit is zero
            if ((ctrlBits & ctrlMask) == 0)
            {
                outRow[outOffset++] = srcRow[srcOffset++];
                continue;
            }

            // undo the compression code
            final int cmd = (srcRow[srcOffset] >> 4) & 0x0F;
            int cnt = srcRow[srcOffset++] & 0x0F;

            switch (cmd)
            {
            case 0 ->
            { // short rle
                cnt += 3;
                for (int i = 0; i < cnt; i++)
                {
                    outRow[outOffset + i] = srcRow[srcOffset];
                }
                srcOffset++;
                outOffset += cnt;
            }
            case 1 ->
            { // long rle
                cnt += (srcRow[srcOffset++] & 0xff) << 4;
                cnt += 19;
                for (int i = 0; i < cnt; i++)
                {
                    outRow[outOffset + i] = srcRow[srcOffset];
                }
                srcOffset++;
                outOffset += cnt;
            }
            case 2 ->
            { // long pattern
                int ofs = cnt + 3;
                ofs += (srcRow[srcOffset++] & 0xff) << 4;
                cnt = srcRow[srcOffset++] & 0xff;
                cnt += 16;
                copyPattern(outRow, outOffset, ofs, cnt);
                outOffset += cnt;
            }
            default ->
            { // short pattern
                int ofs = cnt + 3;
                ofs += (srcRow[srcOffset++] & 0xff) << 4;
                copyPattern(outRow, outOffset, ofs, cmd);
                outOffset += cmd;
            }
            }
        }
        return outRow;
    }


    /**
     * Copies {@code count} bytes from {@code outOffset - ofs} to {@code outOffset} one byte at a
     * time, front to back. RDC (the Ross Data Compression scheme, "SASYZCR2") is an LZ77-family
     * coder: a back-reference whose distance {@code ofs} is smaller than its length is the standard
     * encoding of a repeating multi-byte pattern, and the copy must re-read bytes it has just
     * written. {@code System.arraycopy} explicitly must NOT be used here - for overlapping ranges
     * it behaves as if the source were first copied to a temporary array, so freshly written bytes
     * are never re-read and the overlap decodes to stale zero-fill instead of the repeated pattern.
     */
    private static void copyPattern(byte[] outRow, int outOffset, int ofs, int count)
    {
        for (int i = 0; i < count; i++)
        {
            outRow[outOffset + i] = outRow[outOffset - ofs + i];
        }
    }

}

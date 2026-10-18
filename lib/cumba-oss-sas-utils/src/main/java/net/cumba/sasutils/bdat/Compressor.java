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
 * Decodes one compressed SAS7BDAT row. The implementations are {@link RleCompressor} ({@code
 * SASYZCRL}) and {@link RdcCompressor} ({@code SASYZCR2}); both are stateless.
 */
public interface Compressor
{

    /**
     * Decompresses one row. In both implementations the result starts zero-filled, so bytes the
     * compressed data does not write stay 0.
     *
     * @param resultLength
     *            the uncompressed row length in bytes (the dataset's row length)
     * @param row
     *            the stored bytes of exactly one compressed row
     * @return a new array of {@code resultLength} bytes
     * @throws IOException
     *             if the compressed data cannot be decoded; malformed input can also fail with an
     *             unchecked exception
     */
    byte[] decompressRow(int resultLength, byte[] row) throws IOException;

}

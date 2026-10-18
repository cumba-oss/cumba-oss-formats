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

/**
 * The row compression methods a SAS7BDAT file can name in its compression-method text; each
 * constant's name is the literal string stored in the file. {@code SASYZCRL} is run-length
 * encoding, decoded by {@link RleCompressor}; {@code SASYZCR2} is Ross Data Compression, decoded by
 * {@link RdcCompressor}.
 */
public enum CompressionAlgorithm
{

    SASYZCRL, SASYZCR2;

}

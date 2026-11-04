/*
 * Added by P300 as part of this module, which is derived from theshoeshiner/sas-utils
 * (https://github.com/theshoeshiner/sas-utils), licensed under the Apache License, Version 2.0. See
 * this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.bdat;

import java.io.IOException;
import java.io.InputStream;

/**
 * Opens a SAS7BDAT source again, positioned at its first byte, for the parser's second read of text
 * that SAS stored after the data pages (FR-D14): after {@code PROC DATASETS MODIFY}, SAS 9.4
 * appends an AMD page after the last data page and the changed names, labels and formats point at
 * the text there. The parser reads only those pages from the stream this returns, and closes it.
 *
 * @see ParserBdat#parseDataset(LibraryBdat, java.io.File, InputStream, BdatSourceReopener)
 */
@FunctionalInterface
public interface BdatSourceReopener
{

    /**
     * Opens the source again.
     *
     * @return a new stream over the same bytes, at the first byte; the parser closes it
     * @throws IOException
     *             if the source cannot be opened
     */
    InputStream open() throws IOException;
}

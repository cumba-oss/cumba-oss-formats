/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils;

import java.io.File;
import java.io.IOException;

/**
 * Reads the metadata of a SAS file into a {@link Library}; there is one implementation per file
 * format (XPT, SAS7BDAT).
 */
public interface Parser
{

    /**
     * Reads the metadata of {@code file} - its header, datasets and variables - into a library. The
     * observations are not loaded; they are streamed on demand through
     * {@link Dataset#streamObservations()}.
     *
     * @param file
     *            the SAS file to read (the SAS7BDAT implementation also accepts a directory of
     *            {@code .sas7bdat} files)
     * @return the library holding the datasets found
     * @throws IOException
     *             if the file cannot be read
     */
    Library parseLibrary(File file) throws IOException;

}

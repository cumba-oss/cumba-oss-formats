/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.xpt;

public final class XptConstants
{

    private XptConstants()
    {
        throw new UnsupportedOperationException("utility class");
    }

    public static final String HEADER_TAG = "HEADER RECORD*******";

    public static final String SPACES_24 = "                        ";

    public static final String SPACES_16 = "                ";

}

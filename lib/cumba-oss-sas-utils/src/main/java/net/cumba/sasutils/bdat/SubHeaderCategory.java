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

import org.jspecify.annotations.Nullable;

/**
 * The category byte of a SAS7BDAT subheader pointer: {@code A} (0) for the row size, column size,
 * subheader count and format and label subheaders of an uncompressed file; {@code B} (1) for the
 * column text, names, attributes and list subheaders, and for every subheader of a compressed file,
 * rows included. The parser recognises the row subheaders of a compressed file by category {@code
 * B} and an unknown signature.
 */
public enum SubHeaderCategory
{

    A(0), // Row Size, Column Size, Subheader Counts, Column Format and Label, in Uncompressed file

    B(1); // Column Text, Column Names, Column Attributes, Column List in uncompressed and ALL
          // subheaders in compressed file

    private final int id;

    SubHeaderCategory(int id)
    {
        this.id = id;
    }


    /**
     * Looks up the constant for a stored category byte.
     *
     * @param id
     *            the category byte from the subheader pointer; must not be {@code null}
     * @return the matching constant, or {@code null} for an unknown category
     */
    public static @Nullable SubHeaderCategory fromId(Integer id)
    {
        for (SubHeaderCategory s : values())
        {
            if (id.equals(s.id))
            {
                return s;
            }
        }
        return null;
    }

}

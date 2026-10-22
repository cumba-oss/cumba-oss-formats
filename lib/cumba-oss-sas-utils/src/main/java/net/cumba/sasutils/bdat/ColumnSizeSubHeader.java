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
 * The SAS7BDAT column size subheader (signature {@link SubHeaderSignature#COLUMN_SIZE}), which
 * records the number of columns: a 4-byte integer in a 32-bit file
 * ({@link net.cumba.sasutils.bdat.x32.ColumnSizeSubHeader32}), an 8-byte one in a 64-bit file
 * ({@link net.cumba.sasutils.bdat.x64.ColumnSizeSubHeader64}). It is the column count the reader
 * uses; {@link ParserBdat} rejects a file that does not describe a name, an attributes entry and a
 * format and label subheader for each of these columns.
 */
public abstract class ColumnSizeSubHeader extends SubHeader
{

    /**
     * The number of columns this subheader records.
     *
     * @return the column count
     */
    public abstract Long getNumColumns();


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("ColumnSizeSubHeader [getNumColumns()=");
        builder.append(getNumColumns());
        builder.append("]");
        return builder.toString();
    }

}

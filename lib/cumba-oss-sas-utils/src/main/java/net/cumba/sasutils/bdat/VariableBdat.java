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

import net.cumba.sasutils.Variable;
import net.cumba.sasutils.VariableType;
import org.jspecify.annotations.Nullable;

/**
 * A column of a SAS7BDAT dataset, assembled from its three metadata entries: the column name entry,
 * the column attributes entry and the format and label subheader.
 */
public class VariableBdat extends Variable
{

    protected FormatAndLabelSubHeader formatAndLabel;

    protected ColumnName columnName;

    protected ColumnAttributes attributes;

    /**
     * Creates a column from its metadata entries.
     *
     * @param formatAndLabel
     *            the column's format and label subheader
     * @param columnName
     *            the column's entry in the column names subheader
     * @param atts
     *            the column's entry in the column attributes subheader
     */
    public VariableBdat(FormatAndLabelSubHeader formatAndLabel, ColumnName columnName,
            ColumnAttributes atts)
    {
        super();
        this.formatAndLabel = formatAndLabel;
        this.columnName = columnName;
        this.attributes = atts;
    }


    /**
     * The byte offset of this column's value from the start of an uncompressed row.
     *
     * @return the 0-based offset in bytes
     */
    public Long getOffset()
    {
        return attributes.getOffset();
    }


    @Override
    public @Nullable String getName()
    {
        return columnName.getName();
    }


    /**
     * The column's width in bytes, as the column attributes entry records it.
     *
     * @return the width in bytes
     */
    public Integer getLength()
    {
        return attributes.width;
    }


    @Override
    public VariableType getType()
    {
        return attributes.getVariableType();
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("VariableBdat [formatAndLabel=");
        builder.append(formatAndLabel);
        builder.append(", columnName=");
        builder.append(columnName);
        builder.append(", attributes=");
        builder.append(attributes);
        builder.append("]");
        return builder.toString();
    }


    /**
     * The format and label subheader that describes this column.
     *
     * @return the format and label subheader
     */
    public FormatAndLabelSubHeader getFormatAndLabelSubHeader()
    {
        return formatAndLabel;
    }


    @Override
    public @Nullable String getLabel()
    {
        return formatAndLabel.getLabel();
    }


    /**
     * Retrieve the sort order attribute of the variable.<br/>
     * <ul>
     * <li>{@code = 0} means not sorted
     * <li>{@code > 0} means sorted in ascending direction.
     * <li>{@code < 0} means sorted in descending direction.
     * </ul>
     * The {@code abs(value)} is the 1 based index of the variable in sorting order. 1 means first
     * (primary sort order), 2 means second (secondary sort order) and on.
     *
     * @return a number that describes the sort attribute of the variable.
     */
    public int getSortOrder()
    {
        Byte sov = columnName.getSortOrder();
        if (sov == null)
        {
            // not set (define as not sorted)
            return 0;
        }
        byte so = sov;

        if (so == 0)
        {
            // not sorted
            return 0;
        }

        if ((so & 0x80) != 0)
        {
            // descending direction
            so = (byte) (-1 * (so & 0x7F));
        }
        return so;
    }


    /**
     * Returns true if this variable is part of the dataset's sort key.
     */
    public boolean isSortKey()
    {
        return getSortOrder() != 0;
    }

}

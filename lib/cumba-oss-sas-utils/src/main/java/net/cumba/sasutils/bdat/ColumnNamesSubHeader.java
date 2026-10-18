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

import java.util.ArrayList;
import java.util.List;

import org.thshsh.struct.Struct;
import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

// remainingLength is a @StructToken populated by the deserialiser; columnNames is built lazily;
// neither is initialised in the constructor — hence the Init suppression.
/**
 * The SAS7BDAT column names subheader (signature {@link SubHeaderSignature#COLUMN_NAME}): a short
 * header, read through {@link #STRUCT}, followed by one {@link ColumnName} entry per column, which
 * the parser appends to {@link #getColumnNames()}.
 */
@SuppressWarnings("NullAway.Init")
public class ColumnNamesSubHeader extends SubHeader
{

    public static final Struct<ColumnNamesSubHeader> STRUCT = Struct
            .create(ColumnNamesSubHeader.class);

    @StructToken(order = 0)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Short, constant = "0", validate = false),
            @StructToken(type = TokenType.Short, constant = "0", validate = false),
            @StructToken(type = TokenType.Short, constant = "0", validate = false)
    })
    public Short remainingLength;

    protected List<ColumnName> columnNames;

    public List<ColumnName> getColumnNames()
    {
        if (columnNames == null)
        {
            columnNames = new ArrayList<>();
        }
        return columnNames;
    }


    public void setColumnNames(List<ColumnName> columnNames)
    {
        this.columnNames = columnNames;
    }


    /**
     * The number of {@link ColumnName} entries in this subheader, derived from the subheader
     * pointer's length: the pointer length minus this header, the signature and a further 12 bytes
     * (64-bit) or 8 bytes (32-bit), divided by the 8-byte entry size. Needs the pointer and the
     * dataset to have been set ({@code setPointer}, {@code setDataset}).
     *
     * @return the entry count
     */
    @SuppressWarnings("PMD.UselessParentheses")
    public int getNumColumnNames()
    {
        long size = pointer.getLength()
                - ((STRUCT.byteCount() + dataset.header1.getIntegerTokenType().size())
                        + (dataset.get64Bit() ? 12 : 8));
        return (int) size / ColumnName.STRUCT.byteCount();
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("ColumnNamesSubHeader [remainingLength=");
        builder.append(remainingLength);
        builder.append(", columnNames=");
        builder.append(columnNames);
        builder.append("]");
        return builder.toString();
    }

}

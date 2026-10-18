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

// remainingLength is a @StructToken populated by the deserialiser; columnAttributes is built
// lazily; neither is initialised in the constructor — hence the Init suppression.
/**
 * The SAS7BDAT column attributes subheader (signature
 * {@link SubHeaderSignature#COLUMN_ATTRIBUTES}): a short header, read through {@link #STRUCT},
 * followed by one {@link ColumnAttributes} entry per column, which the parser appends to
 * {@link #getColumnAttributes()}.
 */
@SuppressWarnings("NullAway.Init")
public class ColumnAttributesSubHeader extends SubHeader
{

    public static final Struct<ColumnAttributesSubHeader> STRUCT = Struct
            .create(ColumnAttributesSubHeader.class);

    @StructToken(order = 0)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Short, constant = "0", validate = false),
            @StructToken(type = TokenType.Short, constant = "0", validate = false),
            @StructToken(type = TokenType.Short, constant = "0", validate = false)
    })
    public Short remainingLength;

    protected List<ColumnAttributes> columnAttributes;

    public List<ColumnAttributes> getColumnAttributes()
    {
        if (columnAttributes == null)
        {
            columnAttributes = new ArrayList<>();
        }
        return columnAttributes;
    }


    public void setColumnAttributes(List<ColumnAttributes> columnNames)
    {
        this.columnAttributes = columnNames;
    }


    /**
     * The number of {@link ColumnAttributes} entries in this subheader, derived from the subheader
     * pointer's length: the pointer length minus this header, the signature and a further 12 bytes
     * (64-bit) or 8 bytes (32-bit), divided by the layout's entry size (16 or 12 bytes). Needs the
     * pointer and the dataset to have been set ({@code setPointer}, {@code setDataset}).
     *
     * @return the entry count
     */
    @SuppressWarnings("PMD.UselessParentheses")
    public int getNumColumnAttributes()
    {
        long size = pointer.getLength()
                - ((STRUCT.byteCount() + dataset.header1.getIntegerTokenType().size())
                        + (dataset.get64Bit() ? 12 : 8));
        // The divisor must be the width-specific entry size (12 bytes on 32-bit files, 16 on
        // 64-bit), not the base ColumnAttributes.STRUCT size. With the base size this method
        // over-counted by 1.5x/2x on every real file, which is why it was left dead and
        // processColumnAttributesSubHeader carried its own remainingLength-based formula
        // (F-sas-07). Measured with the corrected divisor: this formula and
        // (remainingLength - 8) / entrySize agree on all 30 available SAS-written fixtures.
        return (int) size / dataset.getStruct(net.cumba.sasutils.bdat.x32.ColumnAttributes32.class,
                net.cumba.sasutils.bdat.x64.ColumnAttributes64.class).byteCount();
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("ColumnAttributesSubHeader [remainingLength=");
        builder.append(remainingLength);
        builder.append(", columnAttributes=");
        builder.append(columnAttributes);
        builder.append("]");
        return builder.toString();
    }

}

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

import net.cumba.sasutils.VariableType;
import org.thshsh.struct.Struct;
import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * One entry of the SAS7BDAT column attributes subheader: where a column's value lies in an
 * uncompressed row, how many bytes it occupies, and whether it is numeric or character. The offset
 * field differs in width between the layouts, so an entry is 12 bytes in a 32-bit file
 * ({@link net.cumba.sasutils.bdat.x32.ColumnAttributes32}) and 16 bytes in a 64-bit file
 * ({@link net.cumba.sasutils.bdat.x64.ColumnAttributes64}). The fields are filled by the struct
 * deserialiser.
 */
@SuppressWarnings("NullAway.Init")
public abstract class ColumnAttributes
{

    public static final Struct<ColumnAttributes> STRUCT = Struct.create(ColumnAttributes.class);

    @StructToken(order = 1)
    public Integer width;

    @StructToken(order = 3)
    public Short nameLengthId;

    @StructToken(order = 4)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Byte, constant = "0", validate = false)
    })
    public Byte variableTypeId;

    public void setVariableTypeId(Byte variableType)
    {
        this.variableTypeId = variableType;
    }


    /**
     * Maps the stored type id to a variable type: 1 is numeric, 2 is character.
     *
     * @return the column's type
     * @throws IllegalArgumentException
     *             if the stored id is neither 1 nor 2
     */
    public VariableType getVariableType()
    {
        int index = variableTypeId - 1;
        VariableType[] values = VariableType.values();
        if (index < 0 || index >= values.length)
        {
            throw new IllegalArgumentException("Invalid variable type id: " + variableTypeId);
        }
        return values[index];
    }


    /**
     * The byte offset of this column's value from the start of an uncompressed row.
     *
     * @return the 0-based offset in bytes
     */
    public abstract Long getOffset();


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("ColumnAttributes [offset=");
        builder.append(getOffset());
        builder.append(", width=");
        builder.append(width);
        builder.append(", nameLengthId=");
        builder.append(nameLengthId);
        builder.append(", variableTypeId=");
        builder.append(variableTypeId);
        builder.append("]");
        return builder.toString();
    }

}

/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.bdat.x32;

import net.cumba.sasutils.bdat.ColumnAttributes;
import org.thshsh.struct.StructToken;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * The 32-bit layout of a column attributes entry: the column's offset in the row is a 4-byte
 * integer, for 12 bytes per entry.
 */
@SuppressWarnings("NullAway.Init")
public class ColumnAttributes32 extends ColumnAttributes
{

    @StructToken(order = 0)
    public Integer offset;

    @Override
    public Long getOffset()
    {
        return offset.longValue();
    }

}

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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.cumba.sasutils.bdat.PageHeader;
import org.thshsh.struct.Struct;
import org.thshsh.struct.StructToken;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * The 32-bit layout of the page header, 24 bytes: the 4-byte sequence number, 8 unknown bytes and
 * the 4-byte deleted-row pointer, then the common page type, block count and subheader count
 * fields.
 */
@SuppressWarnings("NullAway.Init")
public class PageHeader32 extends PageHeader
{

    public static final Struct<PageHeader32> STRUCT = Struct.create(PageHeader32.class);

    @StructToken(order = 1, length = 8)
    public byte[] unknown;

    @StructToken(order = 2, length = 4)
    public byte[] deletedPointer;

    /**
     * The deleted pointer is the 4-byte int at page offset 12 (after the 4-byte page sequence and
     * the 8 bytes of {@link #unknown}), read from its own field {@link #deletedPointer}.
     */
    @Override
    public long getDeletedPointer(ByteOrder byteOrder)
    {
        return ByteBuffer.wrap(deletedPointer, 0, 4).order(byteOrder).getInt();
    }

}

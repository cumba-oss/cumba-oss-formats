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

import org.thshsh.struct.Struct;
import org.thshsh.struct.StructEntity;
import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenPrefix;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * The first block of the SAS7BDAT file header: the 32-byte magic number (validated), two alignment
 * bytes and the endianness flag. The alignment bytes set the layout: byte 32 equal to {@code '3'}
 * marks a 64-bit file, byte 35 equal to {@code '3'} puts 4 bytes of padding between the second and
 * the third header block.
 */
@SuppressWarnings("NullAway.Init")
@StructEntity(trimAndPad = true)
public class Header1
{

    public static final Struct<Header1> STRUCT = Struct.create(Header1.class);

    static final byte ALIGN_CHECKER_VALUE = 51;

    static final int ALIGN_1_DEFAULT = 4;

    static final int ALIGN_2_DEFAULT = 4;

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.Bytes,
                    constant = "000000000000000000000000c2ea8160b31411cfbd92080009c7318c181f1011")
    })
    @StructToken(order = 1)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes, constant = "0000", validate = false)
    })
    public Byte align1;

    @StructToken(order = 3)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes, constant = "00", validate = false)
    })
    public Byte align2;

    @StructToken(order = 5)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes, constant = "00", validate = false)
    })
    public Boolean littleEndian;

    public Byte getAlign1()
    {
        return align1;
    }


    public void setAlign1(Byte align1)
    {
        this.align1 = align1;
    }


    public Byte getAlign2()
    {
        return align2;
    }


    public void setAlign2(Byte align2)
    {
        this.align2 = align2;
    }


    public Boolean getLittleEndian()
    {
        return littleEndian;
    }


    public void setLittleEndian(Boolean littleEndian)
    {
        this.littleEndian = littleEndian;
    }


    /**
     * The file's byte order.
     *
     * @return {@code Little} when the endianness flag is set, {@code Big} otherwise
     */
    public org.thshsh.struct.ByteOrder getByteOrder()
    {
        return littleEndian ? org.thshsh.struct.ByteOrder.Little : org.thshsh.struct.ByteOrder.Big;
    }


    /**
     * Whether the file uses the 64-bit layout: the alignment byte at offset 32 is {@code '3'}.
     *
     * @return true for a 64-bit file
     */
    public Boolean get64Bit()
    {
        return align1 == ALIGN_CHECKER_VALUE;
    }


    /**
     * The width of the file's integer fields and subheader signatures.
     *
     * @return 8 bytes in a 64-bit file, 4 otherwise
     */
    public Integer getIntegerLength()
    {
        return get64Bit() ? 8 : 4;
    }


    /**
     * The padding the parser skips between the second header block and {@link Header3}: 4 bytes
     * when the alignment byte at offset 35 is {@code '3'}.
     *
     * @return 4 or 0
     */
    public int getHeader1Padding()
    {
        return (align2 == ALIGN_CHECKER_VALUE) ? ALIGN_1_DEFAULT : 0;
    }


    /**
     * The extra alignment of the 64-bit layout: 4 bytes when the alignment byte at offset 32 is
     * {@code '3'}. {@link ParserBdat} does not use this value.
     *
     * @return 4 or 0
     */
    public int getHeader2Padding()
    {
        return (align1 == ALIGN_CHECKER_VALUE) ? ALIGN_2_DEFAULT : 0;
    }


    /**
     * The size of one entry of a page's subheader pointer table.
     *
     * @return 24 bytes in a 64-bit file, 12 otherwise
     */
    public int getSubHeaderPointerLength()
    {
        return get64Bit() ? 24 : 12;
    }


    /**
     * The struct token type of the file's integer fields; the parser reads subheader signatures
     * with it.
     *
     * @return {@code Long} in a 64-bit file, {@code Integer} otherwise
     */
    public TokenType getIntegerTokenType()
    {
        return get64Bit() ? TokenType.Long : TokenType.Integer;
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("Header1 [align1=");
        builder.append(align1);
        builder.append(", align2=");
        builder.append(align2);
        builder.append(", littleEndian=");
        builder.append(littleEndian);

        builder.append(", 64Bit=");
        builder.append(get64Bit());
        builder.append(", getHeader1Padding=");
        builder.append(getHeader1Padding());
        builder.append(", getHeader2Padding=");
        builder.append(getHeader2Padding());
        builder.append("]");
        return builder.toString();
    }

}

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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.VariableType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.thshsh.struct.Struct;
import org.thshsh.struct.TokenType;

/**
 * This class is used so that we can stream Observations into memory and not have to read them all
 * at once.
 * <p>
 * {@link Iterator} methods cannot throw a checked exception, so {@link #hasNext()}, {@link #next()}
 * and {@link #nextNative()} report an unreadable or malformed observation (a truncated file, an
 * impossible numeric value - both an {@link XptFormatException}) as an
 * {@link IllegalStateException} whose cause is the {@link IOException}; a caller that declares
 * {@code IOException} unwraps it.
 *
 * @author daniel.watson
 *
 */
public class ObservationIteratorXpt implements Iterator<Observation>
{

    static final Logger LOGGER = LoggerFactory.getLogger(ObservationIteratorXpt.class);

    public static final byte SENTINEL = ' ';

    public static final char NO_VALUE = '.';

    // IBM numeric values are big endian unsigned longs
    public static final Struct<?> IBM = Struct.create(">Q");

    protected int observationSize;

    protected byte[] buffer;

    protected ObservationFrameReaderXpt frames;

    protected DatasetXpt member;

    protected Struct<?> struct;

    protected @Nullable Boolean hasNext = null;

    protected Boolean needToRead = true;

    /**
     * Creates an iterator over the observations of member {@code m}. The observation record layout
     * is derived from the member's variables (numeric values as raw bytes, character values as
     * text), so they must already be parsed. The iterator does not close {@code in}.
     *
     * @param m
     *            the member whose observations are read
     * @param aCharset
     *            the charset of the character values; XPT records none, so it is the caller's
     *            choice (normally the {@link LibraryXpt#getTextCharset() library's}). Bytes it
     *            cannot decode become U+FFFD: this iterator is no provider path, the datatable
     *            provider decodes strictly
     * @param in
     *            a stream over the whole XPT file, positioned at its first byte; the iterator skips
     *            to the member's observation start byte
     * @throws IllegalStateException
     *             if the member has a {@link DatasetXpt#getDefect() defect} (the cause is the
     *             {@link XptFormatException})
     * @throws IllegalArgumentException
     *             wrapping the {@link IOException} if skipping to the observation start fails
     */
    public ObservationIteratorXpt(DatasetXpt m, Charset aCharset, InputStream in)
    {
        try
        {
            m.requireReadable();
        }
        catch (XptFormatException e)
        {
            throw new IllegalStateException(e);
        }

        this.member = m;

        // observations are stored as a packed struct consisting of either bytes or characters for
        // each variable
        struct = new Struct<>().charset(aCharset);
        for (VariableXpt variable : member.getVariables())
        {
            struct.appendToken(
                    variable.getType() == VariableType.NUMERIC ? TokenType.Bytes : TokenType.String,
                    variable.getLength());
        }
        observationSize = struct.byteCount();

        try
        {
            // The frame reader owns the stream, the pushback, the read buffer and all three
            // end-of-member decisions; this iterator only maps frames to Observations.
            frames = new ObservationFrameReaderXpt(in, observationSize,
                    member.getObservationStartByte());
        }
        catch (IOException e)
        {
            throw new IllegalArgumentException(e);
        }
        buffer = new byte[observationSize];

    }


    @Override
    public boolean hasNext()
    {
        readIfNecessary();
        // readIfNecessary() always assigns hasNext a non-null value.
        return Boolean.TRUE.equals(hasNext);
    }


    protected void readIfNecessary()
    {
        try
        {
            if (needToRead)
            {
                // The frame reader makes all three end-of-member decisions (truncated tail,
                // header-record end, blank padding) and returns null when the member's rows end.
                byte[] frame = frames.nextFrame();
                hasNext = frame != null;
                if (frame != null)
                {
                    buffer = frame;
                }
                needToRead = false;
            }
        }
        catch (IOException e)
        {
            throw new IllegalStateException(e);
        }
    }


    @Override
    public Observation next()
    {

        readIfNecessary();
        if (!Boolean.TRUE.equals(hasNext))
        {
            throw new NoSuchElementException();
        }
        needToRead = true;

        List<Object> tokens = struct.unpack(buffer);

        if (tokens.size() != member.getVariables().size())
        {
            throw new IllegalStateException("Token Count: " + tokens.size()
                    + " Not Equal to Header Count: " + member.getVariables().size());
        }

        Observation ob = new Observation();

        for (int i = 0; i < member.getVariables().size(); i++)
        {
            VariableXpt vm = this.member.getVariables().get(i);
            Object val = tokens.get(i);
            if (vm.getType() == VariableType.NUMERIC)
            {
                try
                {
                    val = ibmToIeee((byte[]) val);
                }
                catch (IOException e)
                {
                    throw new IllegalStateException(
                            "Unreadable numeric value in XPT observation, variable " + vm.getName(),
                            e);
                }
            }
            ob.putValue(vm, val);
        }

        return ob;

    }


    /**
     * Reads the next observation as a plain value list instead of an {@link Observation}. Values
     * are in variable order: character values as unpacked from the record, numeric values converted
     * by {@link #ibmToIeee(byte[])} to a {@link Double}, or {@code null} for any SAS missing value.
     * Every {@code byte[]} token is converted, without consulting the variable type.
     *
     * @return the observation's values (a mutable list)
     * @throws NoSuchElementException
     *             if the member has no further observation
     * @throws IllegalStateException
     *             if reading fails or a numeric value is unreadable (the cause is the
     *             {@link IOException}, an {@link XptFormatException} for malformed input), or the
     *             record does not unpack into one value per variable
     */
    public List<Object> nextNative()
    {

        readIfNecessary();
        if (!Boolean.TRUE.equals(hasNext))
        {
            throw new NoSuchElementException();
        }
        needToRead = true;

        List<Object> tokens = struct.unpack(buffer);

        if (tokens.size() != member.getVariables().size())
        {
            throw new IllegalStateException("Token Count: " + tokens.size()
                    + " Not Equal to Header Count: " + member.getVariables().size());
        }

        for (int i = 0; i < tokens.size(); i++)
        {
            Object val = tokens.get(i);
            if (val instanceof byte[] byteArray)
            {
                try
                {
                    val = ibmToIeee(byteArray);
                }
                catch (IOException e)
                {
                    throw new IllegalStateException(
                            "Unreadable numeric value in XPT observation, variable index " + i, e);
                }
                tokens.set(i, val);
            }
        }
        return tokens;
    }


    /**
     * Converts one 8-byte IBM 370 hex-float XPT value to a Java {@link Double}, or {@code null} for
     * a SAS missing value.
     * <p>
     * ⚠ Deliberately lossy for special missings: {@code .}, {@code ._} and {@code .A}-{@code .Z}
     * all map to the same {@code null}, discarding the tag. This class is inherited from the
     * original sas-utils source and is not on the product's XPT read path - the product reads XPT
     * through {@code provider-sas}'s {@code XptVarParser}, and the special-missing tags are handled
     * at that provider layer. Preserving the tag here would change this class's public contract for
     * no consumer (owner ruling on F-sas-03, 2026-09).
     *
     * @param bytes
     *            the IBM 370 value, up to 8 bytes (shorter input is zero-padded)
     * @return the decoded {@link Double}, or {@code null} for any SAS missing value
     * @throws XptFormatException
     *             if the bytes are not a value an XPT file can legitimately contain (zero mantissa
     *             with an unrecognised lead byte)
     */
    public static @Nullable Object ibmToIeee(byte[] bytes) throws XptFormatException
    {

        byte[] padded = Arrays.copyOf(bytes, 8);

        List<Object> tokens = IBM.unpack(padded);
        Long val = ((Number) tokens.get(0)).longValue();
        long sign = val & 0x8000000000000000L;
        long exponent = (val & 0x7f00000000000000L) >> 56;
        long mantissa = val & 0x00ffffffffffffffL;

        if (mantissa == 0)
        {
            if (bytes[0] == 0x00)
            {
                return 0d;
            }
            else if ((bytes[0] & 0xFF) == 0x80)
            {
                return -0d;
            }
            else if (bytes[0] == NO_VALUE)
            {
                return null;
            }
            else if (MissingValue.fromCharacter((char) bytes[0]) != null)
            {
                return null;
            }
            else
            {
                // A zero mantissa with any other lead byte is a byte sequence no SAS-written XPT
                // file contains. Report it as a checked format error the caller can attribute,
                // not an unchecked argument exception (F-sas-11).
                throw new XptFormatException("Unreadable IBM value: zero mantissa with lead byte 0x"
                        + Integer.toHexString(bytes[0] & 0xFF));
            }
        }

        int shift;

        if ((val & 0x0080000000000000L) > 0)
        {
            shift = 3;
        }
        else if ((val & 0x0040000000000000L) > 0)
        {
            shift = 2;
        }
        else if ((val & 0x0020000000000000L) > 0)
        {
            shift = 1;
        }
        else
        {
            shift = 0;
        }

        mantissa = mantissa >> shift;
        mantissa = mantissa & 0xffefffffffffffffL;
        exponent -= 65;
        exponent <<= 2;
        exponent += shift + 1023;
        long ieee = sign | (exponent << 52) | mantissa;

        return Double.longBitsToDouble(ieee);

    }

}

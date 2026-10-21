/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.Arrays;

import org.apache.commons.codec.binary.Hex;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Constants and helpers shared by the SAS format readers: the SAS date-time epoch, conversion of
 * SAS date-time values, and a debug peek at a stream's next bytes.
 */
public final class SasConstants
{

    private SasConstants()
    {
        throw new UnsupportedOperationException("utility class");
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(SasConstants.class);

    public static final LocalDateTime EPOCH = LocalDateTime.of(1960, 1, 1, 0, 0, 0, 0);

    /**
     * Logs, at DEBUG level, the next {@code num} bytes of {@code input} as ISO-8859-1 text and as
     * hex, leaving the stream where it was. With DEBUG off the stream is not touched; with DEBUG on
     * a tail shorter than {@code num} bytes is logged as it is. Either way the parse that follows
     * sees the same stream: a diagnostic peek must not decide how a malformed file fails (it used
     * to read the bytes unconditionally and fail with an {@code EOFException} in front of the
     * parser's own check).
     *
     * @param input
     *            a stream that supports mark/reset for at least {@code num} bytes
     * @param num
     *            the number of bytes to peek at
     * @throws IOException
     *             if reading or resetting fails while DEBUG is on
     */
    public static void debugBytes(InputStream input, int num) throws IOException
    {
        if (LOGGER.isDebugEnabled())
        {
            byte[] bytes = peekBytes(input, num);
            LOGGER.debug("Next {} Bytes String: '{}'", bytes.length,
                    new String(bytes, StandardCharsets.ISO_8859_1));
            LOGGER.debug("Next {} Bytes Hex: {}", bytes.length, Hex.encodeHexString(bytes));
        }
    }


    /**
     * Reads up to {@code num} bytes and resets {@code input} to where it was.
     *
     * @return the bytes read: {@code num} of them, or fewer when the stream ends first.
     */
    static byte[] peekBytes(InputStream input, int num) throws IOException
    {
        input.mark(num);
        byte[] bytes = new byte[num];
        int read = IOUtils.read(input, bytes);
        input.reset();
        return Arrays.copyOf(bytes, read);
    }


    /**
     * Converts a SAS date-time value - seconds since {@link #EPOCH}, 1960-01-01T00:00:00 - to a
     * {@link LocalDateTime}, rounding fractional seconds down (toward negative infinity) on both
     * sides of the epoch. A value that is no date-time - {@code null}, a NaN (a SAS missing value),
     * an infinity, or a number outside the {@link LocalDateTime} range - converts to {@code null}:
     * a NaN used to become the epoch itself, and an infinity failed with a
     * {@code DateTimeException}.
     *
     * @param d
     *            the SAS date-time value in seconds, or {@code null}
     * @return the date-time, without time zone, or {@code null} when {@code d} is no date-time
     */
    public static @Nullable LocalDateTime toDateTime(@Nullable Double d)
    {
        if (d == null || !Double.isFinite(d))
        {
            return null;
        }
        try
        {
            // Math.floor (not Double.longValue, which truncates toward zero) so the rounding
            // direction is consistent on both sides of the SAS epoch.
            return EPOCH.plusSeconds((long) Math.floor(d));
        }
        catch (DateTimeException e)
        {
            return null;
        }
    }

}

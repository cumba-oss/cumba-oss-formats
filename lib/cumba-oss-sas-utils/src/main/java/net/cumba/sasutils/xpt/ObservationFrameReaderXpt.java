/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: extracted from ObservationIteratorXpt so that every XPT observation iterator in
 * the product shares ONE copy of the member-framing decisions; repackaged from org.thshsh.sas to
 * net.cumba.sasutils, annotated for null-safety, and adapted to this project's build and
 * static-analysis gates. See this module's README.md for the full attribution notice and
 * LICENSE-APACHE-2.0.txt for the licence.
 */
package net.cumba.sasutils.xpt;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.Nullable;

/**
 * Reads the observation section of one XPT member as raw observation-sized {@code byte[]} frames.
 *
 * <p>
 * This class owns the stream, the pushback, the read buffer and all three decisions that frame a
 * member's observations, so that every observation iterator maps frames to its own row model
 * without re-implementing any format knowledge:
 * </p>
 * <ol>
 * <li><b>Truncated tail.</b> A short read only happens at end of stream. It is a clean end when all
 * it holds is ASCII blank padding, or blank padding followed by the next member's full
 * {@value XptConstants#HEADER_TAG} - everything that follows a WIDE member's data (the next
 * member's header records and its data) can be fewer bytes than one of its observations, so the
 * next member's tag may well arrive in a short read. Any other byte in it means the stream stops in
 * the middle of an observation, i.e. the file is truncated. So does a stream that ends inside the
 * next member's tag. XPT stores no row count, so nothing downstream could ever notice the lost
 * rows: the truncation fails loudly here rather than silently dropping a partial row or reading the
 * cut tag as rows.</li>
 * <li><b>Header-record end.</b> The only thing that ends a member's rows is the next member's
 * {@value XptConstants#HEADER_TAG} record. A header record starts an 80-byte record, so the tag
 * counts only on a record boundary of the data section - the same rule the parser applies when it
 * looks for the next member; the same text anywhere else is a character value. The discriminator is
 * the FULL 20-byte tag - never a prefix match - completed from the stream via pushback when it
 * straddles two frames.</li>
 * <li><b>Blank padding.</b> ASCII blanks before that tag are record padding, not data: the XPORT v5
 * layout pads a member's data section to an 80-byte RECORD boundary rather than to an observation
 * boundary. A whole all-blank frame is padding only where padding can be: inside the member's last
 * 80-byte record, with only blanks after it up to that record's end. Anywhere else it is an
 * observation whose values are all blank (character blanks, as SAS writes an all-missing character
 * row), and it is returned as data.</li>
 * </ol>
 */
public class ObservationFrameReaderXpt
{

    /** The ASCII blank XPT pads records with. */
    public static final byte SENTINEL = ' ';

    /** Length of {@link XptConstants#HEADER_TAG} in bytes - it is pure 7-bit ASCII. */
    private static final int HEADER_TAG_LENGTH = XptConstants.HEADER_TAG.length();

    /** Every XPT record is 80 bytes long (TS-140), and a member's data section starts on one. */
    private static final int RECORD_LENGTH = 80;

    /**
     * The most the reader ever reads ahead and pushes back: the blanks up to the end of the current
     * record (fewer than {@value #RECORD_LENGTH}) plus a full header tag.
     */
    private static final int MAX_LOOKAHEAD = RECORD_LENGTH + HEADER_TAG_LENGTH;

    /** The tag is pure 7-bit ASCII, so ISO-8859-1 and ASCII encode it identically. */
    private final byte[] headerBytes = XptConstants.HEADER_TAG
            .getBytes(StandardCharsets.ISO_8859_1);

    private final PushbackInputStream input;

    private final byte[] buffer;

    /** Reused by {@link #isTrailingPadding(long)}, so a run of blank rows allocates nothing. */
    private final byte[] lookahead = new byte[MAX_LOOKAHEAD];

    private final int observationSize;

    /**
     * Bytes of the member's data section consumed by full frames so far. The section starts on an
     * 80-byte record boundary, so this modulo {@value #RECORD_LENGTH} is the position inside the
     * current record.
     */
    private long dataOffset;

    /**
     * Positions the reader on the member's first observation.
     *
     * @param aInput
     *            the stream holding the whole XPT library; the reader takes ownership of the
     *            member's observation section and reads at most the rest of the current record plus
     *            the {@value XptConstants#HEADER_TAG} bytes past its end (pushed back whether or
     *            not they turn out to end it).
     * @param aObservationSize
     *            the packed byte size of one observation of this member.
     * @param aObservationStartByte
     *            the offset of the member's first observation, skipped before the first frame.
     * @throws IOException
     *             if skipping to the first observation fails.
     */
    public ObservationFrameReaderXpt(InputStream aInput, int aObservationSize,
            long aObservationStartByte)
        throws IOException
    {
        // A HEADER RECORD tag can straddle two observation-sized reads, and the comparison in
        // nextFrame() then needs bytes that are not in the buffer yet. Pushback lets it complete
        // the 20-byte tag from the stream and give the bytes back when they turn out to be real
        // observation data, so the discriminator stays the FULL tag - never a prefix. The same
        // pushback serves isTrailingPadding()'s look past a blank frame to its record's end.
        input = new PushbackInputStream(aInput, MAX_LOOKAHEAD);
        observationSize = aObservationSize;
        buffer = new byte[aObservationSize];
        IOUtils.skip(input, aObservationStartByte);
    }


    /**
     * Reads the next observation frame.
     *
     * @return the reader's internal buffer holding the next observation's bytes - overwritten by
     *         the next call, so callers that keep a frame must copy it - or {@code null} when the
     *         member's observation section has ended.
     * @throws XptFormatException
     *             if the stream ends mid-observation (a truncated file).
     * @throws IOException
     *             if reading fails.
     */
    public byte @Nullable [] nextFrame() throws IOException
    {
        int read = IOUtils.read(input, buffer);
        if (read != observationSize)
        {
            // IOUtils.read only comes back short at end of stream: the rest of the file is
            // shorter than one observation. XPT pads the last data record with ASCII blanks, so a
            // short all-blank tail is a clean end. So is blank padding followed by the next
            // member's FULL header tag: a wide member's observation can be longer than all of
            // the next member's header records and data together (a 1000-byte observation
            // followed by a one-row member of 720 bytes). Any other DATA in it means the stream
            // stops in the middle of an observation, i.e. the file is truncated. XPT records no
            // row count, so nothing downstream could ever notice the lost rows: the truncation
            // has to fail here rather than silently drop a partial row. A short read does not
            // advance dataOffset, so the frame starts there.
            for (int i = 0; i < read; i++)
            {
                byte b = buffer[i];
                if (b != SENTINEL)
                {
                    if (b == 'H' && startsHeaderRecordAt(dataOffset, i, read))
                    {
                        // the next member's header record, not data --> the member's rows end
                        return null;
                    }
                    throw new XptFormatException(
                            "Truncated XPT file: the stream ends %d byte(s) into an observation of %d bytes."
                                    .formatted(read, observationSize));
                }
            }
            return null;
        }
        long frameStart = dataOffset;
        dataOffset += observationSize;
        for (int i = 0; i < buffer.length; i++)
        {
            byte b = buffer[i];
            if (b != SENTINEL)
            {
                // 'H' == the first byte of "HEADER RECORD*******": this member's observation
                // section has ended and the next library record starts inside this read.
                // Everything before i is record padding.
                if (b == 'H' && startsHeaderRecordAt(frameStart, i, buffer.length))
                {
                    // a header record, not data --> the member's rows end here
                    return null;
                }
                return buffer;
            }
        }
        // A whole all-blank frame is an observation whose values are all blank, unless it can
        // only be the padding of the member's last record.
        return isTrailingPadding(frameStart) ? null : buffer;
    }


    /**
     * Whether the all-blank frame just read, which began {@code aFrameStart} bytes into the data
     * section, is the trailing record padding of the member rather than an observation.
     *
     * <p>
     * TS-140 allows blank padding in exactly one place: "There is ASCII blank padding at the end of
     * the last record if necessary." So padding is shorter than one 80-byte record and lies wholly
     * inside the member's last record. A blank frame is padding only when all of these hold:
     * </p>
     * <ol>
     * <li>an observation is shorter than a record - otherwise padding (fewer than 80 bytes) can
     * never fill a whole frame;</li>
     * <li>the frame lies inside one record - a frame that starts in an earlier record holds bytes
     * before any padding could begin;</li>
     * <li>only blanks follow it up to that record's end; and</li>
     * <li>that record is the member's last: the stream ends there, or the next member's full
     * {@value XptConstants#HEADER_TAG} begins there. A stream that ends inside that tag is a
     * truncated file and is reported as one.</li>
     * </ol>
     *
     * <p>
     * Everything else is data, whatever its position. Even then the bytes cannot tell a trailing
     * run of all-blank observations that lies wholly inside the member's last record from padding -
     * a 3-row member whose last row is blank is byte for byte a 2-row member with more padding, and
     * a 4-row member whose last two rows are blank is byte for byte the same 2-row member - so
     * EVERY blank observation of such a run is read as padding (each frame of the run meets all
     * four conditions on its own), as ReadStat and {@code foreign::read.xport} do. Every byte
     * looked at past the frame is pushed back.
     * </p>
     *
     * <p>
     * Two layouts TS-140 never writes are read as follows, deliberately:
     * </p>
     * <ul>
     * <li><b>The stream ends inside the last record.</b> TS-140 pads every record to 80 bytes, so a
     * stream that ends before the end of the record holding a blank frame (with only blanks up to
     * where it ends) is not a TS-140 file. It is a deliberate leniency to read it as if the stream
     * ended at the record's end: the blank frame is padding and the member ends cleanly. The
     * short-read path in {@link #nextFrame()} is lenient in the same way about a partial frame of
     * blanks. Unpadded in-memory streams in this module's tests rely on it. The price is that a
     * file truncated inside a run of blanks in its last record loses those blank rows silently,
     * where a strict reader would refuse it.</li>
     * <li><b>More than one record of trailing blanks.</b> Padding is shorter than one record, so a
     * blank frame in any record but the last is never padding: a section followed by several whole
     * records of blanks reads every blank frame before the last record as an observation of blanks
     * (an observation of 20 bytes, two rows, then blanks to byte 240 and the end of the stream
     * reads as 2 rows and 6 blank rows, and the last record's blank frames as padding). The reader
     * does not guess which of those blanks a writer meant as rows.</li>
     * </ul>
     *
     * @param aFrameStart
     *            the offset of the frame in the member's data section.
     * @return {@code true} when the frame ends the member's rows.
     * @throws XptFormatException
     *             if the stream ends inside the next member's header tag.
     * @throws IOException
     *             if reading ahead fails.
     */
    private boolean isTrailingPadding(long aFrameStart) throws IOException
    {
        if (observationSize >= RECORD_LENGTH)
        {
            return false;
        }
        long recordEnd = (aFrameStart / RECORD_LENGTH + 1) * RECORD_LENGTH;
        long frameEnd = aFrameStart + observationSize;
        if (frameEnd > recordEnd)
        {
            return false;
        }
        int toRecordEnd = (int) (recordEnd - frameEnd);
        int wanted = toRecordEnd + HEADER_TAG_LENGTH;
        int read = IOUtils.read(input, lookahead, 0, wanted);
        try
        {
            for (int i = 0; i < Math.min(read, toRecordEnd); i++)
            {
                if (lookahead[i] != SENTINEL)
                {
                    return false;
                }
            }
            if (read <= toRecordEnd)
            {
                // The stream ends at (or, blank-padded short, before) the record's end.
                return true;
            }
            int tagBytes = read - toRecordEnd;
            boolean tagPrefix = Arrays.equals(lookahead, toRecordEnd, read, headerBytes, 0,
                    tagBytes);
            if (tagPrefix && read < wanted)
            {
                // The next member's tag starts on the record boundary and the stream ends inside
                // it: TS-140 never ends a file there, so the file is truncated.
                throw truncatedInsideHeaderTag(tagBytes);
            }
            // The next member's header record starts exactly at the record's end.
            return tagPrefix;
        }
        finally
        {
            if (read > 0)
            {
                input.unread(lookahead, 0, read);
            }
        }
    }


    /**
     * The member's stream as this reader sees it, pushback included - package-private, for tests
     * that assert the stream position stays honest after the framing stops.
     */
    InputStream input()
    {
        return input;
    }


    private static XptFormatException truncatedInsideHeaderTag(int aTagBytes)
    {
        return new XptFormatException(
                "Truncated XPT file: the stream ends %d byte(s) into the next member's %d-byte header tag."
                        .formatted(aTagBytes, HEADER_TAG_LENGTH));
    }


    /**
     * Whether the bytes at {@code aIndex} in {@link #buffer}, of which the first {@code aLength}
     * are valid, begin the {@value XptConstants#HEADER_TAG} record that terminates a member's
     * observation section.
     *
     * <p>
     * The XPORT v5 layout pads a member's data section to an 80-byte RECORD boundary rather than to
     * an observation boundary, and records no row count ("There is ASCII blank padding at the end
     * of the last record if necessary. There is no special trailing record."). So the only thing
     * that ends a member's rows is the next member's header record, and where its 20-byte tag falls
     * inside an observation-sized read is just {@code (paddedDataBytes mod observationSize)} -
     * every offset is reachable, including ones where the tag is only partly in the buffer.
     * </p>
     *
     * <p>
     * A header record starts an 80-byte record, and the data section starts on a record boundary,
     * so only a tag at {@code (aFrameStart + aIndex) % 80 == 0} counts - as for the parser, which
     * looks for the next member only on record boundaries. The same 20 bytes anywhere else are a
     * character value: a row whose first non-blank text is {@code "HEADER RECORD*******"} must not
     * end the member and silently drop it and every row after it.
     * </p>
     *
     * <p>
     * When the tag is split, the missing bytes are read from the stream and pushed back unless they
     * complete it - so this stays an exact 20-byte match and never a prefix match. A prefix match
     * would be unsafe in the other direction: a character value of {@code "H"} in an observation's
     * last byte would end the member early and silently drop every remaining row.
     * </p>
     *
     * <p>
     * A short read at end of stream holds only {@code aLength} valid bytes; the bytes past them are
     * stale and never compared. A record-aligned tag that the end of the stream cuts off - every
     * byte up to the end matches the tag - is reported as a truncated file here, whichever read
     * found it: TS-140 ends a file on a record boundary, never fewer than 20 bytes past one.
     * </p>
     *
     * @param aFrameStart
     *            the offset in the member's data section of the frame {@link #buffer} holds.
     * @param aIndex
     *            the index in {@link #buffer} of the candidate first tag byte.
     * @param aLength
     *            the number of valid bytes in {@link #buffer}: its length after a full read, the
     *            byte count of a short one.
     * @return {@code true} when the full tag is present on a record boundary (in the buffer, or
     *         completed from the stream); {@code false} for observation data.
     * @throws XptFormatException
     *             if the stream ends inside a record-aligned tag.
     * @throws IOException
     *             if completing the tag from the stream fails.
     */
    private boolean startsHeaderRecordAt(long aFrameStart, int aIndex, int aLength)
        throws IOException
    {
        if ((aFrameStart + aIndex) % RECORD_LENGTH != 0)
        {
            return false;
        }
        int inBuffer = aLength - aIndex;
        int compare = Math.min(inBuffer, HEADER_TAG_LENGTH);
        if (!Arrays.equals(buffer, aIndex, aIndex + compare, headerBytes, 0, compare))
        {
            return false;
        }
        if (inBuffer >= HEADER_TAG_LENGTH)
        {
            return true;
        }
        byte[] rest = new byte[HEADER_TAG_LENGTH - inBuffer];
        int read = IOUtils.read(input, rest);
        boolean tagPrefix = Arrays.equals(rest, 0, read, headerBytes, inBuffer, inBuffer + read);
        if (tagPrefix && read < rest.length)
        {
            // IOUtils.read only comes back short at end of stream: the stream ends inside the tag.
            throw truncatedInsideHeaderTag(inBuffer + read);
        }
        if (tagPrefix)
        {
            // A real header record: the framing stops here, so these bytes are not needed again.
            // Pushing them back anyway keeps the stream position honest for any caller that reads
            // on after us.
            input.unread(rest, 0, read);
            return true;
        }
        if (read > 0)
        {
            input.unread(rest, 0, read);
        }
        return false;
    }

}

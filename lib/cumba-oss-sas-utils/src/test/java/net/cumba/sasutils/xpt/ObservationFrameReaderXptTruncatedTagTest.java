package net.cumba.sasutils.xpt;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * A stream that ends inside the next member's 20-byte header tag is a truncated file, and the
 * refusal counts the tag bytes the stream holds: those already in the frame AND those read from the
 * stream to complete the tag. TS-140 ends a file on a record boundary, never inside a header
 * record, so the count is the only place the cut shows.
 */
class ObservationFrameReaderXptTruncatedTagTest
{

    private static final int OBSERVATION = 30;

    /**
     * 30-byte observations: rows A and B, then 20 blanks of padding and the tag on the record
     * boundary at byte 80. The third frame holds the blanks and the tag's first 10 bytes; the
     * stream then gives {@code aMore} further tag bytes and ends.
     */
    @Test
    void aTagCutAfterTheFrameEndCountsTheBytesOfTheFrameAndOfTheStream() throws IOException
    {
        for (int more : new int[]
        {
                1, 5, 9
        })
        {
            ObservationFrameReaderXpt frames = framesOf(10 + more);

            assertArrayEquals(fill(OBSERVATION, 'A'), frames.nextFrame());
            assertArrayEquals(fill(OBSERVATION, 'B'), frames.nextFrame());
            XptFormatException refusal = assertThrows(XptFormatException.class, frames::nextFrame);

            assertEquals(
                    "Truncated XPT file: the stream ends " + (10 + more)
                            + " byte(s) into the next member's 20-byte header tag.",
                    refusal.getMessage(), more + " more");
        }
    }


    /** The control: the whole tag after the frame ends the member, nothing refused. */
    @Test
    void theWholeTagAfterTheFrameEndsTheMember() throws IOException
    {
        ObservationFrameReaderXpt frames = framesOf(20);

        frames.nextFrame();
        frames.nextFrame();

        assertNull(frames.nextFrame());
    }


    private static ObservationFrameReaderXpt framesOf(int aTagBytes) throws IOException
    {
        byte[] tag = Arrays.copyOf(XptConstants.HEADER_TAG.getBytes(US_ASCII), aTagBytes);
        byte[] data = new byte[2 * OBSERVATION + 20 + aTagBytes];
        System.arraycopy(fill(OBSERVATION, 'A'), 0, data, 0, OBSERVATION);
        System.arraycopy(fill(OBSERVATION, 'B'), 0, data, OBSERVATION, OBSERVATION);
        Arrays.fill(data, 2 * OBSERVATION, 2 * OBSERVATION + 20, (byte) ' ');
        System.arraycopy(tag, 0, data, 2 * OBSERVATION + 20, aTagBytes);
        return new ObservationFrameReaderXpt(new ByteArrayInputStream(data), OBSERVATION, 0);
    }


    private static byte[] fill(int aCount, char aFill)
    {
        byte[] bytes = new byte[aCount];
        Arrays.fill(bytes, (byte) aFill);
        return bytes;
    }
}

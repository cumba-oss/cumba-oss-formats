package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class SasConstantsTest
{

    @Test
    void toDateTime_wholeSeconds()
    {
        assertEquals(SasConstants.EPOCH, SasConstants.toDateTime(0.0));
        assertEquals(SasConstants.EPOCH.plusSeconds(86400), SasConstants.toDateTime(86400.0));
    }


    @Test
    void toDateTime_positiveFraction_floorsDown()
    {
        assertEquals(SasConstants.EPOCH.plusSeconds(1), SasConstants.toDateTime(1.5));
    }


    @Test
    void toDateTime_negativeFraction_floorsTowardEarlier()
    {
        // Floor (not truncate-toward-zero): -1.5s before the epoch rounds to -2s, the same
        // downward direction as positive values, so the error is consistent across the epoch.
        assertEquals(SasConstants.EPOCH.plusSeconds(-2), SasConstants.toDateTime(-1.5));
    }


    @Test
    void toDateTime_negativeWholeSecond()
    {
        LocalDateTime expected = SasConstants.EPOCH.plusSeconds(-86400);
        assertEquals(expected, SasConstants.toDateTime(-86400.0));
    }


    @Test
    void toDateTime_notADate_isAbsent()
    {
        // A NaN (a missing value) or an infinite / out-of-range number is no date-time; it used to
        // become the epoch 1960-01-01T00:00 (NaN) or fail with DateTimeException (infinity).
        assertNull(SasConstants.toDateTime(Double.NaN));
        assertNull(SasConstants.toDateTime(Double.POSITIVE_INFINITY));
        assertNull(SasConstants.toDateTime(Double.NEGATIVE_INFINITY));
        assertNull(SasConstants.toDateTime(1e300));
        assertNull(SasConstants.toDateTime(null));
    }
}

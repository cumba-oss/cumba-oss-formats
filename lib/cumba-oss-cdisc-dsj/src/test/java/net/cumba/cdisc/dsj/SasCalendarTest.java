package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import org.junit.jupiter.api.Test;

/**
 * SAS's calendar (PLAN-feature-formats-catalogs FC1-Q3), pinned by the pairs of the owner's SAS 9.4
 * oracle ({@code cumba-datatable}'s {@code sas-oracle/temporal-put.csv.gz}, rows {@code DATE9.} /
 * {@code E8601DA.}): day 745153 is 28FEB4000, 745154 01MAR4000, 745155 02MAR4000, 2936547
 * 31DEC9999, 2936550 03JAN10000 and 6589335 31DEC20000. The same pairs pin {@code TemporalOrigin}
 * in {@code cumba-datatable}.
 */
class SasCalendarTest
{

    private final DataTypeMapperFactory factory = new DataTypeMapperFactory();

    @Test
    void theOraclePairsBothWays()
    {
        long[] days =
        {
                745_153L, 745_154L, 745_155L, 2_936_547L, 2_936_550L, 6_589_335L, 0L, -1L, -138_061L
        };
        LocalDate[] dates =
        {
                LocalDate.of(4000, 2, 28), LocalDate.of(4000, 3, 1), LocalDate.of(4000, 3, 2),
                LocalDate.of(9999, 12, 31), LocalDate.of(10000, 1, 3), LocalDate.of(20000, 12, 31),
                LocalDate.of(1960, 1, 1), LocalDate.of(1959, 12, 31), LocalDate.of(1582, 1, 1)
        };
        for (int i = 0; i < days.length; i++)
        {
            assertEquals(dates[i], SasCalendar.toLocalDate(days[i]), "day " + days[i]);
            assertEquals(days[i], SasCalendar.toSasDay(dates[i]), dates[i].toString());
        }
        // plain java.time is two days off at the common "open end" sentinel
        assertEquals(LocalDate.of(9999, 12, 29), SasCalendar.ORIGIN.plusDays(2_936_547L));
    }


    @Test
    void aDateSasCannotHoldThrows()
    {
        for (LocalDate d : new LocalDate[]
        {
                LocalDate.of(4000, 2, 29), LocalDate.of(8000, 2, 29), LocalDate.of(20000, 2, 29)
        })
        {
            DateTimeParseException e = assertThrows(DateTimeParseException.class,
                    () -> SasCalendar.toSasDay(d));
            assertEquals(d.toString(), e.getParsedString());
            assertEquals(0, e.getErrorIndex());
        }
        // a Gregorian leap day SAS does have, and the years at or below 0, follow java.time
        assertEquals(LocalDate.of(2000, 2, 29).toEpochDay() - SasCalendar.ORIGIN.toEpochDay(),
                SasCalendar.toSasDay(LocalDate.of(2000, 2, 29)));
        for (LocalDate d : new LocalDate[]
        {
                LocalDate.of(0, 2, 29), LocalDate.of(-1, 6, 1), LocalDate.of(1581, 12, 31)
        })
        {
            assertEquals(d.toEpochDay() - SasCalendar.ORIGIN.toEpochDay(), SasCalendar.toSasDay(d),
                    d.toString());
        }
    }


    @Test
    void everyCountRoundTripsExactly()
    {
        LocalDate previous = SasCalendar.toLocalDate(-3_000_001L);
        for (long n = -3_000_000L; n <= 3_000_000L; n++)
        {
            LocalDate d = SasCalendar.toLocalDate(n);
            assertEquals(n, SasCalendar.toSasDay(d));
            // consecutive counts are consecutive dates, never one SAS lacks
            if (!d.equals(previous.plusDays(1)))
            {
                assertEquals(previous.plusDays(2), d, "the day after " + previous);
                assertEquals(LocalDate.of(d.getYear(), 3, 1), d);
                assertEquals(0, d.getYear() % 4000, d.toString());
            }
            previous = d;
        }
    }


    @Test
    void theDatetimeTwins()
    {
        long end = 2_936_547L * 86_400L + 86_399L;
        assertEquals(LocalDateTime.of(9999, 12, 31, 23, 59, 59), SasCalendar.toLocalDateTime(end));
        assertEquals(end, SasCalendar.toSasSecond(LocalDateTime.of(9999, 12, 31, 23, 59, 59)));
        assertEquals(LocalDateTime.of(1959, 12, 31, 23, 59, 59), SasCalendar.toLocalDateTime(-1L));
        assertEquals(-1L, SasCalendar.toSasSecond(LocalDateTime.of(1959, 12, 31, 23, 59, 59)));
        assertThrows(DateTimeParseException.class,
                () -> SasCalendar.toSasSecond(LocalDateTime.of(4000, 2, 29, 12, 0)));
    }


    @Test
    void dataSetJsonDatesUseSasCalendar()
    {
        IDataTypeMapper date = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        assertEquals("9999-12-31", date.mapValueFromTargetType(2_936_547L));
        assertEquals(2_936_547L, date.mapValueToTargetType("9999-12-31"));
        assertEquals("4000-03-01", date.mapValueFromTargetType(745_154L));
        assertEquals(745_154L, date.mapValueToTargetType("4000-03-01"));
        // a date SAS cannot hold takes the unparsable-value path (the reader's MIS_ERROR)
        assertNull(date.mapValueToTargetType("4000-02-29"));

        IDataTypeMapper dt = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        long end = 2_936_547L * 86_400L + 86_399L;
        assertEquals("9999-12-31T23:59:59", dt.mapValueFromTargetType(end));
        assertEquals(end, dt.mapValueToTargetType("9999-12-31T23:59:59"));
        assertEquals(end + 0.5, dt.mapValueToTargetType("9999-12-31T23:59:59.5"));
        assertNull(dt.mapValueToTargetType("4000-02-29T00:00:00"));
    }


    @Test
    void aCountOutsideLocalDatesRangeThrowsADateTimeExceptionForEveryLong()
    {
        // review fold LOW-1: plusDays overflowed near Long.MIN_VALUE with an ArithmeticException,
        // which the exporters do not catch (an RDS export of a DATE9. DOUBLE of -1e19 aborted)
        for (long day : new long[]
        {
                Long.MIN_VALUE, Long.MAX_VALUE, (long) -1e19, (long) 1e19, Long.MIN_VALUE / 2,
                -400_000_000_000L, 400_000_000_000L
        })
        {
            assertThrows(DateTimeException.class, () -> SasCalendar.toLocalDate(day),
                    Long.toString(day));
        }
        assertThrows(DateTimeException.class, () -> SasCalendar.toLocalDateTime(Long.MIN_VALUE));
        assertThrows(DateTimeException.class, () -> SasCalendar.toLocalDateTime(Long.MAX_VALUE));
        // the bounds themselves: LocalDate.MIN is still a date, one day below it is not
        long min = LocalDate.MIN.toEpochDay() - LocalDate.of(1960, 1, 1).toEpochDay();
        assertEquals(LocalDate.MIN, SasCalendar.toLocalDate(min));
        assertThrows(DateTimeException.class, () -> SasCalendar.toLocalDate(min - 1));
    }
}

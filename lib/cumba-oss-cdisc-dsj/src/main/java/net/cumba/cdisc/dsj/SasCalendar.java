package net.cumba.cdisc.dsj;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * SAS's calendar for a day count from 1960-01-01: Gregorian, except that SAS counts the years
 * divisible by 4000 as common years, so SAS's day 745154 is 4000-03-01 where
 * {@code LocalDate.of(1960, 1, 1).plusDays(745154)} is 4000-02-29, and SAS's {@code '31DEC9999'd}
 * is 2936547, two days short of the plain {@code java.time} count. SAS 9.4 is the authority for a
 * SAS date, so every Dataset-JSON date and datetime is converted here, in both directions, and a
 * round trip count → date → count is exact (PLAN-feature-formats-catalogs FC1-Q3).
 *
 * <p>
 * The same rule lives once more in {@code cumba-datatable}'s {@code TemporalOrigin} (this module
 * builds before it and does not depend on it, D-FC1-e); both are pinned by the same SAS oracle
 * pairs. Years before 4000 (all years ≤ 0 and every date before 1582 included) follow plain
 * {@code java.time}, which is what SAS's day count does there too.
 * </p>
 */
final class SasCalendar
{

    /** SAS's day 0. */
    static final LocalDate ORIGIN = LocalDate.of(1960, 1, 1);

    private static final long ORIGIN_EPOCH_DAY = ORIGIN.toEpochDay();

    /** The years whose 29 February SAS does not have are the multiples of this. */
    private static final int SKIPPED_LEAP_CYCLE = 4000;

    /**
     * The day counts {@code LocalDate} holds before SAS's correction; outside, {@code plusDays}
     * overflows its {@code long} arithmetic and throws {@code ArithmeticException}.
     */
    private static final long MIN_PLAIN_DAY = LocalDate.MIN.toEpochDay() - ORIGIN_EPOCH_DAY;

    private static final long MAX_PLAIN_DAY = LocalDate.MAX.toEpochDay() - ORIGIN_EPOCH_DAY;

    private static final long SECONDS_PER_DAY = 86_400L;

    private SasCalendar()
    {
        // static only
    }


    /**
     * The 29 Februaries SAS does not count up to a Gregorian date: one per year divisible by 4000
     * up to its year, less this year's when the date is still before its 29 February.
     */
    private static long skippedBefore(LocalDate aDate)
    {
        int year = aDate.getYear();
        if (year < SKIPPED_LEAP_CYCLE)
        {
            return 0;
        }
        long skipped = year / SKIPPED_LEAP_CYCLE;
        if (year % SKIPPED_LEAP_CYCLE == 0 && aDate.getMonthValue() <= 2
                && !(aDate.getMonthValue() == 2 && aDate.getDayOfMonth() == 29))
        {
            skipped--;
        }
        return skipped;
    }


    /**
     * The date of a SAS day count.
     *
     * @param aSasDay
     *            days since 1960-01-01 in SAS's calendar.
     * @return the date.
     * @throws DateTimeException
     *             when the date is outside {@code LocalDate}'s range, for every {@code long} (never
     *             an {@code ArithmeticException}).
     */
    static LocalDate toLocalDate(long aSasDay)
    {
        if (aSasDay < MIN_PLAIN_DAY || aSasDay > MAX_PLAIN_DAY)
        {
            // every caller handles a DateTimeException; an ArithmeticException aborted an export
            throw new DateTimeException(
                    "SAS day count " + aSasDay + " is outside LocalDate's range");
        }
        LocalDate plain = ORIGIN.plusDays(aSasDay);
        long skipped = skippedBefore(plain);
        if (skipped == 0)
        {
            return plain;
        }
        LocalDate corrected = ORIGIN.plusDays(aSasDay + skipped);
        long again = skippedBefore(corrected);
        // the correction can step over one more skipped 29 February (at most one: they are
        // 4000 years apart), and it never lands on one, which SAS's calendar lacks
        return again == skipped ? corrected : ORIGIN.plusDays(aSasDay + again);
    }


    /**
     * The SAS day count of a date.
     *
     * @param aDate
     *            a Gregorian date.
     * @return days since 1960-01-01 in SAS's calendar.
     * @throws DateTimeParseException
     *             for 29 February of a year divisible by 4000 (4000-02-29, 8000-02-29, …), a date
     *             SAS cannot hold; the text is the ISO date, the index 0.
     */
    static long toSasDay(LocalDate aDate)
    {
        if (aDate.getYear() >= SKIPPED_LEAP_CYCLE && aDate.getYear() % SKIPPED_LEAP_CYCLE == 0
                && aDate.getMonthValue() == 2 && aDate.getDayOfMonth() == 29)
        {
            throw new DateTimeParseException("SAS's calendar has no " + aDate, aDate.toString(), 0);
        }
        return aDate.toEpochDay() - ORIGIN_EPOCH_DAY - skippedBefore(aDate);
    }


    /**
     * The date and time of a whole SAS second count.
     *
     * @param aSasSecond
     *            seconds since 1960-01-01T00:00:00 in SAS's calendar.
     * @return the local date-time.
     */
    static LocalDateTime toLocalDateTime(long aSasSecond)
    {
        return toLocalDate(Math.floorDiv(aSasSecond, SECONDS_PER_DAY))
                .atTime(LocalTime.ofSecondOfDay(Math.floorMod(aSasSecond, SECONDS_PER_DAY)));
    }


    /**
     * The whole SAS second count of a local date-time (its fraction of a second is dropped).
     *
     * @param aDateTime
     *            a local date-time.
     * @return seconds since 1960-01-01T00:00:00 in SAS's calendar.
     * @throws DateTimeParseException
     *             for a date SAS cannot hold ({@link #toSasDay(LocalDate)}).
     */
    static long toSasSecond(LocalDateTime aDateTime)
    {
        return toSasDay(aDateTime.toLocalDate()) * SECONDS_PER_DAY
                + aDateTime.toLocalTime().toSecondOfDay();
    }
}

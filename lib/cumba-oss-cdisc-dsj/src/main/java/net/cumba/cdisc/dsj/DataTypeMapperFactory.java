package net.cumba.cdisc.dsj;

import java.lang.System.Logger.Level;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;
import java.time.temporal.TemporalAccessor;

import lombok.CustomLog;
import org.jspecify.annotations.Nullable;

/**
 * Factory class that creates {@link IDataTypeMapper}'s per combination of {@link ColumnDataType}
 * and {@link ColumnTargetDataType}.
 */
@CustomLog
public class DataTypeMapperFactory
{

    /**
     * ⭐⭐ <b>The single zone every temporal value in this file is anchored at — a COUPLING
     * INVARIANT, not a preference (Q8).</b>
     *
     * <p>
     * Dataset-JSON carries both timezone-NAIVE values ({@code 2025-06-15T10:30:00}) and
     * offset-qualified ones ({@code 2025-06-15T10:30:00Z}, {@code …+02:00}). A naive value's wall
     * clock is taken as written, i.e. anchored here; an offset-qualified value is converted to this
     * same zone before its wall clock is read. <b>The two must be the same zone.</b> If they ever
     * diverge, the two populations stop being comparable with each other — one file's
     * {@code 10:30:00} and another's {@code 10:30:00Z} would land on different SAS datetimes — and
     * that incomparability, not the old drop-to-missing, is the defect this ruling exists to
     * prevent.
     * </p>
     *
     * <p>
     * ⚠ So: <b>anyone changing the anchor must change the normalisation target in the same
     * commit</b>, which is why there is one constant rather than four literals.
     * {@code DataTypeMapperFactoryZoneTest} pins the two together rather than each separately — a
     * test per half would pass while the halves disagreed.
     * </p>
     *
     * <p>
     * UTC specifically, and not the host's zone: a stored SAS datetime must not depend on which
     * machine read the file, or the same study would produce different values — and potentially
     * different conformance verdicts — on a UTC server and a CET one. It is also what SAS's
     * {@code B8601DZ} informat does.
     * </p>
     */
    static final ZoneOffset STORAGE_ZONE = ZoneOffset.UTC;

    /**
     * The default mapper that does not perform any mapping.
     */
    private static final NoMapper NO_MAPPER = new NoMapper();

    /**
     * Get a mapper for the given data type and target data type combination.
     *
     * @param aType
     *            the source data type.
     * @param aTargetType
     *            the target data type.
     * @return the appropriate mapper instance.
     */
    public IDataTypeMapper getMapper(ColumnDataType aType, ColumnTargetDataType aTargetType)
    {
        if (aTargetType == ColumnTargetDataType.UNKNOWN)
        {
            return NO_MAPPER;
        }
        if (aTargetType == ColumnTargetDataType.OTHER)
        {
            LOGGER.log(Level.WARNING, "Target Type OTHER is not supported!");
            return NO_MAPPER;
        }

        if (aTargetType == ColumnTargetDataType.INTEGER)
        {
            if (aType == ColumnDataType.DATETIME)
            {
                return new DateTimeMapper();
            }
            if (aType == ColumnDataType.TIME)
            {
                return new TimeMapper();
            }
            if (aType == ColumnDataType.DATE)
            {
                return new DateMapper();
            }

            LOGGER.log(Level.WARNING,
                    "Mapping from dataType={0} to targetDataType={1} is not really supported!",
                    aType, aTargetType);
            // J2: store an explicit targetDataType="integer" column as floating point too, so a
            // non-conformant decimal value is not truncated. Paired with the providers'
            // getTypeFor(INTEGER) -> DOUBLE so the value flows through the DOUBLE column path.
            return new DecimalMapper();

        }

        if (aTargetType == ColumnTargetDataType.DECIMAL)
        {
            if (aType != ColumnDataType.DECIMAL)
            {
                LOGGER.log(Level.WARNING,
                        "Mapping from dataType={0} to targetDataType={1} is not really supported!",
                        aType, aTargetType);
            }
            return new DecimalMapper();
        }

        LOGGER.log(Level.WARNING,
                "Mapping from dataType={0} to targetDataType={1} is not supported!", aType,
                aTargetType);

        return NO_MAPPER;
    }


    /**
     * Returns an inverse mapper that converts a numeric Unix-epoch (1970-01-01 UTC) value back to
     * an ISO 8601 string. Used on export from R-sourced columns ({@code Date} / {@code POSIXct})
     * whose values are days/seconds since the Unix epoch — distinct from the SAS epoch the standard
     * {@link #getMapper(ColumnDataType, ColumnTargetDataType)} mappers assume.
     *
     * <p>
     * Only {@link ColumnDataType#DATE} and {@link ColumnDataType#DATETIME} are supported; any other
     * type returns the no-op mapper.
     * </p>
     *
     * @param aType
     *            the logical type, expected to be {@link ColumnDataType#DATE} or
     *            {@link ColumnDataType#DATETIME}.
     * @return a Unix-epoch inverse mapper.
     */
    public IDataTypeMapper getUnixEpochMapper(ColumnDataType aType)
    {
        if (aType == ColumnDataType.DATE)
        {
            return new UnixDateMapper();
        }
        if (aType == ColumnDataType.DATETIME)
        {
            return new UnixDateTimeMapper();
        }
        return NO_MAPPER;
    }


    /**
     * PACK I S10: the whole seconds of a value and the nanoseconds of its fraction, the fraction
     * rounded to the microsecond (SAS's own datetime precision, {@code DATETIME26.6}); a fraction
     * that rounds up to a whole second carries into it. Dataset-JSON's timing values are ISO 8601
     * strings, which carry a fraction — the mappers used to round to the second on the way out and
     * to drop the fraction on the way in.
     */
    private static long[] wholeSecondsAndNanos(double aSeconds)
    {
        long whole = (long) Math.floor(aSeconds);
        long micros = Math.round((aSeconds - whole) * 1_000_000d);
        if (micros >= 1_000_000L)
        {
            whole++;
            micros -= 1_000_000L;
        }
        return new long[]
        {
                whole, micros * 1000L
        };
    }


    /**
     * Seconds with a nanosecond fraction as the read side answers them: a {@link Long} when the
     * fraction is zero (as before S10), else a {@link Double}.
     */
    private static Object withFraction(long aSeconds, int aNanos)
    {
        if (aNanos == 0)
        {
            return aSeconds;
        }
        return aSeconds + aNanos / 1e9;
    }

    /**
     * A default implementation that does not perform any mapping and simply returns the given
     * value.
     */
    private static final class NoMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            return aValue;
        }
    }


    /**
     * Expect a ISO 8601 formatted datetime like <b><code>yyyy-MM-dd'T'HH:mm:ss</code></b> and maps
     * to a SAS datetime value.
     */
    private static final class DateTimeMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            try
            {
                String valStr = aValue.toString();

                // Q8: ISO 8601 permits an offset, and the spec permits it here. Parsing with
                // LocalDateTime.parse rejected one, and the catch below turned that into a MISSING
                // value with no warning — so "2025-06-15T10:30:00Z" silently became no data at
                // all. It is now read and converted to STORAGE_ZONE, which is where a naive value
                // already sits, so the two are comparable.
                TemporalAccessor parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(valStr,
                        OffsetDateTime::from, LocalDateTime::from);
                LocalDateTime localDateTime = parsed instanceof OffsetDateTime odt
                        ? odt.withOffsetSameInstant(STORAGE_ZONE).toLocalDateTime()
                        : LocalDateTime.from(parsed);
                // FC1-Q3: counted in SAS's calendar (no 29 February in 4000, 8000, ...); a date SAS
                // cannot hold throws a DateTimeParseException, caught below like any unparsable
                // value. S10: the fraction of a second rides along (a Double), a whole second
                // stays a Long.
                return withFraction(SasCalendar.toSasSecond(localDateTime),
                        localDateTime.get(ChronoField.NANO_OF_SECOND));
            }
            catch (Exception _)
            {
                return null;
            }
        }


        @Override
        public @Nullable Object mapValueFromTargetType(Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            if (!(aValue instanceof Number num))
            {
                return null;
            }
            double dn = num.doubleValue();
            if (Double.isNaN(dn) || Double.isInfinite(dn))
            {
                return null;
            }
            try
            {
                long[] wn = wholeSecondsAndNanos(dn);
                LocalDateTime ldt = SasCalendar.toLocalDateTime(wn[0]).withNano((int) wn[1]);
                // ISO_LOCAL_DATE_TIME always prints the seconds and only the fraction digits needed
                return ldt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            catch (Exception _)
            {
                return null;
            }
        }
    }


    /**
     * Expect a ISO 8601 formatted datetime like <b><code>yyyy-MM-dd'T'HH:mm:ss</code></b> and maps
     * to a SAS datetime value.
     */
    private static final class DateMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            try
            {
                String valStr = aValue.toString();

                // Q8: ISO_DATE accepts an optional zone designator, ISO_LOCAL_DATE does not, and
                // LocalDate.parse uses the latter — so "2025-06-15Z" was dropped to missing with
                // no warning. A designator on a date carries no instant to convert (there is no
                // time of day to shift), so the calendar date is taken as written; the point is
                // that the date is KEPT rather than discarded over a suffix.
                LocalDate date = LocalDate.parse(valStr, DateTimeFormatter.ISO_DATE);
                // FC1-Q3: SAS's calendar; 4000-02-29 (which it lacks) throws, caught below
                return SasCalendar.toSasDay(date);
            }
            catch (Exception _)
            {
                return null;
            }
        }


        @Override
        public @Nullable Object mapValueFromTargetType(Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            if (!(aValue instanceof Number num))
            {
                return null;
            }
            double dn = num.doubleValue();
            if (Double.isNaN(dn) || Double.isInfinite(dn))
            {
                return null;
            }
            try
            {
                // PN-C8: the day is the FLOOR of the value, as the browser's SAS date formats
                // render it (a time fraction never rounds into the next day; -0.5 is 1959-12-31)
                long sasDays = (long) Math.floor(dn);
                LocalDate date = SasCalendar.toLocalDate(sasDays);
                return date.format(DateTimeFormatter.ISO_LOCAL_DATE);
            }
            catch (Exception _)
            {
                return null;
            }
        }
    }


    /**
     * Expect a ISO 8601 formatted time like <b><code>HH:mm:ss</code></b> and maps to a SAS time
     * value.
     */
    private static final class TimeMapper implements IDataTypeMapper
    {

        private static final long SECONDS_PER_DAY = 24L * 60L * 60L;

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            try
            {
                // LocalTime.parse (ISO_LOCAL_TIME) accepts HH:mm, HH:mm:ss and fractional seconds
                // (HH:mm:ss.SSS); the fraction is kept (PACK I S10 — it was dropped while
                // mapValueFromTargetType could only write whole seconds). The old
                // split(":")+parseInt path threw NumberFormatException on fractional seconds and
                // silently returned null (data loss).
                //
                // Q8: ISO 8601 permits an offset on a TIME too ("10:30:00Z", "10:30:00+02:00"),
                // and ISO_LOCAL_TIME rejects one — the same silent drop as DateTimeMapper's, one
                // type over. Offsets are normalised to the same STORAGE_ZONE, so a time and a
                // datetime in the same file agree about what "the zone" means.
                //
                // ⚠ A second-of-day cannot carry a day wrap: 00:30+02:00 is 22:30 UTC on the
                // PREVIOUS day, and an OffsetTime has no date to move. The wrapped clock time is
                // therefore the only representable answer, and it is what SAS stores too — a SAS
                // time is a second-of-day, not an instant.
                TemporalAccessor parsed = DateTimeFormatter.ISO_TIME.parseBest(aValue.toString(),
                        OffsetTime::from, LocalTime::from);
                LocalTime localTime = parsed instanceof OffsetTime ot
                        ? ot.withOffsetSameInstant(STORAGE_ZONE).toLocalTime()
                        : LocalTime.from(parsed);
                return withFraction(localTime.toSecondOfDay(),
                        localTime.get(ChronoField.NANO_OF_SECOND));
            }
            catch (DateTimeException _)
            {
                return null;
            }
        }


        @Override
        public @Nullable Object mapValueFromTargetType(Object aValue)
        {
            if (aValue == null)
            {
                return null;
            }
            if (!(aValue instanceof Number num))
            {
                return null;
            }
            double dn = num.doubleValue();
            if (Double.isNaN(dn) || Double.isInfinite(dn))
            {
                return null;
            }
            try
            {
                long[] wn = wholeSecondsAndNanos(dn);
                // Wrap into a single day so that out-of-range values still produce a valid HH:mm:ss
                long sod = ((wn[0] % SECONDS_PER_DAY) + SECONDS_PER_DAY) % SECONDS_PER_DAY;
                return LocalTime.ofSecondOfDay(sod).withNano((int) wn[1])
                        .format(DateTimeFormatter.ISO_LOCAL_TIME);
            }
            catch (Exception _)
            {
                return null;
            }
        }
    }


    /**
     * Inverse-only mapper for R {@code Date} columns: numeric value is days since the Unix epoch
     * (1970-01-01). The forward direction is intentionally not implemented; this mapper is only
     * used on export.
     */
    private static final class UnixDateMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            // Not used on the read side: DSJ never carries Unix-epoch encoded dates.
            return aValue;
        }


        @Override
        public @Nullable Object mapValueFromTargetType(Object aValue)
        {
            if (!(aValue instanceof Number num))
            {
                return null;
            }
            double dn = num.doubleValue();
            if (Double.isNaN(dn) || Double.isInfinite(dn))
            {
                return null;
            }
            try
            {
                // PN-C8: floor, like the SAS-epoch DateMapper above
                long unixDays = (long) Math.floor(dn);
                return LocalDate.ofEpochDay(unixDays).format(DateTimeFormatter.ISO_LOCAL_DATE);
            }
            catch (Exception _)
            {
                return null;
            }
        }
    }


    /**
     * Inverse-only mapper for R {@code POSIXct}/{@code POSIXt} columns: numeric value is seconds
     * since the Unix epoch (1970-01-01 UTC). Output is rendered in UTC; any tzdata attribute on the
     * source column is intentionally dropped because the DSJ integer-target representation does not
     * preserve a timezone.
     */
    private static final class UnixDateTimeMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            return aValue;
        }


        @Override
        public @Nullable Object mapValueFromTargetType(Object aValue)
        {
            if (!(aValue instanceof Number num))
            {
                return null;
            }
            double dn = num.doubleValue();
            if (Double.isNaN(dn) || Double.isInfinite(dn))
            {
                return null;
            }
            try
            {
                long[] wn = wholeSecondsAndNanos(dn);
                return LocalDateTime.ofEpochSecond(wn[0], (int) wn[1], STORAGE_ZONE)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            catch (Exception _)
            {
                return null;
            }
        }
    }


    /**
     * Try to map from a String to a Double value. This mapper supports {@link String}s and
     * {@link Number}s.
     */
    private static final class DecimalMapper implements IDataTypeMapper
    {

        @Override
        public @Nullable Object mapValueToTargetType(@Nullable Object aValue)
        {
            if (aValue instanceof Number num)
            {
                // return the number as Double.
                return num.doubleValue();
            }
            if (aValue == null)
            {
                // map a null to Doube.NaN
                return Double.NaN;
            }
            // ⭐ Dataset-JSON's dataType note: "When a thousand separator is used in a decimal
            // represented as string, the comma is used." Until 2026-09-21 this path had NO comma
            // handling at all, so a spec-legal "1,234.5" threw and the cell degraded to missing --
            // the conformant file was the one that lost data. ThousandSeparators judges the comma
            // context only and leaves everything else to Double.valueOf, so the forms that parse
            // today keep parsing. A misplaced comma is a FORMAT VIOLATION, not a value to guess
            // at (owner, 2026-09-21), and degrades exactly as any other unparseable value does.
            String raw = aValue.toString();
            String withoutSeparators = ThousandSeparators.strip(raw);
            if (withoutSeparators == null)
            {
                // Recorded at TRACE for the same reason the catch below is: a silently dropped
                // value must not be entirely invisible.
                LOGGER.log(Level.TRACE,
                        "rejected a decimal whose comma is not a thousands" + " separator: " + raw);
                return Double.NaN;
            }
            try
            {
                // try to parse the string into a Double.
                return Double.valueOf(withoutSeparators);
            }
            catch (Exception ex)
            {
                // return Double.NaN in case of any parsing error.
                LOGGER.log(Level.TRACE, ex);
                return Double.NaN;
            }
        }
    }

}

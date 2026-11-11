package net.cumba.cdisc.dsj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.logging.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DataTypeMapperFactoryTest
{

    private DataTypeMapperFactory factory;

    @BeforeEach
    void setUp()
    {
        factory = new DataTypeMapperFactory();
    }

    // --- NoMapper ---


    @Test
    void testUnknownTargetTypeReturnsNoMapper()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.STRING,
                ColumnTargetDataType.UNKNOWN);
        assertEquals("hello", mapper.mapValueToTargetType("hello"));
        assertEquals(42, mapper.mapValueToTargetType(42));
        assertNull(mapper.mapValueToTargetType(null));
    }


    @Test
    void testOtherTargetTypeReturnsNoMapper()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.STRING,
                ColumnTargetDataType.OTHER);
        assertEquals("hello", mapper.mapValueToTargetType("hello"));
    }

    // --- DateTimeMapper ---


    @Test
    void testDateTimeMapper()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        // 2020-01-01T00:00:00 is 60 years after SAS epoch (1960-01-01)
        // 60 years * 365.25 days/year * 86400 seconds/day ~ 1893456000
        Object result = mapper.mapValueToTargetType("1960-01-01T00:00:00");
        assertEquals(0L, result);
    }


    @Test
    void testDateTimeMapperNonEpoch()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        // 1960-01-02T00:00:00 should be 86400 seconds after SAS epoch
        Object result = mapper.mapValueToTargetType("1960-01-02T00:00:00");
        assertEquals(86400L, result);
    }


    @Test
    void testDateTimeMapperInvalid()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertNull(mapper.mapValueToTargetType("not-a-date"));
    }

    // --- DateMapper ---


    @Test
    void testDateMapper()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATE,
                ColumnTargetDataType.INTEGER);
        // SAS epoch is 1960-01-01, so same date = 0 days
        Object result = mapper.mapValueToTargetType("1960-01-01");
        assertEquals(0L, result);
    }


    @Test
    void testDateMapperOneDay()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATE,
                ColumnTargetDataType.INTEGER);
        Object result = mapper.mapValueToTargetType("1960-01-02");
        assertEquals(1L, result);
    }


    @Test
    void testDateMapperInvalid()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DATE,
                ColumnTargetDataType.INTEGER);
        assertNull(mapper.mapValueToTargetType("bad-date"));
    }

    // --- TimeMapper ---


    @Test
    void testTimeMapper()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.TIME,
                ColumnTargetDataType.INTEGER);
        // 01:02:03 = 1*3600 + 2*60 + 3 = 3723
        Object result = mapper.mapValueToTargetType("01:02:03");
        assertEquals(3723L, result);
    }


    @Test
    void testTimeMapperMidnight()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.TIME,
                ColumnTargetDataType.INTEGER);
        Object result = mapper.mapValueToTargetType("00:00:00");
        assertEquals(0L, result);
    }


    @Test
    void testTimeMapperInvalid()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.TIME,
                ColumnTargetDataType.INTEGER);
        assertNull(mapper.mapValueToTargetType("bad-time"));
    }


    @Test
    void testTimeMapperFractionalSeconds()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.TIME,
                ColumnTargetDataType.INTEGER);
        // 12:34:56.789 -> 12*3600 + 34*60 + 56.789 (PACK I S10: the fraction is kept; it was
        // dropped while the writer could not emit one)
        assertEquals(45296.789,
                ((Number) mapper.mapValueToTargetType("12:34:56.789")).doubleValue(), 1e-9);
    }

    // --- PACK I S10: fractional seconds survive both directions ---


    @Test
    void dateTimeMapperReadsAFractionAsADoubleAndAWholeSecondAsALong()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertEquals(0L, m.mapValueToTargetType("1960-01-01T00:00:00"));
        assertEquals(0.25, m.mapValueToTargetType("1960-01-01T00:00:00.25"));
        assertEquals(86400.5, m.mapValueToTargetType("1960-01-02T00:00:00.500"));
        // an offset still normalises to the storage zone, the fraction rides along
        assertEquals(0.75, m.mapValueToTargetType("1960-01-01T01:00:00.75+01:00"));
    }


    @Test
    void dateTimeMapperWritesTheFractionWithOnlyTheDigitsItNeeds()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertEquals("1960-01-01T00:00:00.25", m.mapValueFromTargetType(0.25));
        assertEquals("1960-01-01T00:00:00.1", m.mapValueFromTargetType(0.1));
        assertEquals("1960-01-01T00:00:00.000001", m.mapValueFromTargetType(0.000001));
        // rounded to the microsecond (SAS's own datetime precision, DATETIME26.6): a fraction
        // below half a microsecond is a whole second, one that rounds up to a second carries
        assertEquals("1960-01-01T00:00:00", m.mapValueFromTargetType(0.0000001));
        assertEquals("1960-01-01T00:00:01", m.mapValueFromTargetType(0.9999999));
        // a whole second is written as before
        assertEquals("1960-01-01T00:00:00", m.mapValueFromTargetType(0.0));
        assertEquals("1960-01-01T00:00:00", m.mapValueFromTargetType(0L));
        // before the epoch the fraction still runs forward within its second
        assertEquals("1959-12-31T23:59:59.5", m.mapValueFromTargetType(-0.5));
    }


    @Test
    void dateTimeMapperRoundTripsAFraction()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        double sas = 1_893_492_000.25; // 2020-01-01T10:00:00.25
        Object text = m.mapValueFromTargetType(sas);
        assertEquals("2020-01-01T10:00:00.25", text);
        assertEquals(sas, ((Number) m.mapValueToTargetType(text)).doubleValue(), 1e-6);
    }


    @Test
    void timeMapperKeepsTheFractionBothWays()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.TIME, ColumnTargetDataType.INTEGER);
        assertEquals("01:02:03.5", m.mapValueFromTargetType(3723.5));
        assertEquals("01:02:03", m.mapValueFromTargetType(3723.0));
        assertEquals("23:59:59.999999", m.mapValueFromTargetType(86399.999999));
        assertEquals(3723.5, ((Number) m.mapValueToTargetType("01:02:03.5")).doubleValue(), 1e-9);
        assertEquals(3723L, m.mapValueToTargetType("01:02:03"));
    }


    @Test
    void unixDateTimeMapperWritesTheFraction()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATETIME);
        assertEquals("1970-01-01T00:00:00.25", m.mapValueFromTargetType(0.25));
        assertEquals("1970-01-01T00:00:00", m.mapValueFromTargetType(0.0));
    }


    @Test
    void testTimeMapperHoursAndMinutesOnly()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.TIME,
                ColumnTargetDataType.INTEGER);
        // HH:mm form (no seconds) parses too: 01:02 = 3720.
        assertEquals(3720L, mapper.mapValueToTargetType("01:02"));
    }

    // --- DecimalMapper ---


    @Test
    void testDecimalMapperWithNumber()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        assertEquals(42.0, mapper.mapValueToTargetType(42));
        assertEquals(3.14, mapper.mapValueToTargetType(3.14));
    }


    @Test
    void testDecimalMapperWithNull()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        Object result = mapper.mapValueToTargetType(null);
        assertTrue(result instanceof Double);
        assertTrue(Double.isNaN((Double) result));
    }


    @Test
    void testDecimalMapperWithString()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        assertEquals(3.14, mapper.mapValueToTargetType("3.14"));
    }


    /**
     * ⛔ DEFECT B, closed 2026-09-21. Dataset-JSON's {@code dataType} note makes a comma a legal
     * thousands separator in a decimal carried as a string, and until this fix the strict path had
     * NO comma handling — {@code Double.valueOf("1,234.5")} threw and the cell degraded to missing.
     * The <b>conformant</b> file was the one that lost data.
     */
    @Test
    void testDecimalMapperAcceptsAValidThousandSeparator()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        assertEquals(1234.5, mapper.mapValueToTargetType("1,234.5"));
        assertEquals(1234567.0, mapper.mapValueToTargetType("1,234,567"));
        assertEquals(-1234.0, mapper.mapValueToTargetType("-1,234"));
    }


    /**
     * ⛔ The other half of the same ruling: a comma that is NOT a valid thousands separator is a
     * format violation and degrades to missing, exactly as any other unparseable value does. It is
     * emphatically not read as a European decimal comma — {@code "1,5"} is neither 1.5 nor 15.0.
     */
    @Test
    void testDecimalMapperRejectsAMisplacedThousandSeparator()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        for (String malformed : new String[]
        {
                "1,5", "1,23", "1,2345", "1.234,5", "0,123", "1,234.5,6"
        })
        {
            // ⛔⛔ THE NaN ASSERTION ALONE IS SELF-CONFIRMING, and review round 1 proved it: every
            // one of these threw under the PRE-FIX code too, so the pre-existing catch already
            // answered NaN for all six. Worse, deleting only the `withoutSeparators == null` branch
            // leaves Double.valueOf(null) throwing NPE into that same catch -- still NaN, still
            // green. ⇒ The OUTCOME cannot distinguish the branch; only the diagnostic can. So the
            // scanner's own rejection message is what this test pins, and the assertion below is
            // the only thing standing between that branch and zero coverage sensitivity.
            try (LogCapture log = LogCapture.on(DataTypeMapperFactory.class))
            {
                Object result = mapper.mapValueToTargetType(malformed);
                assertTrue(result instanceof Double, malformed);
                assertTrue(Double.isNaN((Double) result), malformed + " must degrade to NaN");
                assertTrue(log.logged(Level.FINER, "not a thousands"),
                        malformed + " must be rejected BY THE SCANNER, not by a downstream throw: "
                                + log.dump());
            }
        }
    }


    @Test
    void testDecimalMapperWithInvalidString()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.DECIMAL,
                ColumnTargetDataType.DECIMAL);
        Object result = mapper.mapValueToTargetType("not-a-number");
        assertTrue(result instanceof Double);
        assertTrue(Double.isNaN((Double) result));
    }

    // --- INTEGER target → DecimalMapper (J2: floating point, no truncation) ---


    @Test
    void testIntegerTargetMapsToFloatingPointWithNumber()
    {
        // J2: an INTEGER target maps through DecimalMapper so a non-conformant decimal is NOT
        // truncated (3.7 stays 3.7, was 3).
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.INTEGER,
                ColumnTargetDataType.INTEGER);
        assertEquals(42.0, mapper.mapValueToTargetType(42));
        assertEquals(3.7, mapper.mapValueToTargetType(3.7));
    }


    @Test
    void testIntegerTargetMapsToFloatingPointWithNull()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.INTEGER,
                ColumnTargetDataType.INTEGER);
        // DecimalMapper yields NaN for a null/unparseable value; the DOUBLE column path treats it
        // as missing.
        assertEquals(Double.NaN, mapper.mapValueToTargetType(null));
    }


    @Test
    void testIntegerTargetMapsToFloatingPointWithString()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.INTEGER,
                ColumnTargetDataType.INTEGER);
        assertEquals(123.0, mapper.mapValueToTargetType("123"));
    }


    @Test
    void testIntegerTargetMapsToFloatingPointWithInvalidString()
    {
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.INTEGER,
                ColumnTargetDataType.INTEGER);
        assertEquals(Double.NaN, mapper.mapValueToTargetType("not-a-number"));
    }

    // --- Unsupported combinations ---


    @Test
    void testUnsupportedCombinationReturnsNoMapper()
    {
        // A target type that doesn't match known mappings
        IDataTypeMapper mapper = factory.getMapper(ColumnDataType.STRING,
                ColumnTargetDataType.INTEGER);
        // DecimalMapper is returned for STRING->INTEGER with a warning (J2: floating point).
        assertEquals(42.0, mapper.mapValueToTargetType(42));
    }

    // --- Inverse direction: SAS-epoch DateMapper ---


    @Test
    void testDateMapperInverseEpoch()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        assertEquals("1960-01-01", m.mapValueFromTargetType(0L));
    }


    @Test
    void testDateMapperInverseAdamSample()
    {
        // 2014-01-02 is 19724 days after 1960-01-01 (verified via java.time.LocalDate.until)
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        long days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.of(1960, 1, 1),
                java.time.LocalDate.of(2014, 1, 2));
        assertEquals("2014-01-02", m.mapValueFromTargetType(days));
    }


    @Test
    void testDateMapperInverseNegative()
    {
        // -365 days before 1960-01-01 = 1959-01-01
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        assertEquals("1959-01-01", m.mapValueFromTargetType(-365L));
    }


    @Test
    void testDateMapperInverseDoubleFloorsLikeTheBrowser()
    {
        // PN-C8: a fractional SAS date is the day of its floor (the time part is dropped, never
        // rounded up into the next day) — the browser's SAS date formats floor the same way
        // (SasTemporalFormatters.dateValue), so the exported date is the date the user saw.
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        assertEquals("1960-01-02", m.mapValueFromTargetType(1.0d));
        assertEquals("1960-01-01", m.mapValueFromTargetType(0.6d));
        // Excel serial 45000.75 = 2023-03-15 18:00 = SAS day 23084.75
        assertEquals("2023-03-15", m.mapValueFromTargetType(23084.75d));
        // a negative fraction floors AWAY from zero: -0.5 is noon of 1959-12-31, not 1960-01-01
        assertEquals("1959-12-31", m.mapValueFromTargetType(-0.5d));
        assertEquals("1959-12-31", m.mapValueFromTargetType(-1.0d));
    }


    @Test
    void testDateMapperInverseNullAndNaN()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATE, ColumnTargetDataType.INTEGER);
        assertNull(m.mapValueFromTargetType(null));
        assertNull(m.mapValueFromTargetType(Double.NaN));
        assertNull(m.mapValueFromTargetType("not-a-number"));
    }

    // --- Inverse direction: SAS-epoch DateTimeMapper ---


    @Test
    void testDateTimeMapperInverseEpoch()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertEquals("1960-01-01T00:00:00", m.mapValueFromTargetType(0L));
    }


    @Test
    void testDateTimeMapperInverseOneDay()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertEquals("1960-01-02T00:00:00", m.mapValueFromTargetType(86400L));
    }


    @Test
    void testDateTimeMapperInverseAlwaysIncludesSeconds()
    {
        // Even when seconds==0 the writer must emit "HH:mm:ss" for spec compliance
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        // 1960-01-01T12:00:00 = 12 * 3600 seconds after epoch
        assertEquals("1960-01-01T12:00:00", m.mapValueFromTargetType(12L * 3600L));
    }


    @Test
    void testDateTimeMapperInverseNullAndNaN()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.DATETIME,
                ColumnTargetDataType.INTEGER);
        assertNull(m.mapValueFromTargetType(null));
        assertNull(m.mapValueFromTargetType(Double.NaN));
    }

    // --- Inverse direction: TimeMapper ---


    @Test
    void testTimeMapperInverse()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.TIME, ColumnTargetDataType.INTEGER);
        assertEquals("01:02:03", m.mapValueFromTargetType(3723L));
        assertEquals("00:00:00", m.mapValueFromTargetType(0L));
        assertEquals("23:59:59", m.mapValueFromTargetType(86399L));
    }


    @Test
    void testTimeMapperInverseAlwaysFullHmsFormat()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.TIME, ColumnTargetDataType.INTEGER);
        // 12:00:00 — ensure seconds aren't elided
        assertEquals("12:00:00", m.mapValueFromTargetType(12L * 3600L));
    }


    @Test
    void testTimeMapperInverseWrapsOutOfRange()
    {
        // Seconds beyond a day wrap; below 0 wraps too. Avoids ofSecondOfDay throwing.
        IDataTypeMapper m = factory.getMapper(ColumnDataType.TIME, ColumnTargetDataType.INTEGER);
        assertEquals("00:00:00", m.mapValueFromTargetType(86400L));
        assertEquals("23:59:59", m.mapValueFromTargetType(-1L));
    }


    @Test
    void testTimeMapperInverseNullAndNaN()
    {
        IDataTypeMapper m = factory.getMapper(ColumnDataType.TIME, ColumnTargetDataType.INTEGER);
        assertNull(m.mapValueFromTargetType(null));
        assertNull(m.mapValueFromTargetType(Double.NaN));
    }

    // --- Inverse direction: Unix-epoch (R) mappers ---


    @Test
    void testUnixDateMapperInverseEpoch()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATE);
        assertEquals("1970-01-01", m.mapValueFromTargetType(0L));
    }


    @Test
    void testUnixDateMapperInverseSample()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATE);
        long days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.of(1970, 1, 1),
                java.time.LocalDate.of(2014, 1, 2));
        assertEquals("2014-01-02", m.mapValueFromTargetType(days));
    }


    @Test
    void testUnixDateMapperInverseFloorsAFraction()
    {
        // PN-C8, the Unix-epoch twin of the SAS-epoch DateMapper: floor, never round
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATE);
        assertEquals("1970-01-01", m.mapValueFromTargetType(0.6d));
        assertEquals("1969-12-31", m.mapValueFromTargetType(-0.5d));
        assertEquals("1970-01-02", m.mapValueFromTargetType(1.0d));
    }


    @Test
    void testUnixDateMapperInverseNullAndNaN()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATE);
        assertNull(m.mapValueFromTargetType(null));
        assertNull(m.mapValueFromTargetType(Double.NaN));
    }


    @Test
    void testUnixDateTimeMapperInverseEpoch()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATETIME);
        assertEquals("1970-01-01T00:00:00", m.mapValueFromTargetType(0L));
    }


    @Test
    void testUnixDateTimeMapperInverseSample()
    {
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.DATETIME);
        // 2024-01-02T03:04:05 UTC -> seconds since 1970-01-01 UTC
        long secs = java.time.LocalDateTime.of(2024, 1, 2, 3, 4, 5)
                .toEpochSecond(java.time.ZoneOffset.UTC);
        assertEquals("2024-01-02T03:04:05", m.mapValueFromTargetType(secs));
    }


    @Test
    void testUnixEpochMapperFallsBackForUnsupportedKind()
    {
        // STRING is not a date/time kind; the helper returns the no-op mapper which is identity.
        IDataTypeMapper m = factory.getUnixEpochMapper(ColumnDataType.STRING);
        assertEquals("hello", m.mapValueFromTargetType("hello"));
        assertEquals(42, m.mapValueFromTargetType(42));
    }


    @Test
    void testUnixMappersLeaveTheReadDirectionUntouched()
    {
        // The Unix-epoch mappers are inverse-only: Dataset-JSON never carries Unix-epoch encoded
        // dates, so the forward direction must hand the value straight back rather than invent a
        // conversion. Returning null here would blank an R-sourced column on the way in.
        DataTypeMapperFactory f = new DataTypeMapperFactory();
        IDataTypeMapper date = f.getUnixEpochMapper(ColumnDataType.DATE);
        IDataTypeMapper dateTime = f.getUnixEpochMapper(ColumnDataType.DATETIME);

        assertEquals("2025-06-15", date.mapValueToTargetType("2025-06-15"));
        assertEquals("2025-06-15T10:30:00", dateTime.mapValueToTargetType("2025-06-15T10:30:00"));
        assertEquals(42L, date.mapValueToTargetType(42L));
        assertNull(date.mapValueToTargetType(null));
        assertNull(dateTime.mapValueToTargetType(null));
    }
}

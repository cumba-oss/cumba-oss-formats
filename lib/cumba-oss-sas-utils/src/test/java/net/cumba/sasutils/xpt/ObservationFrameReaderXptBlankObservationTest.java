package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.cumba.sasutils.Observation;
import org.junit.jupiter.api.Test;

/**
 * An observation whose values are all blank is a row, not record padding - except in the one place
 * TS-140 puts padding.
 *
 * <p>
 * Oracle: the XPORT v5 record layout (TS-140). "All transport data set records are 80 bytes in
 * length. If there is not sufficient data to reach 80 bytes, then a record is padded with ASCII
 * blanks to 80 bytes", and of the data records: "There is ASCII blank padding at the end of the
 * last record if necessary. There is no special trailing record." So padding is shorter than one
 * record and lies inside the member's LAST record. A character observation whose values are all
 * missing is also nothing but ASCII blanks, and the reader used to end the member at the first such
 * observation wherever it sat - silently dropping it and every row after it (XPT stores no row
 * count, so nothing downstream could notice).
 * </p>
 *
 * <p>
 * The fixtures in {@code blank-observations/} are generated from that record layout by the
 * {@code generate-blank-observation-fixtures.py} beside them - synthetic, all-character values, not
 * this product's writer. The expected row counts were cross-checked against three independent
 * readers: ReadStat (via {@code haven::read_xpt} 2.5.5 and {@code pyreadstat.read_xport} 1.3.7) and
 * R's {@code foreign::read.xport} 0.8.91. They agree with every count asserted here except where
 * noted on a test: ReadStat drops every trailing blank row, does not always stop at a member
 * boundary and reads only the first member of the wide two-member fixtures. pandas is not a usable
 * witness for counts: for observations of up to 80 bytes its {@code _record_count} subtracts every
 * 8-byte-aligned group of blanks in the file's last 80 bytes as "padding", so it undercounts any
 * such file whose last card holds blanks.
 * </p>
 */
class ObservationFrameReaderXptBlankObservationTest
{

    private static final List<String> BLANK = List.of("", "");

    private static File fixture(String aName)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/blank-observations/" + aName);
    }


    /** 30-byte observations, the first one blank. All three readers: 4 rows. */
    @Test
    void aBlankFirstObservationIsARow() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_first.xpt");

        assertEquals(List.of(BLANK, List.of("2", "second"), List.of("3", "third"),
                List.of("4", "fourth")), rows);
    }


    /** 30-byte observations, the second one blank. All three readers: 4 rows. */
    @Test
    void aBlankObservationMidMemberIsARow() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_mid.xpt");

        assertEquals(List.of(List.of("1", "first"), BLANK, List.of("3", "third"),
                List.of("4", "fourth")), rows);
    }


    /**
     * 20-byte observations, rows 3 and 4 blank and filling the first data record exactly to its
     * end; row 5 starts the next record. Only the bytes past the record boundary show the blank
     * frames are rows, so the reader looks past the boundary - and row 5 coming back intact shows
     * it gave those bytes back. All three readers: 5 rows.
     */
    @Test
    void blankObservationsRunningToARecordEndAreRowsWhenDataFollows() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_run_to_record_end.xpt");

        assertEquals(List.of(List.of("1", "first"), List.of("2", "second"), BLANK, BLANK,
                List.of("5", "fifth")), rows);
    }


    /**
     * 75-byte observations, 3 rows in 225 bytes padded to 240; the blank last row occupies
     * {@code [150, 225)}. It starts in the second of the three records, so it holds bytes before
     * any padding could begin: a row. {@code foreign::read.xport} agrees (3). ReadStat reports 2,
     * because it drops trailing blank rows wherever they start - the one single-member count here
     * on which it disagrees with the record layout.
     */
    @Test
    void aBlankLastObservationStartingBeforeTheLastRecordIsARow() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_last_straddling.xpt");

        assertEquals(List.of(List.of("1", "first"), List.of("2", "second"), BLANK), rows);
    }


    /**
     * 20-byte observations, 3 rows in 60 bytes padded to 80, the last row blank. That file is byte
     * for byte the same as a 2-row member padded with 40 blanks, so the bytes cannot say which one
     * was written. Read as padding: 2 rows. This is pinned because it is the documented behaviour
     * of both the layout and the reference reader, not because it recovers the row - TS-140 allows
     * blank padding at the end of the last record and gives no row count, and ReadStat
     * ({@code haven}, {@code pyreadstat}) and {@code foreign::read.xport} all report 2.
     */
    @Test
    void aBlankLastObservationInsideTheLastRecordIsIndistinguishableFromPadding() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_last_in_final_record.xpt");

        assertEquals(List.of(List.of("1", "first"), List.of("2", "second")), rows);
    }


    /**
     * 40-byte observations, 4 rows = exactly two records, no padding at all; the last row's values
     * are short, so the last 80-byte card ends in 8-byte groups of blanks. The shape of
     * {@code suppdm.xpt} in the sdtm-big test data (pandas: 8999 rows, ReadStat: 9000). Every row
     * is kept. ReadStat and {@code foreign}: 4; pandas: 3.
     */
    @Test
    void blanksInsideTheLastCardOfAnUnpaddedSectionAreData() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("last_card_blank_tail.xpt");

        assertEquals(List.of(List.of("1", "first row text"), List.of("2", "second row text"),
                List.of("3", "third row text"), List.of("4", "x")), rows);
    }


    /**
     * Member ONE (16-byte observations, 3 rows, the second blank, 32 bytes of padding = two blank
     * frames before member TWO's header record) and member TWO (2 rows). The blank row is kept, the
     * two padding frames still end ONE at TWO's header record, and TWO starts where it should.
     * {@code foreign::read.xport}: 3 + 2. ReadStat does not stop at the member boundary (57 rows).
     */
    @Test
    void aBlankRowMidMemberIsKeptAndTheNextMemberStillStartsCleanly() throws IOException
    {
        LibraryXpt library = new ParserXpt().parseLibrary(fixture("blank_mid_twomembers.xpt"));
        assertEquals(List.of("ONE", "TWO"),
                library.getDatasets().stream().map(DatasetXpt::getName).toList());

        assertEquals(List.of(List.of("1", "one"), BLANK, List.of("3", "three")),
                rows(library.getDatasets().get(0)));
        assertEquals(List.of(List.of("A", "alpha"), List.of("B", "beta")),
                rows(library.getDatasets().get(1)));
    }


    /**
     * 20-byte observations, 4 rows = exactly one record, the last TWO blank. Byte for byte a 2-row
     * member padded with 40 blanks, so the whole trailing run of blank rows inside the last record
     * is read as padding - not only the final row. ReadStat and {@code foreign::read.xport}: 2.
     */
    @Test
    void aTrailingRunOfBlankObservationsInsideTheLastRecordIsReadAsPadding() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("blank_run_in_final_record.xpt");

        assertEquals(List.of(List.of("1", "first"), List.of("2", "second")), rows);
    }


    /**
     * 80-byte observations, 3 rows = exactly three records, no padding, the last row blank. Padding
     * is shorter than one record, so a blank frame of a whole record is never padding: the row is
     * kept. The boundary of the "observation shorter than a record" condition.
     * {@code foreign::read.xport}: 3; ReadStat 2 (it drops every trailing blank row).
     */
    @Test
    void aBlankLastObservationOfAWholeRecordIsARow() throws IOException
    {
        List<List<String>> rows = onlyMemberRows("obs80_blank_last.xpt");

        assertEquals(List.of(List.of("1", "first"), List.of("2", "second"), BLANK), rows);
    }


    /**
     * Member WIDE (1000-byte observations, 2 rows, no padding) and member SMALL (one row): all of
     * SMALL - its header records and its data - is 720 bytes, fewer than one WIDE observation, so
     * WIDE's last read comes back short and starts with SMALL's HEADER RECORD tag. That is the end
     * of WIDE's rows, not a truncated file. {@code foreign::read.xport}: 2 + 1; ReadStat (first
     * member only): 2.
     */
    @Test
    void aShortReadHoldingTheNextMembersHeaderTagEndsAWideMember() throws IOException
    {
        LibraryXpt library = new ParserXpt().parseLibrary(fixture("wide_then_small.xpt"));

        assertEquals(List.of(List.of("a1", "b1", "c1", "d1", "e1"),
                List.of("a2", "b2", "c2", "d2", "e2")), rows(library.getDatasets().get(0)));
        assertEquals(List.of(List.of("S1")), rows(library.getDatasets().get(1)));
    }


    /**
     * As above with one WIDE row padded by 40 blanks: the short read holds the padding, then
     * SMALL's tag. {@code foreign::read.xport}: 1 + 1; ReadStat (first member only): 1.
     */
    @Test
    void aShortReadHoldingPaddingAndTheNextMembersHeaderTagEndsAWideMember() throws IOException
    {
        LibraryXpt library = new ParserXpt().parseLibrary(fixture("wide_padded_then_small.xpt"));
        assertEquals(List.of("WIDE", "SMALL"),
                library.getDatasets().stream().map(DatasetXpt::getName).toList());

        assertEquals(List.of(List.of("a1", "b1", "c1", "d1", "e1")),
                rows(library.getDatasets().get(0)));
        assertEquals(List.of(List.of("S1")), rows(library.getDatasets().get(1)));
    }


    /**
     * Member TAGTXT (28-byte observations, 3 rows) whose second row has a blank ID and the TXT
     * value {@code "HEADER RECORD*******"}: the first non-blank byte of that observation starts the
     * header tag's text, at data offset 36. A header record starts an 80-byte record, so this is a
     * value, not member NEXT - the reader used to end TAGTXT there and drop rows 2 and 3 silently.
     * {@code foreign::read.xport}: 3 + 1; ReadStat does not stop at the member boundary (29 rows),
     * its first three rows being TAGTXT's.
     */
    @Test
    void theHeaderTagTextAsAValueInsideARecordIsARow() throws IOException
    {
        LibraryXpt library = new ParserXpt().parseLibrary(fixture("tag_text_in_row.xpt"));
        assertEquals(List.of("TAGTXT", "NEXT"),
                library.getDatasets().stream().map(DatasetXpt::getName).toList());

        assertEquals(List.of(List.of("1", "first"), List.of("", "HEADER RECORD*******"),
                List.of("3", "third")), rows(library.getDatasets().get(0)));
        assertEquals(List.of(List.of("N1")), rows(library.getDatasets().get(1)));
    }

    // ------------------------------------------------------------------ helpers


    private static List<List<String>> onlyMemberRows(String aFixture) throws IOException
    {
        LibraryXpt library = new ParserXpt().parseLibrary(fixture(aFixture));
        assertEquals(1, library.getDatasets().size(), "one member");
        return rows(library.getDatasets().get(0));
    }


    private static List<List<String>> rows(DatasetXpt aDataset) throws IOException
    {
        List<List<String>> rows = new ArrayList<>();
        try (Stream<Observation> stream = aDataset.streamObservations())
        {
            stream.forEach(o -> rows.add(
                    o.getValues().values().stream().map(v -> String.valueOf(v).strip()).toList()));
        }
        return rows;
    }
}

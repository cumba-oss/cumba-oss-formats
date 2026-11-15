package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.VariableType;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Every way the XPT reader detects a malformed or truncated file surfaces as an {@link IOException}
 * (owner ruling, 2026-10-21: "malformed XPT always fail as an I/O error"). The callers of
 * {@link ParserXpt#parseLibrary(File, boolean)} declare and catch {@code IOException}; an unchecked
 * exception from a bad file passed straight through them.
 *
 * <p>
 * The targeted tests each damage one field of a real fixture. Damage to the file layout fails the
 * parse; a NAMESTR record no reader can use fails only the opening of its member, while the listing
 * and the other members still read. The two sweeps damage every byte, and cut the file at every
 * length, of a three-member fixture: each damaged file must either read completely - metadata,
 * every lazily decoded header field, every observation - or fail with an {@code IOException}.
 * Observation reading goes through an {@code Iterator}, which cannot throw a checked exception, so
 * there an {@link IllegalStateException} whose cause is the {@code IOException} is the accepted
 * form. The {@code IOException} is an {@link XptFormatException}, or an {@link EOFException} when
 * the file ends inside a header record.
 * </p>
 */
class ParserXptMalformedInputTest
{

    private static final int RECORD = 80;

    private static final int NAMESTR = 140;

    private static final String NAMESTR_HEADER = "HEADER RECORD*******NAMESTR HEADER RECORD";

    @TempDir
    Path tmp;

    private static byte[] fixture(String aName) throws IOException
    {
        return Files.readAllBytes(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/" + aName).toPath());
    }


    private XptFormatException refused(byte[] aBytes) throws IOException
    {
        Path file = tmp.resolve("malformed.xpt");
        Files.write(file, aBytes);
        return assertThrows(XptFormatException.class,
                () -> new ParserXpt().parseLibrary(file.toFile()));
    }


    /**
     * A defect of one member's NAMESTR records (M1): the library still lists every member and the
     * other members read completely; only opening the damaged member fails, by each way of opening
     * it, with the defect the parser recorded.
     */
    private XptFormatException refusedMember(byte[] aBytes, int aMember) throws IOException
    {
        Path intactFile = tmp.resolve("intact.xpt");
        Files.write(intactFile, fixture("threemembers_unpadded.xpt"));
        LibraryXpt good = new ParserXpt().parseLibrary(intactFile.toFile());
        Path file = tmp.resolve("defective.xpt");
        Files.write(file, aBytes);
        LibraryXpt library = new ParserXpt().parseLibrary(file.toFile());

        assertEquals(good.getDatasets().stream().map(DatasetXpt::getName).toList(),
                library.getDatasets().stream().map(DatasetXpt::getName).toList());
        for (int m = 0; m < library.getDatasets().size(); m++)
        {
            DatasetXpt member = library.getDatasets().get(m);
            if (m != aMember)
            {
                assertNull(member.getDefect(), member.getName());
                member.requireReadable();
                assertEquals(rows(good.getDatasets().get(m), intactFile.toFile()),
                        rows(member, file.toFile()), member.getName());
            }
        }

        DatasetXpt damaged = library.getDatasets().get(aMember);
        String defect = damaged.getDefect();
        assertNotNull(defect, damaged.getName());
        XptFormatException opened = assertThrows(XptFormatException.class,
                damaged::requireReadable);
        assertEquals(defect, opened.getMessage());
        // a new exception per opening, the parser's as its cause
        assertEquals(defect,
                assertInstanceOf(XptFormatException.class, opened.getCause()).getMessage());
        assertNotSame(opened, assertThrows(XptFormatException.class, damaged::requireReadable));

        IllegalStateException streamed = assertThrows(IllegalStateException.class,
                () -> damaged.streamObservations(file.toFile()));
        assertEquals(defect,
                assertInstanceOf(XptFormatException.class, streamed.getCause()).getMessage());
        // the refused stream does not leak the handle it was given
        try (RandomAccessFileInputStream handle = library.getRandomAccessFileInputStream())
        {
            assertThrows(IllegalStateException.class, () -> damaged.streamObservations(handle));
            assertThrows(IOException.class, handle::read);
        }

        IllegalStateException iterated = assertThrows(IllegalStateException.class,
                () -> new ObservationIteratorXpt(damaged, StandardCharsets.US_ASCII,
                        InputStream.nullInputStream()));
        assertEquals(defect,
                assertInstanceOf(XptFormatException.class, iterated.getCause()).getMessage());
        return opened;
    }


    private LibraryXpt parsed(byte[] aBytes) throws IOException
    {
        Path file = tmp.resolve("wellformed.xpt");
        Files.write(file, aBytes);
        return new ParserXpt().parseLibrary(file.toFile());
    }


    /** The offset of the first NAMESTR record of the {@code aMember}-th member (0-based). */
    private static int firstNamestr(byte[] aBytes, int aMember)
    {
        String text = new String(aBytes, StandardCharsets.ISO_8859_1);
        int at = -1;
        for (int m = 0; m <= aMember; m++)
        {
            at = text.indexOf(NAMESTR_HEADER, at + 1);
        }
        assertTrue(at >= 0 && at % RECORD == 0, "NAMESTR header of member " + aMember);
        return at + RECORD;
    }


    private static void putShort(byte[] aBytes, int aAt, int aValue)
    {
        aBytes[aAt] = (byte) (aValue >> 8);
        aBytes[aAt + 1] = (byte) aValue;
    }


    @Test
    void aFileThatIsNotATransportFileIsRefused() throws IOException
    {
        byte[] bytes = "this is not a SAS transport file ".repeat(20)
                .getBytes(StandardCharsets.US_ASCII);

        IOException e = refused(bytes);
        assertTrue(e.getMessage().contains("library header"), e.getMessage());
    }


    /**
     * Every message in the chain is plain text: printable ASCII only, so no byte of the file - no
     * control character, no U+FFFD of an undecodable byte - reaches a message or a logged stack.
     */
    private static void assertPlainChain(Throwable aRefusal)
    {
        for (Throwable t = aRefusal; t != null; t = t.getCause())
        {
            String message = String.valueOf(t.getMessage());
            for (int i = 0; i < message.length(); i++)
            {
                char c = message.charAt(i);
                assertTrue(c >= 0x20 && c < 0x7F, "char U+%04X at %d of %s: %s".formatted((int) c,
                        i, t.getClass().getSimpleName(), message));
            }
        }
    }


    /**
     * UT-C7-2 (PLAN-databrowser-ui-test-campaign): a file of random bytes - the shape of any file
     * that is no transport file - is refused with a plain message. The struct reader's mismatch
     * text carried the bytes it found, decoded as text, into the message and its cause.
     */
    @Test
    void aFileOfRandomBytesIsRefusedWithAPlainMessage() throws IOException
    {
        byte[] bytes = new byte[3 * 1024];
        new Random(20_261_115L).nextBytes(bytes);

        XptFormatException e = refused(bytes);

        assertEquals("Not a SAS transport (XPT) file: the library header record is missing",
                e.getMessage());
        assertPlainChain(e);
    }


    /** A later record damaged by binary bytes: named with its offset, the message plain. */
    @Test
    void aMemberHeaderDamagedByBinaryBytesIsRefusedWithAPlainMessage() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        int member = memberHeader(bytes, 0);
        byte[] binary =
        {
                0x00, (byte) 0xFF, 0x1B, 0x07, (byte) 0xC3, 0x28, 0x0A, 0x0D
        };
        System.arraycopy(binary, 0, bytes, member, binary.length);

        XptFormatException e = refused(bytes);

        assertEquals("Not a well-formed XPT file: the member header record at byte " + member
                + " does not match the transport layout", e.getMessage());
        assertPlainChain(e);
    }


    @Test
    void aDamagedMemberHeaderRecordIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        int member = text.indexOf("MEMBER  HEADER RECORD");
        bytes[member] = 'X';

        IOException e = refused(bytes);
        assertTrue(e.getMessage().contains("member header"), e.getMessage());
    }


    @Test
    void aVariableCountThatIsNotANumberIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        int header = firstNamestr(bytes, 0) - RECORD;
        String record = new String(bytes, header, RECORD, StandardCharsets.US_ASCII);
        // the count is the second 5-digit field after the "!!!!!!!" run
        int count = header + record.indexOf("!!!!!!!") + 7 + 5;
        assertEquals("00002", new String(bytes, count, 5, StandardCharsets.US_ASCII));
        bytes[count + 3] = 'x';

        IOException e = refused(bytes);
        assertTrue(e.getMessage().contains("variable count"), e.getMessage());
    }


    @Test
    void aNamestrSizeThatIsNotANumberIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        String text = new String(bytes, 0, 400, StandardCharsets.US_ASCII);
        int size = text.indexOf("0140  ", text.indexOf("MEMBER  HEADER RECORD"));
        bytes[size + 2] = 'x';

        IOException e = refused(bytes);
        assertTrue(e.getMessage().contains("NAMESTR record size"), e.getMessage());
    }


    @Test
    void aVariableTypeOtherThanNumericOrCharacterIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        putShort(bytes, firstNamestr(bytes, 0), 3);

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("type"), e.getMessage());
    }


    @Test
    void aNumericVariableLongerThanEightBytesIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        putShort(bytes, firstNamestr(bytes, 0) + 4, 9);

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("length 9"), e.getMessage());
    }


    @Test
    void aNumericVariableWithoutALengthIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        putShort(bytes, firstNamestr(bytes, 0) + 4, 0);

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("length 0"), e.getMessage());
    }


    @Test
    void theShortestNumericAndCharacterLengthsAreAccepted() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        putShort(bytes, firstNamestr(bytes, 0) + 4, 1);
        putShort(bytes, firstNamestr(bytes, 2) + 4, 1);

        LibraryXpt library = parsed(bytes);
        assertEquals(1, library.getDatasets().get(0).getVariables().get(0).getLength().intValue());
        assertEquals(1, library.getDatasets().get(2).getVariables().get(0).getLength().intValue());
    }


    @Test
    void aCharacterVariableWithoutALengthIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        // member THIRD holds one 5-byte character column
        int namestr = firstNamestr(bytes, 2);
        assertEquals(2, ((bytes[namestr] & 0xFF) << 8) | (bytes[namestr + 1] & 0xFF));
        putShort(bytes, namestr + 4, 0);

        IOException e = refusedMember(bytes, 2);
        assertTrue(e.getMessage().contains("length 0"), e.getMessage());
    }


    @Test
    void aVariableNameThatOccursTwiceInAMemberIsRefused() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        int first = firstNamestr(bytes, 0);
        // nname is the 8 bytes at offset 8; member FIRST names its two columns VAL1 and VAL2
        assertEquals("VAL1    ", new String(bytes, first + 8, 8, StandardCharsets.US_ASCII));
        assertEquals("VAL2    ",
                new String(bytes, first + NAMESTR + 8, 8, StandardCharsets.US_ASCII));
        bytes[first + NAMESTR + 8 + 3] = '1';

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("VAL1"), e.getMessage());
    }


    @Test
    void variableNamesThatDifferOnlyInCaseAreTheSameName() throws IOException
    {
        // SAS variable names are case-insensitive: VAL1 and val1 name one variable
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        int second = firstNamestr(bytes, 0) + NAMESTR;
        System.arraycopy("val1".getBytes(StandardCharsets.US_ASCII), 0, bytes, second + 8, 4);

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("val1"), e.getMessage());
    }


    @Test
    void aMemberWithTwoDefectsCarriesTheFirst() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        // FIRST: VAL1 a numeric of 9 bytes, VAL2 of type 3
        putShort(bytes, firstNamestr(bytes, 0) + 4, 9);
        putShort(bytes, firstNamestr(bytes, 0) + NAMESTR, 3);

        IOException e = refusedMember(bytes, 0);
        assertTrue(e.getMessage().contains("variable 1 (VAL1)"), e.getMessage());
        assertTrue(e.getMessage().contains("length 9"), e.getMessage());
    }


    @Test
    void aDefectInTheSecondMemberLeavesTheListingAndTheFirstMemberReadable() throws IOException
    {
        // FIRST and SECOND only: the three-member fixture cut before THIRD's member header
        byte[] three = fixture("threemembers_unpadded.xpt");
        byte[] intact = Arrays.copyOf(three, memberHeader(three, 2));
        byte[] bytes = intact.clone();
        // SECOND names its columns A to E; "a" for B is A again (SAS names are case-insensitive),
        // the shape a writer with case-sensitive column names produces
        int b = firstNamestr(bytes, 1) + NAMESTR + 8;
        assertEquals("B       ", new String(bytes, b, 8, StandardCharsets.US_ASCII));
        bytes[b] = 'a';

        Path intactFile = tmp.resolve("intact.xpt");
        Files.write(intactFile, intact);
        List<List<@Nullable Object>> expected = rows(
                new ParserXpt().parseLibrary(intactFile.toFile()).getDatasets().get(0),
                intactFile.toFile());
        assertTrue(expected.size() > 1, "FIRST holds rows");

        Path file = tmp.resolve("second-defective.xpt");
        Files.write(file, bytes);
        LibraryXpt library = new ParserXpt().parseLibrary(file.toFile());

        assertEquals(List.of("FIRST", "SECOND"),
                library.getDatasets().stream().map(DatasetXpt::getName).toList());
        DatasetXpt first = library.getDatasets().get(0);
        assertEquals(expected, rows(first, file.toFile()));

        DatasetXpt second = library.getDatasets().get(1);
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> rows(second, file.toFile()));
        XptFormatException cause = assertInstanceOf(XptFormatException.class, e.getCause());
        assertTrue(cause.getMessage().contains("'a'"), cause.getMessage());
        assertNull(first.getDefect());
        assertEquals(second.getDefect(),
                assertThrows(XptFormatException.class, second::requireReadable).getMessage());
    }


    /** The values of every observation of {@code aMember}, in variable order. */
    private static List<List<@Nullable Object>> rows(DatasetXpt aMember, File aFile)
        throws IOException
    {
        List<List<@Nullable Object>> rows = new ArrayList<>();
        try (Stream<Observation> stream = aMember.streamObservations(aFile))
        {
            stream.forEach(o -> rows.add(
                    aMember.getVariables().stream().<@Nullable Object> map(o::getValue).toList()));
        }
        return rows;
    }


    /** The offset of the member header record of the {@code aMember}-th member (0-based). */
    private static int memberHeader(byte[] aBytes, int aMember)
    {
        String text = new String(aBytes, StandardCharsets.ISO_8859_1);
        int at = -1;
        for (int m = 0; m <= aMember; m++)
        {
            at = text.indexOf("HEADER RECORD*******MEMBER  HEADER RECORD", at + 1);
        }
        assertTrue(at >= 0 && at % RECORD == 0, "member header of member " + aMember);
        return at;
    }


    @Test
    void aMemberTimestampThatDoesNotParseIsAbsent() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        LibraryXpt good = parsed(bytes);
        String created = good.getDatasets().get(0).header.getCreatedString();
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        // the member's stamp, not the library header's (the first occurrence)
        int at = text.indexOf(created, text.indexOf("MEMBER  HEADER RECORD"));
        bytes[at] = 'x';

        // An unparseable stamp is absent (as in the SAS7BDAT reader), never a refusal: the
        // member's other stamp, the other members and the library's stamps still read.
        LibraryXpt library = parsed(bytes);
        DatasetXpt member = library.getDatasets().get(0);
        assertNull(member.getCreated());
        assertEquals(good.getDatasets().get(0).getModified(), member.getModified());
        assertEquals(good.getDatasets().get(1).getCreated(),
                library.getDatasets().get(1).getCreated());
        assertEquals(good.getCreated(), library.getCreated());
        assertEquals(good.getDatasets().size(), library.getDatasets().size());
    }


    @Test
    void aLibraryTimestampThatDoesNotParseIsAbsent() throws IOException
    {
        byte[] bytes = fixture("threemembers_unpadded.xpt");
        LibraryXpt good = parsed(bytes);
        // record 2 of the library header: SAS, SAS, SASLIB, version, os (8 bytes each), 24 blanks,
        // then the 16-byte created stamp
        bytes[RECORD + 64] = 'x';

        // Nothing reads the library's stamps; an unparseable one is absent, not a refusal.
        LibraryXpt library = parsed(bytes);
        assertNull(library.getCreated());
        assertEquals(good.getModified(), library.getModified());
        assertEquals(good.getDatasets().get(0).getCreated(),
                library.getDatasets().get(0).getCreated());
        assertEquals(good.getDatasets().size(), library.getDatasets().size());
    }


    @Test
    void everySingleByteCorruptionReadsCompletelyOrFailsAsAnIoException() throws IOException
    {
        byte[] original = fixture("threemembers_unpadded.xpt");
        List<String> wrong = new ArrayList<>();
        int[] refusals =
        {
                0
        };
        for (int mask : new int[]
        {
                0x01, 0x55
        })
        {
            for (int i = 0; i < original.length; i++)
            {
                byte[] bytes = original.clone();
                bytes[i] = (byte) (bytes[i] ^ mask);
                String failure = readCompletely(bytes, refusals);
                if (failure != null)
                {
                    wrong.add("byte " + i + " ^ 0x" + Integer.toHexString(mask) + ": " + failure);
                }
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " corruption(s) escaped as unchecked: "
                + wrong.subList(0, Math.min(20, wrong.size())));
        assertTrue(refusals[0] > 0, "no corruption was refused - the sweep tested nothing");
    }


    @Test
    void everyTruncationReadsCompletelyOrFailsAsAnIoException() throws IOException
    {
        byte[] original = fixture("threemembers_unpadded.xpt");
        List<String> wrong = new ArrayList<>();
        int[] refusals =
        {
                0
        };
        for (int length = 0; length < original.length; length++)
        {
            String failure = readCompletely(Arrays.copyOf(original, length), refusals);
            if (failure != null)
            {
                wrong.add("length " + length + ": " + failure);
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " truncation(s) escaped as unchecked: "
                + wrong.subList(0, Math.min(20, wrong.size())));
        assertTrue(refusals[0] > 0, "no truncation was refused - the sweep tested nothing");
    }


    /**
     * Reads {@code aBytes} the way a consumer does: the library, every header field that is decoded
     * on demand, and, for a member that opens ({@link DatasetXpt#requireReadable()}), its variables
     * and every observation.
     *
     * @return {@code null} when the file read completely or failed with an {@code IOException},
     *         else what escaped
     */
    private @Nullable String readCompletely(byte[] aBytes, int[] aRefusals) throws IOException
    {
        Path file = tmp.resolve("damaged.xpt");
        Files.write(file, aBytes);
        try
        {
            LibraryXpt library = new ParserXpt().parseLibrary(file.toFile(), true);
            library.getCreated();
            library.getModified();
            for (DatasetXpt member : library.getDatasets())
            {
                member.getCreated();
                member.getModified();
                // a member's NAMESTR defect fails its opening only (M1)
                member.requireReadable();
                for (VariableXpt variable : member.getVariables())
                {
                    VariableType type = variable.getType();
                    assertTrue(type == VariableType.NUMERIC || type == VariableType.CHARACTER);
                }
                try (Stream<Observation> rows = member.streamObservations(file.toFile()))
                {
                    rows.forEach(_ ->
                    {
                    });
                }
            }
            return null;
        }
        catch (IOException e)
        {
            return refusal(e, aRefusals);
        }
        catch (IllegalStateException e)
        {
            if (e.getCause() instanceof IOException cause)
            {
                return refusal(cause, aRefusals);
            }
            return e.toString();
        }
        catch (RuntimeException e)
        {
            return e.toString();
        }
    }


    private static @Nullable String refusal(IOException aRefusal, int[] aRefusals)
    {
        if (aRefusal instanceof XptFormatException || aRefusal instanceof EOFException)
        {
            aRefusals[0]++;
            return null;
        }
        return "an IOException that names no malformed input: " + aRefusal;
    }
}

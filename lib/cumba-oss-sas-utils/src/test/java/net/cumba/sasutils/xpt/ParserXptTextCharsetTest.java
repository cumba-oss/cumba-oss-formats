package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.cumba.sasutils.Observation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * XPT records no encoding: the labels are decoded with the caller's charset, strictly, and the
 * names must be ASCII (PLAN-xpt-undecodable-bytes F4, owner rulings XU-Q1 / XU-Q4). A text field
 * that does not decode is a defect of its member only (XU-P5).
 * <p>
 * The files are {@code threemembers_unpadded.xpt} (members FIRST, SECOND, THIRD; all text ASCII)
 * with single bytes patched in: the TS-140 layout puts a NAMESTR's {@code nlabel} at offset 16 and
 * {@code nname} at offset 8, the member label at offset 32 of the second member descriptor record.
 */
class ParserXptTextCharsetTest
{

    private static final int RECORD = 80;

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    /** {@code Größe} in windows-1252; F6 is no UTF-8 lead byte. */
    private static final byte[] GROESSE_1252 =
    {
            0x47, 0x72, (byte) 0xF6, (byte) 0xDF, 0x65
    };

    @TempDir
    Path tmp;

    private static byte[] fixture() throws IOException
    {
        return Files.readAllBytes(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/threemembers_unpadded.xpt").toPath());
    }


    private File write(byte[] aBytes) throws IOException
    {
        Path p = Files.createTempFile(tmp, "text", ".xpt");
        Files.write(p, aBytes);
        return p.toFile();
    }


    /** The offset of the {@code aIndex}-th (0-based) occurrence of {@code aText}. */
    private static int find(byte[] aBytes, String aText, int aIndex)
    {
        String text = new String(aBytes, StandardCharsets.ISO_8859_1);
        int at = -1;
        for (int i = 0; i <= aIndex; i++)
        {
            at = text.indexOf(aText, at + 1);
            assertTrue(at >= 0, aText + " #" + aIndex);
        }
        return at;
    }


    /** The first NAMESTR record of member THIRD (variable TXT). */
    private static int thirdTxtNamestr(byte[] aBytes)
    {
        return find(aBytes, "NAMESTR HEADER RECORD", 2) - 20 + RECORD;
    }


    private static void put(byte[] aBytes, int aAt, byte[] aValue)
    {
        System.arraycopy(aValue, 0, aBytes, aAt, aValue.length);
    }


    private static DatasetXpt member(LibraryXpt aLibrary, int aIndex)
    {
        return aLibrary.getDatasets().get(aIndex);
    }


    @Test
    void aVariableLabelDecodesWithTheChosenCharset() throws IOException
    {
        byte[] bytes = fixture();
        put(bytes, thirdTxtNamestr(bytes) + 16, GROESSE_1252);

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true, WINDOWS_1252);

        DatasetXpt third = member(library, 2);
        assertNull(third.getDefect());
        assertEquals("Größe", third.getVariables().get(0).getLabel());
        assertEquals(WINDOWS_1252, library.getTextCharset());
    }


    @Test
    void aWindows1252ApostropheIsNotReadAsALatin1ControlCharacter() throws IOException
    {
        byte[] bytes = fixture();
        // 92 is ’ in windows-1252 but the C1 control U+0092 in ISO-8859-1, the byte-preserving
        // charset the field is read with: only a re-decode gives the apostrophe.
        byte[] label = "Alzheimer's".getBytes(StandardCharsets.US_ASCII);
        label[9] = (byte) 0x92;
        put(bytes, thirdTxtNamestr(bytes) + 16, label);

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true, WINDOWS_1252);

        assertEquals("Alzheimer’s", member(library, 2).getVariables().get(0).getLabel());
    }


    @Test
    void aVariableLabelTheCharsetCannotDecodeMakesOnlyItsMemberDefective() throws IOException
    {
        byte[] bytes = fixture();
        put(bytes, thirdTxtNamestr(bytes) + 16, GROESSE_1252);

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true,
                StandardCharsets.UTF_8);

        String defect = member(library, 2).getDefect();
        assertNotNull(defect, "the label does not decode as UTF-8");
        for (String token : List.of("THIRD", "TXT", "label", "UTF-8", "F6"))
        {
            assertTrue(defect.contains(token), token + " in: " + defect);
        }
        assertThrows(XptFormatException.class, () -> member(library, 2).requireReadable());
        // the other members are not affected
        assertNull(member(library, 0).getDefect());
        assertNull(member(library, 1).getDefect());
    }


    @Test
    void aLabelCutInsideACharacterSaysItWasProbablyTruncated() throws IOException
    {
        byte[] bytes = fixture();
        // "Dose " + the first two bytes of U+2026 (E2 80 A6), then the field's blank padding
        put(bytes, thirdTxtNamestr(bytes) + 16, new byte[]
        {
                0x44, 0x6F, 0x73, 0x65, 0x20, (byte) 0xE2, (byte) 0x80
        });

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true,
                StandardCharsets.UTF_8);

        String defect = member(library, 2).getDefect();
        assertNotNull(defect);
        assertTrue(defect.contains("E2 80 at byte 6 of the field")
                && defect.contains("probably truncated"), defect);
    }


    @Test
    void aLabelInAnotherCharsetGetsNoTruncationHint() throws IOException
    {
        byte[] bytes = fixture();
        // Größe in windows-1252: F6 starts no UTF-8 character, so it is no cut one
        put(bytes, thirdTxtNamestr(bytes) + 16, GROESSE_1252);

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true,
                StandardCharsets.UTF_8);

        String defect = String.valueOf(member(library, 2).getDefect());
        assertTrue(defect.contains("F6") && !defect.contains("truncated"), defect);
    }


    @Test
    void theOldOverloadsDecodeTheLabelsAsUtf8() throws IOException
    {
        byte[] bytes = fixture();
        put(bytes, thirdTxtNamestr(bytes) + 16, GROESSE_1252);
        File file = write(bytes);

        LibraryXpt library = new ParserXpt().parseLibrary(file);

        assertEquals(StandardCharsets.UTF_8, library.getTextCharset());
        assertNotNull(member(library, 2).getDefect());
    }


    @Test
    void aDatasetLabelTheCharsetCannotDecodeIsNullAndADefect() throws IOException
    {
        byte[] bytes = fixture();
        int label = find(bytes, "last member, blank-padded tail", 0);
        put(bytes, label, GROESSE_1252);
        File file = write(bytes);

        DatasetXpt utf8 = member(new ParserXpt().parseLibrary(file, true, StandardCharsets.UTF_8),
                2);
        assertNull(utf8.getLabel());
        assertEquals("THIRD", utf8.getName());
        String defect = utf8.getDefect();
        assertNotNull(defect);
        assertTrue(defect.contains("dataset label") && defect.contains("UTF-8")
                && defect.contains("F6"), defect);

        DatasetXpt cp1252 = member(new ParserXpt().parseLibrary(file, true, WINDOWS_1252), 2);
        assertNull(cp1252.getDefect());
        assertTrue(String.valueOf(cp1252.getLabel()).startsWith("Größe"), cp1252.getLabel());
    }


    @Test
    void aNonAsciiByteInAVariableNameIsADefectUnderEveryCharset() throws IOException
    {
        byte[] bytes = fixture();
        // FIRST's first variable VAL1 -> V\xE9L1
        int name = find(bytes, "VAL1", 0);
        bytes[name + 1] = (byte) 0xE9;
        File file = write(bytes);

        for (Charset charset : List.of(StandardCharsets.UTF_8, WINDOWS_1252,
                StandardCharsets.ISO_8859_1))
        {
            LibraryXpt library = new ParserXpt().parseLibrary(file, true, charset);
            String defect = member(library, 0).getDefect();
            assertNotNull(defect, charset.name());
            assertTrue(defect.contains("variable name") && defect.contains("E9"), defect);
            assertNull(member(library, 1).getDefect(), charset.name());
        }
    }


    @Test
    void aNonAsciiByteInAFormatOrInformatNameIsADefectUnderEveryCharset() throws IOException
    {
        // TS-140 NAMESTR: nform at offset 56, niform at offset 72 (8 bytes each)
        for (int field : new int[]
        {
                56, 72
        })
        {
            byte[] bytes = fixture();
            put(bytes, thirdTxtNamestr(bytes) + field, new byte[]
            {
                    0x44, (byte) 0xC9, 0x43
            });
            File file = write(bytes);
            String expected = field == 56 ? "the format name" : "the informat name";

            for (Charset charset : List.of(StandardCharsets.UTF_8, WINDOWS_1252,
                    StandardCharsets.ISO_8859_1))
            {
                LibraryXpt library = new ParserXpt().parseLibrary(file, true, charset);
                String defect = member(library, 2).getDefect();
                assertNotNull(defect, expected + " / " + charset.name());
                assertTrue(defect.contains(expected) && defect.contains("TXT")
                        && defect.contains("C9") && defect.contains("at byte 2"), defect);
                assertNull(member(library, 0).getDefect(), charset.name());
            }
        }
    }


    @Test
    void aNonAsciiByteInTheDatasetNameIsADefectAndTheNameKeepsItsBytes() throws IOException
    {
        byte[] bytes = fixture();
        int name = find(bytes, "SAS     SECOND  SASDATA", 0) + 8;
        bytes[name + 1] = (byte) 0xC9;

        LibraryXpt library = new ParserXpt().parseLibrary(write(bytes), true, WINDOWS_1252);

        DatasetXpt second = member(library, 1);
        assertEquals("SÉCOND", second.getName());
        String defect = second.getDefect();
        assertNotNull(defect);
        assertTrue(defect.contains("dataset name") && defect.contains("C9"), defect);
    }


    @Test
    void anAllAsciiFileReadsTheSameUnderEveryCharset() throws IOException
    {
        File file = write(fixture());
        List<String> expected = describe(new ParserXpt().parseLibrary(file));
        for (Charset charset : List.of(StandardCharsets.UTF_8, WINDOWS_1252,
                StandardCharsets.ISO_8859_1))
        {
            assertEquals(expected, describe(new ParserXpt().parseLibrary(file, true, charset)),
                    charset.name());
        }
        assertTrue(expected.contains("THIRD|last member, blank-padded tail|null"),
                expected.toString());
    }


    private static List<String> describe(LibraryXpt aLibrary)
    {
        List<String> out = new ArrayList<>();
        for (DatasetXpt ds : aLibrary.getDatasets())
        {
            out.add(ds.getName() + "|" + ds.getLabel() + "|" + ds.getDefect());
            for (VariableXpt v : ds.getVariables())
            {
                out.add(v.getName() + "|" + v.getLabel() + "|" + v.getFormatTypeString() + "|"
                        + v.getInformatTypeString());
            }
        }
        return out;
    }


    @Test
    void theStructIteratorStreamsValuesInTheLibrarysCharsetAndKeepsReplacing() throws IOException
    {
        byte[] bytes = fixture();
        // THIRD's first value "alpha" -> "Caf\xE9 "
        put(bytes, find(bytes, "alphabeta", 0), new byte[]
        {
                0x43, 0x61, 0x66, (byte) 0xE9, 0x20
        });
        File file = write(bytes);

        assertEquals("Café",
                firstValue(new ParserXpt().parseLibrary(file, true, WINDOWS_1252), file));
        assertEquals("Caf�",
                firstValue(new ParserXpt().parseLibrary(file, true, StandardCharsets.UTF_8), file));
    }


    private static String firstValue(LibraryXpt aLibrary, File aFile) throws IOException
    {
        DatasetXpt third = member(aLibrary, 2);
        try (Stream<Observation> rows = third.streamObservations(aFile))
        {
            Observation first = rows.findFirst().orElseThrow();
            return String.valueOf(first.getValues().values().iterator().next()).strip();
        }
    }
}

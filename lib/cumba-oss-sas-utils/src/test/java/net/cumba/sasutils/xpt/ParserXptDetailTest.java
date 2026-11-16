package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Details of what the XPT parser records, on the three-member fixture
 * ({@code threemembers_unpadded.xpt}: FIRST with VAL1 / VAL2, SECOND, THIRD with TXT) damaged one
 * field at a time (Pitest PF-formats round 2): the dataset label decoded with the chosen charset,
 * the number of the variable a defect names, the lowest non-ASCII byte, the readable lengths at
 * their limits, and the plain cause a layout mismatch carries.
 */
class ParserXptDetailTest
{

    private static final int RECORD = 80;

    /** TS-140 NAMESTR: nlng (the variable length) at offset 4. */
    private static final int NLNG = 4;

    @TempDir
    Path tmp;

    private static byte[] fixture() throws IOException
    {
        return Files.readAllBytes(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/xpt/threemembers_unpadded.xpt").toPath());
    }


    private File write(byte[] aBytes) throws IOException
    {
        Path p = Files.createTempFile(tmp, "detail", ".xpt");
        Files.write(p, aBytes);
        return p.toFile();
    }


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


    /** The {@code aVariable}-th (0-based) NAMESTR record of the {@code aMember}-th member. */
    private static int namestr(byte[] aBytes, int aMember, int aVariable)
    {
        return find(aBytes, "NAMESTR HEADER RECORD", aMember) - 20 + RECORD + 140 * aVariable;
    }


    private LibraryXpt parse(byte[] aBytes, Charset aCharset) throws IOException
    {
        return new ParserXpt().parseLibrary(write(aBytes), true, aCharset);
    }


    /**
     * The dataset label is decoded with the chosen charset: windows-1252's 0x92 is a right single
     * quote, which ISO-8859-1 (the byte-preserving read) would leave as a control character.
     */
    @Test
    void theDatasetLabelIsDecodedWithTheChosenCharset() throws IOException
    {
        byte[] bytes = fixture();
        byte[] label = "Alzheimer’s".getBytes(Charset.forName("windows-1252"));
        System.arraycopy(label, 0, bytes, find(bytes, "last member, blank-padded tail", 0),
                label.length);

        DatasetXpt third = parse(bytes, Charset.forName("windows-1252")).getDatasets().get(2);
        assertNull(third.getDefect());
        assertTrue(String.valueOf(third.getLabel()).startsWith("Alzheimer’s"), third.getLabel());
    }


    /** A byte of exactly 0x80 in the SECOND variable's name: a defect naming variable 2. */
    @Test
    void theLowestNonAsciiByteIsADefectOfItsNumberedVariable() throws IOException
    {
        byte[] bytes = fixture();
        bytes[find(bytes, "VAL2", 0) + 1] = (byte) 0x80;

        String defect = parse(bytes, StandardCharsets.ISO_8859_1).getDatasets().get(0).getDefect();
        assertTrue(defect != null && defect.startsWith("XPT member FIRST variable 2: the variable"
                + " name holds the non-ASCII byte 80 at byte 2"), defect);
    }


    private String lengthDefect(int aMember, int aVariable, int aLength) throws IOException
    {
        byte[] bytes = fixture();
        int at = namestr(bytes, aMember, aVariable) + NLNG;
        bytes[at] = (byte) (aLength >> 8);
        bytes[at + 1] = (byte) aLength;
        return parse(bytes, StandardCharsets.US_ASCII).getDatasets().get(aMember).getDefect();
    }


    /** A numeric variable may be 1 to 8 bytes long; a character one at least 1. */
    @Test
    void theReadableLengthsAtTheirLimits() throws IOException
    {
        assertNull(lengthDefect(0, 1, 1), "numeric length 1");
        assertNull(lengthDefect(0, 1, 8), "numeric length 8");
        assertEquals("XPT member FIRST variable 2 (VAL2): a numeric variable of length 0 cannot be"
                + " read", lengthDefect(0, 1, 0));
        assertEquals("XPT member FIRST variable 2 (VAL2): a numeric variable of length 9 cannot be"
                + " read", lengthDefect(0, 1, 9));
        assertNull(lengthDefect(2, 0, 1), "character length 1");
        assertEquals("XPT member THIRD variable 1 (TXT): a character variable of length 0 cannot be"
                + " read", lengthDefect(2, 0, 0));
    }


    /**
     * A file that is no transport file is refused with a plain cause: the struct reader's token
     * number, and its own stack, not the stack of the line that made the plain copy.
     */
    @Test
    void aLayoutMismatchCarriesThePlainCauseWithTheReadersStack() throws IOException
    {
        byte[] bytes = "this is not a SAS transport file ".repeat(20)
                .getBytes(StandardCharsets.US_ASCII);
        File file = write(bytes);

        XptFormatException e = assertThrows(XptFormatException.class,
                () -> new ParserXpt().parseLibrary(file));
        ParserXpt.LayoutMismatchException cause = assertInstanceOf(
                ParserXpt.LayoutMismatchException.class, e.getCause());
        assertTrue(cause.getMessage().matches("Token \\d+ does not hold its constant"),
                cause.getMessage());
        StackTraceElement top = cause.getStackTrace()[0];
        assertFalse(top.getClassName().startsWith(ParserXpt.class.getName()),
                "the stack is the struct reader's: " + top);
    }
}

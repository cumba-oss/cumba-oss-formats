package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.cumba.sasutils.TextDecodingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * SAS7BDAT metadata text (column names, labels, formats, the dataset label) decodes strictly: with
 * the declared encoding, or with a caller's override ({@link DatasetBdat#setTextCharset(Charset)}),
 * and bytes that charset cannot decode fail naming it (PLAN-xpt-undecodable-bytes F6, owner rulings
 * XU-Q1 / XU-Q3). A file whose encoding byte names no usable charset decodes as strict US-ASCII
 * (XU-Q9 Ⓑ).
 * <p>
 * {@code chinese_column_works.sas7bdat} is SAS-written GBK (header encoding byte {@code 0x7D} at
 * offset 70), its one column named {@code 测试} ({@code B2 E2 CA D4}); see
 * {@code encoding/README.md}.
 */
class DatasetBdatTextCharsetTest
{

    private static final int ENCODING_BYTE = 70;

    @TempDir
    Path tmp;

    private static File fixture(String aName)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/" + aName);
    }


    private static DatasetBdat parse(File aFile) throws IOException
    {
        return new ParserBdat().parseDataset(aFile);
    }


    private static TextDecodingException nameFailure(DatasetBdat aDataset)
    {
        UncheckedIOException e = assertThrows(UncheckedIOException.class,
                () -> aDataset.getVariables().get(0).getName());
        return assertInstanceOf(TextDecodingException.class, e.getCause());
    }


    @Test
    void theDeclaredEncodingDecodesTheNameAsBefore() throws IOException
    {
        DatasetBdat gbk = parse(fixture("encoding/chinese_column_works.sas7bdat"));

        assertEquals("测试", gbk.getVariables().get(0).getName());
        assertEquals(Charset.forName("GBK"), gbk.getDeclaredCharset());
        assertEquals(Charset.forName("GBK"), gbk.getMetadataCharset());
    }


    @Test
    void anOverrideThatCannotDecodeTheNameFailsNamingTheCharsetAndTheBytes() throws IOException
    {
        DatasetBdat gbk = parse(fixture("encoding/chinese_column_works.sas7bdat"));
        gbk.setTextCharset(StandardCharsets.UTF_8);

        TextDecodingException e = nameFailure(gbk);

        assertEquals("UTF-8", e.getCharsetName());
        assertTrue(e.getMessage().contains("UTF-8") && e.getMessage().contains("B2"),
                e.getMessage());
        assertTrue(e.getMessage().contains("text subheader"), e.getMessage());

        // the override can be taken back
        gbk.setTextCharset(null);
        assertEquals("测试", gbk.getVariables().get(0).getName());
    }


    @Test
    void anUnmappedEncodingByteDecodesAsStrictAscii() throws IOException
    {
        byte[] bytes = Files
                .readAllBytes(fixture("encoding/chinese_column_works.sas7bdat").toPath());
        assertEquals(0x7D, bytes[ENCODING_BYTE] & 0xFF, "the fixture's declared GBK byte");
        bytes[ENCODING_BYTE] = 0x00;
        Path patched = tmp.resolve("unmapped.sas7bdat");
        Files.write(patched, bytes);

        DatasetBdat unmapped = parse(patched.toFile());

        assertNull(unmapped.getDeclaredCharset());
        assertEquals(StandardCharsets.US_ASCII, unmapped.getMetadataCharset());
        TextDecodingException e = nameFailure(unmapped);
        assertEquals("US-ASCII", e.getCharsetName());
        assertEquals("B2", e.getHexBytes().substring(0, 2));
    }


    @Test
    void anAllAsciiFileWithAnUnmappedEncodingByteReadsAsBefore() throws IOException
    {
        DatasetBdat ascii = parse(fixture("numeric1_15x4733.sas7bdat"));

        assertNull(ascii.getDeclaredCharset(), "this fixture declares the unmapped byte 0x00");
        List<String> names = ascii.getVariables().stream().map(VariableBdat::getName).toList();
        assertEquals(15, names.size());
        assertTrue(names.stream().allMatch(n -> n != null && !n.isEmpty()), names.toString());
    }


    @Test
    void theCompressionAndCreatorStringsIgnoreTheOverride() throws IOException
    {
        // a CHAR-compressed file, so both literals are present
        DatasetBdat chr = parse(fixture("abcd_char.sas7bdat"));
        String creator = chr.getCreatorProcess().orElseThrow();
        String compression = chr.getCompression().orElseThrow();
        String name = chr.getVariables().get(0).getName();

        // EBCDIC decodes every byte, and ASCII letters into other characters: an override that
        // reached the literals would change them (US-ASCII would not - it reads them as ASCII)
        chr.setTextCharset(Charset.forName("IBM037"));

        assertEquals(creator, chr.getCreatorProcess().orElseThrow());
        assertEquals(compression, chr.getCompression().orElseThrow());
        assertNotEquals(name, chr.getVariables().get(0).getName(),
                "the override does reach the metadata text");
    }
}

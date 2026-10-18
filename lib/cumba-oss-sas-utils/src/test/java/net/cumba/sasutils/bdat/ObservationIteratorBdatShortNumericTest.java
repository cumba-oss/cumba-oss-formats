package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.bdat.x32.ColumnAttributes32;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A numeric stored in fewer than 8 bytes is a truncated IEEE double: SAS keeps its most significant
 * bytes and the reader pads the rest with zeros. That holds for every stored length, 1 and 2
 * included; the legacy row decoder used to return a {@code Boolean} for 1 byte and a {@code Short}
 * for 2, where the provider's decoder (and ObservationIteratorBdat2's consumers) read a double.
 * <p>
 * The dataset is a real little-endian fixture ({@code numeric1_15x4733}); only its variable list is
 * replaced by one numeric column of the length under test, at offset 0.
 */
class ObservationIteratorBdatShortNumericTest
{

    @TempDir
    Path tmp;

    private Object decode(int aLength, byte... aStored) throws IOException
    {
        DatasetBdat ds = new ParserBdat()
                .parseDataset(new File(System.getProperty("projectBasedir"),
                        "src/test/resources/net/cumba/sasutils/bdat/numeric1_15x4733.sas7bdat"));
        VariableBdat template = ds.getVariables().get(0);
        ColumnAttributes32 atts = new ColumnAttributes32();
        atts.offset = 0;
        atts.width = aLength;
        atts.variableTypeId = 1; // numeric
        VariableBdat variable = new VariableBdat(template.getFormatAndLabelSubHeader(),
                template.columnName, atts);
        ds.variables = List.of(variable);

        byte[] row = new byte[Math.toIntExact(ds.getRowLength())];
        System.arraycopy(aStored, 0, row, 0, aStored.length);
        Path file = tmp.resolve("row.bin");
        Files.write(file, row);
        try (RandomAccessFileInputStream in = new RandomAccessFileInputStream(
                new RandomAccessFile(file.toFile(), "r"), true))
        {
            Observation obs = ObservationIteratorBdat.readRowFromStream(ds, in, row.length);
            return obs.getValues().get(variable);
        }
    }


    @Test
    void twoByteNumericIsATruncatedDouble() throws IOException
    {
        // 2.0 = 0x4000_0000_0000_0000; little-endian, its two most significant bytes are 00 40.
        assertEquals(2.0, decode(2, (byte) 0x00, (byte) 0x40));
        // -3.5 = 0xC00C_0000_0000_0000 -> stored 0C C0.
        assertEquals(-3.5, decode(2, (byte) 0x0C, (byte) 0xC0));
    }


    @Test
    void oneByteNumericIsATruncatedDouble() throws IOException
    {
        // 2.0 truncated to its top byte 0x40.
        assertEquals(2.0, decode(1, (byte) 0x40));
    }


    @Test
    void threeByteNumericIsUnchanged() throws IOException
    {
        // 2.0 truncated to 3 bytes: 00 00 40 - the existing path, as a control.
        assertEquals(2.0, decode(3, (byte) 0x00, (byte) 0x00, (byte) 0x40));
    }
}

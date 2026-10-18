package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.List;
import net.cumba.sasutils.bdat.x32.SubHeaderPointer32;
import net.cumba.sasutils.bdat.x64.SubHeaderPointer64;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A dataset whose column names or column attributes do not fit one subheader stores them in
 * several, each with its own entry count (its pointer length); the entries of all of them, in file
 * order, are the columns. ReadStat ({@code sas7bdat_parse_column_name_subheader} appends to
 * {@code col_names}) and the parso fork ({@code ColumnNameSubheader} appends to
 * {@code columnsNamesList}) both read them that way.
 * <p>
 * No fixture in the stack is wide enough for SAS to split them, so the split subheaders are built
 * from the real, single subheaders of SAS-written fixtures: the same header and trailer bytes, the
 * entries cut in two. The expected columns are the ones the unsplit file yields.
 */
class BdatSplitColumnSubHeadersTest
{

    private static File fixture(String aName)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/" + aName);
    }

    /** One subheader as stored in the file: its page and its bytes, signature included. */
    private static final class Raw
    {

        private final Page page;

        private final byte[] bytes;

        Raw(Page aPage, byte[] aBytes)
        {
            page = aPage;
            bytes = aBytes;
        }


        Page page()
        {
            return page;
        }


        byte[] bytes()
        {
            return bytes;
        }
    }

    private static Raw raw(DatasetBdat aDataset, File aFile, SubHeaderSignature aSignature)
        throws IOException
    {
        for (Page page : aDataset.getPages())
        {
            for (SubHeaderPointer pointer : page.getSubHeaderPointers())
            {
                if (pointer.getSignature() == aSignature)
                {
                    byte[] bytes = new byte[Math.toIntExact(pointer.getLength())];
                    try (RandomAccessFile raf = new RandomAccessFile(aFile, "r"))
                    {
                        raf.seek(page.startByte + pointer.getPageOffset());
                        raf.readFully(bytes);
                    }
                    return new Raw(page, bytes);
                }
            }
        }
        throw new IllegalStateException("no " + aSignature + " subheader");
    }


    /**
     * A subheader holding entries {@code [aFrom, aTo)} of {@code aRaw}: its signature and 8-byte
     * header, those entries, then the trailer.
     */
    private static byte[] slice(Raw aRaw, int aSigSize, int aEntrySize, int aTrailer, int aFrom,
            int aTo)
    {
        int head = aSigSize + 8;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(aRaw.bytes(), 0, head);
        out.write(aRaw.bytes(), head + aFrom * aEntrySize, (aTo - aFrom) * aEntrySize);
        out.write(aRaw.bytes(), aRaw.bytes().length - aTrailer, aTrailer);
        return out.toByteArray();
    }


    private static SubHeaderPointer pointer(DatasetBdat aDataset, int aLength)
    {
        if (aDataset.get64Bit())
        {
            SubHeaderPointer64 p = new SubHeaderPointer64();
            p.pageOffset = 0L;
            p.length = (long) aLength;
            return p;
        }
        SubHeaderPointer32 p = new SubHeaderPointer32();
        p.pageOffset = 0;
        p.length = aLength;
        return p;
    }


    /** The stream the parser hands a subheader processor: positioned after the signature. */
    private static SeekableByteArrayInputStream afterSignature(byte[] aBytes, int aSigSize)
        throws IOException
    {
        SeekableByteArrayInputStream in = new SeekableByteArrayInputStream(aBytes);
        in.seek(aSigSize);
        return in;
    }


    @ParameterizedTest
    @ValueSource(strings =
    {
            "64_numeric4_11x729.sas7bdat", "numeric1_15x4733.sas7bdat"
    })
    void columnsSplitOverTwoSubHeadersAreAllRead(String aName) throws IOException
    {
        File file = fixture(aName);
        DatasetBdat expected = new ParserBdat().parseDataset(file);
        List<String> names = expected.getVariables().stream().map(VariableBdat::getName).toList();
        List<String> layout = expected.getVariables().stream()
                .map(v -> v.getOffset() + "/" + v.getLength() + "/" + v.getType()).toList();
        int n = names.size();
        assertTrue(n >= 2, "fixture needs two columns to split");

        DatasetBdat split = new ParserBdat().parseDataset(file);
        int sig = split.header1.getIntegerLength();
        int trailer = split.get64Bit() ? 12 : 8;
        int attrSize = split.get64Bit() ? 16 : 12;
        Raw nameRaw = raw(split, file, SubHeaderSignature.COLUMN_NAME);
        Raw attrRaw = raw(split, file, SubHeaderSignature.COLUMN_ATTRIBUTES);
        split.columnNamesSubHeader = null;
        split.columnAttributesSubHeader = null;
        split.variables = null;

        int k = n / 2;
        for (int[] range : new int[][]
        {
                {
                        0, k
                },
                {
                        k, n
                }
        })
        {
            byte[] names2 = slice(nameRaw, sig, 8, trailer, range[0], range[1]);
            ParserBdat.processColumnNameSubHeader(split, nameRaw.page(),
                    pointer(split, names2.length), afterSignature(names2, sig));
            byte[] attrs2 = slice(attrRaw, sig, attrSize, trailer, range[0], range[1]);
            ParserBdat.processColumnAttributesSubHeader(split, attrRaw.page(),
                    pointer(split, attrs2.length), afterSignature(attrs2, sig));
        }

        assertEquals(names, split.getVariables().stream().map(VariableBdat::getName).toList());
        assertEquals(layout, split.getVariables().stream()
                .map(v -> v.getOffset() + "/" + v.getLength() + "/" + v.getType()).toList());
    }
}

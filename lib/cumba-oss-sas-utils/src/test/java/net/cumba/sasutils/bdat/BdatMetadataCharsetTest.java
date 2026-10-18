package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Metadata strings (column names, labels, formats, the dataset label) are decoded with the charset
 * the file header declares, as SAS writes them, not as US-ASCII. The fixtures are SAS-written GBK
 * files; the expected names come from ReadStat and parso (see {@code encoding/README.md}).
 */
class BdatMetadataCharsetTest
{

    private static DatasetBdat parse(String aName) throws IOException
    {
        return new ParserBdat().parseDataset(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/encoding/" + aName));
    }


    private static List<String> names(DatasetBdat aDataset)
    {
        return aDataset.getVariables().stream().map(VariableBdat::getName).toList();
    }


    @Test
    void columnNameIsDecodedWithTheDeclaredCharset() throws IOException
    {
        assertEquals(List.of("测试"), names(parse("chinese_column_works.sas7bdat")));
        assertEquals(List.of("柯妮丝麗"), names(parse("chinese_column_fails.sas7bdat")));
    }


    @Test
    void metadataCharsetIsTheOneTheHeaderNames() throws IOException
    {
        assertEquals(Charset.forName("GBK"),
                parse("chinese_column_works.sas7bdat").getMetadataCharset());
    }
}

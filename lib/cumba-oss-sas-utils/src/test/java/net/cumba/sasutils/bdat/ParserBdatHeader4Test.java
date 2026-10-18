package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * The parser keeps the fourth header block (SAS release, host and OS strings). Every expected value
 * is read with {@code od -c} out of the SAS-written fixture itself, not from this reader: in
 * {@code numeric1_15x4733} (32-bit) the block starts at byte 216 with {@code 9.0000M0} followed by
 * the host {@code WIN}; in {@code 64_numeric4_11x729} (64-bit) it starts at byte 224 with {@code
 * 9.0401M3} followed by {@code X64_8PRO}.
 */
class ParserBdatHeader4Test
{

    private static DatasetBdat parse(String aName) throws IOException
    {
        return new ParserBdat().parseDataset(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/" + aName));
    }


    @Test
    void header4OfA32BitFileIsKept() throws IOException
    {
        Header4 h4 = parse("numeric1_15x4733.sas7bdat").getHeader4();
        assertNotNull(h4, "the parser must keep the Header4 block it reads");
        assertEquals("9.0000M0", h4.getSasRelease());
        assertEquals("WIN", h4.getSasServer());
    }


    @Test
    void header4OfA64BitFileIsKept() throws IOException
    {
        Header4 h4 = parse("64_numeric4_11x729.sas7bdat").getHeader4();
        assertNotNull(h4, "the parser must keep the Header4 block it reads");
        assertEquals("9.0401M3", h4.getSasRelease());
        assertEquals("X64_8PRO", h4.getSasServer());
    }
}

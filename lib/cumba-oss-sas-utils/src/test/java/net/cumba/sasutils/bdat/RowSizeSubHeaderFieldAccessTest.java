package net.cumba.sasutils.bdat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.cumba.sasutils.bdat.x32.RowSizeSubHeader32;
import net.cumba.sasutils.bdat.x64.RowSizeSubHeader64;
import org.junit.jupiter.api.Test;

/**
 * The row size subheader's getters hand back the field the struct reader filled, for the fields SAS
 * writes as 0 too (Pitest PF-formats round 2: a getter answering 0 went unnoticed because every
 * fixture stores 0 there).
 */
class RowSizeSubHeaderFieldAccessTest
{

    @Test
    void theUnknownShortsAreTheirFields()
    {
        RowSizeSubHeader64 header = new RowSizeSubHeader64();
        header.unknown14 = 14;
        header.unknown18 = 18;
        header.unknown20 = 20;
        header.unknown21 = 21;
        header.unknown24 = 24;

        assertEquals((short) 14, header.getUnknown14());
        assertEquals((short) 18, header.getUnknown18());
        assertEquals((short) 20, header.getUnknown20());
        assertEquals((short) 21, header.getUnknown21());
        assertEquals((short) 24, header.getUnknown24());
    }


    @Test
    void theCountsAreTheirFieldsInBothWordSizes()
    {
        RowSizeSubHeader32 narrow = new RowSizeSubHeader32();
        narrow.columnCountP2 = 7;
        assertEquals(7L, narrow.getColumnCountP2());

        RowSizeSubHeader64 wide = new RowSizeSubHeader64();
        wide.deletedRowCount = 3L;
        assertEquals(3L, wide.getDeletedRowCount());
    }
}

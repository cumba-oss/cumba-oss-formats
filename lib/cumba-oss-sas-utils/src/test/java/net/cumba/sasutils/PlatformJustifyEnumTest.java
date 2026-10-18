package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.File;
import java.io.IOException;
import net.cumba.sasutils.bdat.DatasetBdat;
import net.cumba.sasutils.bdat.ParserBdat;
import net.cumba.sasutils.bdat.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Covers the small {@link Platform} and {@link Justify} helpers that have no other tests.
 */
// Tests assert ordinal stability — the call to .ordinal() is the test subject.
@SuppressWarnings("EnumOrdinal")
class PlatformJustifyEnumTest
{

    @Test
    void platform_valuesEnumeratedInDocumentedOrder()
    {
        Platform[] values = Platform.values();
        assertEquals(3, values.length);
        assertSame(Platform.UNKNOWN, values[0]);
        assertSame(Platform.UNIX, values[1]);
        assertSame(Platform.WINDOWS, values[2]);
    }


    @ParameterizedTest
    @EnumSource(Platform.class)
    void platform_valueOfRoundTrip(Platform p)
    {
        assertSame(p, Platform.valueOf(p.name()));
        assertNotNull(p.toString());
    }


    @Test
    void platformIsReadFromTheHeaderPlatformByte() throws IOException
    {
        // DatasetBdat.getPlatform() maps the header's platform character ('1' UNIX, '2' Windows);
        // the two fixtures are a Windows-written and a UNIX-written SAS file.
        assertSame(Platform.WINDOWS, parse("numeric1_15x4733.sas7bdat").getPlatform());
        assertSame(Platform.UNIX, parse("64_numeric4_11x729.sas7bdat").getPlatform());
    }


    private static DatasetBdat parse(String aName) throws IOException
    {
        return new ParserBdat().parseDataset(new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/bdat/" + aName));
    }


    @Test
    void justify_valuesEnumeratedInDocumentedOrder()
    {
        Justify[] values = Justify.values();
        assertEquals(2, values.length);
        assertSame(Justify.LEFT, values[0]);
        assertSame(Justify.RIGHT, values[1]);
    }


    @ParameterizedTest
    @EnumSource(Justify.class)
    void justify_valueOfRoundTrip(Justify j)
    {
        assertSame(j, Justify.valueOf(j.name()));
    }
}

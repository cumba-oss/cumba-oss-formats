package net.cumba.sasutils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import net.cumba.sasutils.bdat.ParserBdat;
import net.cumba.sasutils.xpt.ParserXpt;
import org.junit.jupiter.api.Test;

/**
 * The name lookups ({@link Dataset#getVariable(String)}, {@link Dataset#getVariableIgnoreCase})
 * answer for the variables the dataset holds now, also after {@link Dataset#setVariables(List)}.
 */
class DatasetVariableMapResetTest
{

    private static File resource(String aPath)
    {
        return new File(System.getProperty("projectBasedir"),
                "src/test/resources/net/cumba/sasutils/" + aPath);
    }


    private static void assertLookupsFollowSetVariables(Dataset aDataset)
    {
        List<? extends Variable> all = List.copyOf(aDataset.getVariables());
        String first = all.get(0).getName();
        String second = all.get(1).getName();
        // build the lazy maps
        assertTrue(aDataset.getVariable(first).isPresent());

        aDataset.setVariables(all.subList(1, all.size()));

        assertTrue(aDataset.getVariable(first).isEmpty(), "dropped variable still found");
        assertTrue(aDataset.getVariableIgnoreCase(first.toLowerCase(Locale.ROOT)).isEmpty(),
                "dropped variable still found ignoring case");
        assertEquals(all.get(1), aDataset.getVariable(second).orElseThrow());
    }


    @Test
    void bdatLookupsFollowSetVariables() throws IOException
    {
        assertLookupsFollowSetVariables(
                new ParserBdat().parseDataset(resource("bdat/numeric1_15x4733.sas7bdat")));
    }


    @Test
    void xptLookupsFollowSetVariables() throws IOException
    {
        assertLookupsFollowSetVariables(new ParserXpt()
                .parseLibrary(resource("xpt/numeric_17x10109.xpt")).getDatasets().get(0));
    }
}

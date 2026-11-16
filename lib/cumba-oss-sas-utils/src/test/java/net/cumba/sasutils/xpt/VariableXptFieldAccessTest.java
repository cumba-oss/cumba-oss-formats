package net.cumba.sasutils.xpt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The NAMESTR getters hand back the field the struct reader filled, for the fields SAS writes as 0
 * too ({@code nhfun}, {@code nfj}, {@code nifd}; Pitest PF-formats round 2).
 */
class VariableXptFieldAccessTest
{

    @Test
    void theRarelyNonZeroFieldsAreTheirFields()
    {
        VariableXpt140 variable = new VariableXpt140();
        variable.nameHash = 7;
        variable.formatJustifyId = 1;
        variable.informatDecimals = 3;

        assertEquals((short) 7, variable.getNameHash());
        assertEquals((short) 1, variable.getFormatJustifyId());
        assertEquals((short) 3, variable.getInformatDecimals());
    }
}

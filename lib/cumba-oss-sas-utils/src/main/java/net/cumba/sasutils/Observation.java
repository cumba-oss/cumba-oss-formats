/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One row (observation) of a SAS dataset: a value per {@link Variable}, kept in the order the
 * reader put them, which is the dataset's variable order. A value is whatever the format reader
 * decoded, {@code null} for a missing value. Variables are keyed by identity ({@link Variable} does
 * not override {@code equals}), so look values up with the variable objects of the dataset that
 * produced the observation. Mutable and not safe for concurrent use.
 */
public class Observation
{

    public static final Logger LOGGER = LoggerFactory.getLogger(Observation.class);

    protected Map<Variable, @Nullable Object> values = new LinkedHashMap<>();

    /**
     * Stores the value of {@code variable}, replacing any earlier value for it.
     *
     * @param variable
     *            the variable the value belongs to
     * @param val
     *            the decoded value, or {@code null} for a missing value
     */
    public void putValue(Variable variable, @Nullable Object val)
    {
        values.put(variable, val);
    }


    public Map<Variable, @Nullable Object> getValues()
    {
        return values;
    }


    /**
     * Returns the value stored for {@code v}.
     *
     * @param v
     *            a variable of the dataset this observation was read from
     * @return the value, or {@code null} when it is missing or no value was stored for {@code v}
     *         (the two cases are not distinguished)
     */
    public @Nullable Object getValue(Variable v)
    {
        return values.get(v);
    }

}

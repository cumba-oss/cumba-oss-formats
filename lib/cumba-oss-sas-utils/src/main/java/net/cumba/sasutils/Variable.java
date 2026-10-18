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

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A variable (column) of a SAS dataset as described by the file's metadata: name, label and storage
 * type. Format-specific subclasses read these from their own records (the XPT NAMESTR record, the
 * SAS7BDAT column subheaders). Instances are compared by identity; {@link Observation} keys its
 * values by them.
 */
public abstract class Variable
{

    protected static final Logger LOGGER = LoggerFactory.getLogger(Variable.class);

    protected Variable()
    {
        // protected: only the format-specific subclasses create variables and fill the fields
    }


    /**
     * Returns the variable name as stored in the file's metadata.
     *
     * @return the name, or {@code null} when the metadata carries none (such a variable is not
     *         reachable through the name lookups of {@link Dataset})
     */
    public abstract @Nullable String getName();


    /**
     * Returns the variable label as stored in the file's metadata.
     *
     * @return the label, or {@code null} when the implementation has none
     */
    public abstract @Nullable String getLabel();


    /**
     * Returns whether the variable stores numeric or character values.
     *
     * @return the storage type, never {@code null}
     */
    public abstract VariableType getType();

}

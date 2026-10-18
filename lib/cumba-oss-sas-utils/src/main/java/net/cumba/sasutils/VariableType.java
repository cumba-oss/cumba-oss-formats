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

/**
 * Storage type of a SAS variable: {@code NUMERIC} (floating point) or {@code CHARACTER}
 * (fixed-width text). The constant order matches the SAS type codes 1 = numeric and 2 = character;
 * the XPT reader ({@code VariableXpt#getType()}) indexes {@code values()} by code minus one, so the
 * order must not change.
 */
public enum VariableType
{
    NUMERIC, CHARACTER;
}

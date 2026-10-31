/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.xpt;

import org.thshsh.struct.StructEntity;

/**
 * The standard 140-byte NAMESTR record layout of an XPT member, the only one {@link ParserXpt}
 * accepts; the fields are those declared in {@link VariableXpt}.
 */
@StructEntity(trimAndPad = true, charset = LibraryXpt.METADATA_TEXT_CHARSET_NAME)
public class VariableXpt140 extends VariableXpt
{

}

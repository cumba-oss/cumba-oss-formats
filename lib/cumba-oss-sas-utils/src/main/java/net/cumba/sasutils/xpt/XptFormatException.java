/*
 * Added by P300 as part of this module, which is derived from theshoeshiner/sas-utils
 * (https://github.com/theshoeshiner/sas-utils), licensed under the Apache License, Version 2.0.
 * This file has no upstream counterpart. See this module's README.md for the full attribution
 * notice.
 */
package net.cumba.sasutils.xpt;

import java.io.IOException;

/**
 * Signals that the bytes being read are not a well-formed XPT (SAS transport version 5) file: a
 * header record does not match its layout, a header field does not decode, a NAMESTR record
 * describes an impossible variable, or the file ends inside an observation. It is an
 * {@link IOException}, so a caller that handles a file it cannot read handles a malformed one the
 * same way (owner ruling, 2026-10-21: malformed XPT always fails as an I/O error).
 */
public class XptFormatException extends IOException
{

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception with a message naming what is malformed.
     *
     * @param aMessage
     *            what is malformed, and where
     */
    public XptFormatException(String aMessage)
    {
        super(aMessage);
    }


    /**
     * Creates the exception with a message naming what is malformed and the exception that detected
     * it.
     *
     * @param aMessage
     *            what is malformed, and where
     * @param aCause
     *            the exception that detected it
     */
    public XptFormatException(String aMessage, Throwable aCause)
    {
        super(aMessage, aCause);
    }
}

/*
 * Derived from theshoeshiner/sas-utils (https://github.com/theshoeshiner/sas-utils), licensed under
 * the Apache License, Version 2.0.
 *
 * Changed by P300: repackaged from org.thshsh.sas to net.cumba.sasutils, reduced to a read-only
 * reader, annotated for null-safety, and adapted to this project's build and static-analysis gates.
 * See this module's README.md for the full attribution notice and LICENSE-APACHE-2.0.txt for the
 * licence.
 */
package net.cumba.sasutils.bdat;

import java.time.LocalDateTime;
import net.cumba.sasutils.SasConstants;
import org.jspecify.annotations.Nullable;
import org.thshsh.struct.StructEntity;
import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenPrefix;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction —
// hence the Init suppression.
/**
 * The fourth block of the SAS7BDAT file header, read after {@link Header3}: the SAS release, the
 * SAS server type, the operating system version, vendor and name (fixed-width text) and one more
 * timestamp. {@link ParserBdat} reads this block but does not store it on the dataset.
 */
@SuppressWarnings("NullAway.Init")
@StructEntity(trimAndPad = true)
public class Header4
{

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.Bytes, constant = "0000000000000000", validate = false)
    })
    @StructToken(order = 2, length = 8)
    public String sasRelease;

    @StructToken(order = 3, length = 16)
    public String sasServer;

    @StructToken(order = 4, length = 16)
    public String osVersion;

    @StructToken(order = 5, length = 16)
    public String osVendor;

    @StructToken(order = 6, length = 16)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.Bytes,
                    constant = "0000000000000000000000000000000000000000000000000000000000000000",
                    validate = false),
            @StructToken(type = TokenType.Bytes, constant = "00000000", validate = false), // TODO
                                                                                           // int,
                                                                                           // page
                                                                                           // sequence
                                                                                           // signature?
                                                                                           // (value
                                                                                           // is
                                                                                           // close
                                                                                           // to the
                                                                                           // value
                                                                                           // at
                                                                                           // start
                                                                                           // of
                                                                                           // each
                                                                                           // Page
                                                                                           // Offset
                                                                                           // Table)
            @StructToken(type = TokenType.Bytes, constant = "00000000", validate = false)
    })
    public String osName;

    @StructToken(order = 7)
    public Double otherTimestamp;

    public String getSasRelease()
    {
        return sasRelease;
    }


    public void setSasRelease(String sasRelease)
    {
        this.sasRelease = sasRelease;
    }


    public String getSasServer()
    {
        return sasServer;
    }


    public void setSasServer(String sasServer)
    {
        this.sasServer = sasServer;
    }


    public String getOsVersion()
    {
        return osVersion;
    }


    public void setOsVersion(String osVersion)
    {
        this.osVersion = osVersion;
    }


    public String getOsVendor()
    {
        return osVendor;
    }


    public void setOsVendor(String osVendor)
    {
        this.osVendor = osVendor;
    }


    public String getOsName()
    {
        return osName;
    }


    public void setOsName(String osName)
    {
        this.osName = osName;
    }


    /**
     * The timestamp at the end of this block as a date-time, converted like the creation time
     * (seconds since 1960-01-01, fractional seconds floored). What SAS records there is not
     * established by this reader.
     *
     * @return the timestamp, or {@code null} when the stored value is no date-time
     */
    public @Nullable LocalDateTime getTimestamp()
    {
        return SasConstants.toDateTime(otherTimestamp);
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("Header4 [sasRelease=");
        builder.append(sasRelease);
        builder.append(", sasServer=");
        builder.append(sasServer);
        builder.append(", osVersion=");
        builder.append(osVersion);
        builder.append(", osVendor=");
        builder.append(osVendor);
        builder.append(", osName=");
        builder.append(osName);
        builder.append(", timestamp=");
        builder.append(getTimestamp());
        builder.append("]");
        return builder.toString();
    }

}

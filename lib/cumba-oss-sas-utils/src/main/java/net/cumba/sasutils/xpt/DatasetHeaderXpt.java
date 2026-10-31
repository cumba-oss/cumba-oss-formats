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

import java.time.LocalDateTime;

import org.jspecify.annotations.Nullable;
import org.thshsh.struct.StructEntity;
import org.thshsh.struct.StructToken;
import org.thshsh.struct.StructTokenPrefix;
import org.thshsh.struct.StructTokenSuffix;
import org.thshsh.struct.TokenType;

/**
 * This includes the MEMBER header and the NAMESTR header
 *
 */
// @StructToken fields are populated by the org.thshsh.struct deserialiser after construction, so
// the default constructor does not initialise them — hence the Init suppression.
@SuppressWarnings("NullAway.Init")
@StructEntity(charset = LibraryXpt.METADATA_TEXT_CHARSET_NAME, trimAndPad = true)
public class DatasetHeaderXpt
{

    public static final String SPACES_2 = "  ";

    public static final String DATASET_HEADER_STRING = XptConstants.HEADER_TAG
            + "MEMBER  HEADER RECORD!!!!!!!00000000000000000160000000";

    public static final String DESCRIPTOR_HEADER_STRING = XptConstants.HEADER_TAG
            + "DSCRPTR HEADER RECORD!!!!!!!000000000000000000000000000000  SAS     ";

    public static final String VARIABLES_HEADER_STRING = XptConstants.HEADER_TAG
            + "NAMESTR HEADER RECORD!!!!!!!000000";

    public static final String VARIABLES_FOOTER = "00000000000000000000  ";

    public static final String SAS_TYPE = "SASDATA ";

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.String, constant = DATASET_HEADER_STRING)
    })
    @StructToken(order = 1, length = 4)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.String, constant = SPACES_2)
    })
    public String variableDescriptorSize;

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.String, constant = DESCRIPTOR_HEADER_STRING)
    })
    @StructToken(order = 3, length = 8)
    public String name;

    @StructToken(order = 4, constant = SAS_TYPE)
    public String sasType;

    @StructToken(order = 5, length = 8)
    public String version;

    @StructToken(order = 6, length = 8)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.String, constant = XptConstants.SPACES_24)
    })
    public String os;

    @StructToken(order = 7, length = 16)
    public String createdString;

    @StructToken(order = 8, length = 16)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.String, constant = XptConstants.SPACES_16)
    })
    public String modifiedString;

    @StructToken(order = 9, length = 40)
    public String label;

    // have only ever seen blank
    @StructToken(order = 10, length = 8)
    public String type;

    @StructTokenPrefix(
    {
            @StructToken(type = TokenType.String, constant = VARIABLES_HEADER_STRING)
    })
    @StructToken(order = 12, length = 4)
    @StructTokenSuffix(
    {
            @StructToken(type = TokenType.String, constant = VARIABLES_FOOTER)
    })
    public String variableCountString;

    public String getVariableDescriptorSize()
    {
        return variableDescriptorSize;
    }


    public void setVariableDescriptorSize(String descriptorSizeString)
    {
        this.variableDescriptorSize = descriptorSizeString;
    }


    public String getName()
    {
        return name;
    }


    public void setName(String name)
    {
        this.name = name;
    }


    public String getVersion()
    {
        return version;
    }


    public void setVersion(String version)
    {
        this.version = version;
    }


    public String getOs()
    {
        return os;
    }


    public void setOs(String os)
    {
        this.os = os;
    }


    public String getCreatedString()
    {
        return createdString;
    }


    public void setCreatedString(String createdString)
    {
        this.createdString = createdString;
    }


    public String getModifiedString()
    {
        return modifiedString;
    }


    public void setModifiedString(String modifiedString)
    {
        this.modifiedString = modifiedString;
    }


    public String getLabel()
    {
        return label;
    }


    public void setLabel(String label)
    {
        this.label = label;
    }


    public String getType()
    {
        return type;
    }


    public void setType(String type)
    {
        this.type = type;
    }


    public String getVariableCountString()
    {
        return variableCountString;
    }


    /**
     * Returns the number of variables of this member, parsed from the count field of the
     * {@code NAMESTR HEADER RECORD}; that many NAMESTR records follow it.
     *
     * @return the variable count
     * @throws NumberFormatException
     *             if the field is not a decimal integer
     */
    public Integer getVariableCount()
    {
        return Integer.valueOf(variableCountString);
    }


    /**
     * Tells whether this member's NAMESTR (variable descriptor) records are 140 bytes long, the
     * standard size, as declared in the {@code MEMBER HEADER RECORD}; the alternative is 136 bytes
     * (VAX/VMS).
     *
     * @return {@code true} if the declared descriptor size is 140
     * @throws NumberFormatException
     *             if the size field is not a decimal integer
     */
    public Boolean getDescriptor140()
    {
        return Integer.valueOf(variableDescriptorSize).equals(140);
    }


    /**
     * Returns the member's last-modification timestamp, parsed from the member header's
     * {@code ddMMMyy:HH:mm:ss} field by {@link ParserXpt#parseDateTime(String)} (two-digit year
     * windowed as {@link LibraryXpt#dateTimeFormat()} describes). Unparseable text is an absent
     * timestamp.
     *
     * @return the modification date-time, without time zone, or {@code null} if the field does not
     *         parse
     */
    public @Nullable LocalDateTime getModified()
    {
        return ParserXpt.parseDateTimeOrAbsent(modifiedString);
    }


    /**
     * Returns the member's creation timestamp, parsed from the member header's
     * {@code ddMMMyy:HH:mm:ss} field by {@link ParserXpt#parseDateTime(String)} (two-digit year
     * windowed as {@link LibraryXpt#dateTimeFormat()} describes). Unparseable text is an absent
     * timestamp.
     *
     * @return the creation date-time, without time zone, or {@code null} if the field does not
     *         parse
     */
    public @Nullable LocalDateTime getCreated()
    {
        return ParserXpt.parseDateTimeOrAbsent(createdString);
    }


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("DatasetXpt [");

        builder.append("variableDescriptorSize=");
        builder.append(variableDescriptorSize);
        builder.append(", name=");
        builder.append(name);
        builder.append(", version=");
        builder.append(version);
        builder.append(", os=");
        builder.append(os);
        builder.append(", createdString=");
        builder.append(createdString);
        builder.append(", modifiedString=");
        builder.append(modifiedString);
        builder.append(", label=");
        builder.append(label);
        builder.append(", type=");
        builder.append(type);
        builder.append(", variableCount=");
        builder.append(variableCountString);
        builder.append("]");
        return builder.toString();
    }

}

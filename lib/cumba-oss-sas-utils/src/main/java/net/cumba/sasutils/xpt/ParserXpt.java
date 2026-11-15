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

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.cumba.sasutils.Parser;
import net.cumba.sasutils.SasConstants;
import net.cumba.sasutils.StrictText;
import net.cumba.sasutils.TextDecodingException;
import net.cumba.sasutils.VariableType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.thshsh.struct.ByteOrder;
import org.thshsh.struct.ConstantMismatchException;
import org.thshsh.struct.Struct;

/**
 * Parses an XPT (SAS transport version 5, SAS technical note TS-140) file into a
 * {@link LibraryXpt}: the library header, then for each member its header records and NAMESTR
 * variable descriptors, recording the byte offset where the member's observations start. The file
 * is read in 80-byte records. Only the standard 140-byte NAMESTR layout is accepted.
 * <p>
 * Malformed input fails as an {@link XptFormatException}, an {@link IOException}. Damage to the
 * file layout fails the parse, because nothing after it can be located. A NAMESTR record that
 * describes an impossible variable, or a second variable of one name, is a defect of its member
 * only: the parse records it on that {@link DatasetXpt} ({@link DatasetXpt#getDefect()}), the
 * listing and the other members still read, and only opening that member fails. Each variable's
 * type is decoded once here, so a member without a defect never fails later on its own metadata. A
 * header timestamp that does not parse is no failure: the model reports it as absent (the SAS7BDAT
 * reader's rule for a timestamp that is no date-time).
 * <p>
 * XPT records no encoding. The text of the member headers and NAMESTR records is read
 * byte-preserving ({@link LibraryXpt#METADATA_TEXT_CHARSET_NAME}) and then checked here: the
 * dataset label and the variable labels are decoded with the caller's charset
 * ({@link #parseLibrary(File, boolean, Charset)}), strictly, and the dataset, variable, format and
 * informat names must be ASCII (the transport version 5 naming rule). A label the charset cannot
 * decode, or a name with a byte of 0x80 or above, is a defect of its member only, like a NAMESTR
 * defect: the member is listed, opening it fails naming the field, the charset and the bytes.
 */
public class ParserXpt implements Parser
{

    private static final Logger LOGGER = LoggerFactory.getLogger(ParserXpt.class);

    /**
     * How many bytes from the start of a header or NAMESTR record a layout mismatch logs, in hex,
     * at DEBUG: the five 80-byte records of a member header, the longest struct read here (the
     * library header is three, a NAMESTR record 140 bytes).
     */
    private static final int MISMATCH_DUMP = 400;

    /** The mark set before each struct read, so a mismatch can go back to log the record. */
    private static final int MISMATCH_MARK = 1024;

    /** The token number the struct reader puts at the start of its mismatch message. */
    private static final Pattern MISMATCH_TOKEN = Pattern.compile("^Token \\d+");

    public static final String STANDARD_EXTENSION = "xpt";

    /**
     * Reads the metadata of every member of an XPT file; same as {@code parseLibrary(file, true)}.
     *
     * @param file
     *            the XPT file to read
     * @return the library with its members in file order
     * @throws XptFormatException
     *             if the file is not a well-formed XPT file; see
     *             {@link #parseLibrary(File, boolean)}
     * @throws IOException
     *             if the file cannot be read, or ends inside a header record
     */
    @Override
    public LibraryXpt parseLibrary(File file) throws IOException
    {
        return parseLibrary(file, true);
    }


    /**
     * Reads the metadata of an XPT file; observations are not decoded.
     *
     * @param file
     *            the XPT file to read
     * @param aParseAllTables
     *            {@code true} to scan past each member's observation records for further members;
     *            {@code false} to read the first member only
     * @return the library with its members in file order (a member whose variables cannot be read
     *         carries its defect, see {@link DatasetXpt#getDefect()}: a variable with a type other
     *         than numeric or character, a numeric variable that is not 1 to 8 bytes long or a
     *         character one shorter than 1 byte, or two variables of the member sharing a name,
     *         compared case-insensitively as SAS does)
     * @throws XptFormatException
     *             if the file layout is damaged: a header record does not match its layout, a
     *             member declares NAMESTR records of another size than 140 bytes (136 is the
     *             VAX/VMS layout), the NAMESTR size or variable count is not a number, or the
     *             observation header record does not follow a member's NAMESTR records
     * @throws IOException
     *             if the file cannot be read, or ends inside a header record (an
     *             {@link java.io.EOFException})
     */
    public LibraryXpt parseLibrary(File file, boolean aParseAllTables) throws IOException
    {
        return parseLibrary(file, aParseAllTables, StandardCharsets.UTF_8);
    }


    /**
     * Reads the metadata of an XPT file, decoding its labels with {@code aTextCharset};
     * observations are not decoded. XPT records no encoding, so the charset is the caller's choice;
     * the library keeps it ({@link LibraryXpt#getTextCharset()}) for the character values it
     * streams.
     * <p>
     * A dataset or variable label {@code aTextCharset} cannot decode (malformed or unmappable
     * bytes), and a dataset, variable, format or informat name holding a byte of 0x80 or above
     * (names are ASCII in transport version 5, whatever the charset), make their member defective
     * ({@link DatasetXpt#getDefect()}): the member is listed and the other members read, opening it
     * fails with a message naming the member, the variable or "dataset label", the field, the
     * charset and the bytes in hex. A defective member's {@link DatasetXpt#getName() name} is its
     * byte-preserved text (each byte one char); its {@link DatasetXpt#getLabel() label} is
     * {@code null} when the dataset label is the text that could not be decoded.
     *
     * @param file
     *            the XPT file to read
     * @param aParseAllTables
     *            {@code true} to scan past each member's observation records for further members;
     *            {@code false} to read the first member only
     * @param aTextCharset
     *            the charset of the labels (and of the character values streamed later)
     * @return the library with its members in file order; see {@link #parseLibrary(File, boolean)}
     *         for the NAMESTR defects a member can carry
     * @throws XptFormatException
     *             if the file layout is damaged; see {@link #parseLibrary(File, boolean)}
     * @throws IOException
     *             if the file cannot be read, or ends inside a header record
     */
    public LibraryXpt parseLibrary(File file, boolean aParseAllTables, Charset aTextCharset)
        throws IOException
    {

        LibraryXpt library = new LibraryXpt(file);
        library.textCharset = aTextCharset;

        try (XptInputStream input = new XptInputStream(library.getRandomAccessFileInputStream(),
                80))
        {

            Struct<LibraryHeaderXpt> s = Struct.create(LibraryHeaderXpt.class);
            Struct<DatasetHeaderXpt> dsHeaderStruct = Struct.create(DatasetHeaderXpt.class);

            library.header = unpack(s, input, "library header");

            LOGGER.debug("library header: {}", library.header);

            boolean nextMember = false;

            SasConstants.debugBytes(input, 80);

            // skip padding after header
            input.nextPage();

            do
            {

                DatasetHeaderXpt header = unpack(dsHeaderStruct, input, "member header");

                LOGGER.debug("dataset header: {}", header);

                DatasetXpt dataset = new DatasetXpt(library, header);

                library.getDatasets().add(dataset);

                String member = "XPT member " + header.getName();

                if (!declares140ByteNamestrs(header, member))
                {
                    // 136 is the VAX/VMS layout; no reader for it exists (the VariableXpt136
                    // stub only threw), so the member is refused by name.
                    throw new XptFormatException("XPT member declares "
                            + Integer.parseInt(header.getVariableDescriptorSize().trim())
                            + "-byte NAMESTR records; only the standard 140-byte layout is"
                            + " supported (136 is the VAX/VMS layout)");
                }

                Struct<VariableXpt140> variableStruct = Struct.create(VariableXpt140.class)
                        .byteOrder(ByteOrder.Big);

                int variableCount = variableCount(header, member);
                Map<String, Integer> names = new HashMap<>();
                for (int i = 0; i < variableCount; i++)
                {
                    VariableXpt variable = unpack(variableStruct, input,
                            member + " NAMESTR record " + (i + 1));
                    if (dataset.defect == null)
                    {
                        dataset.defect = defectOf(variable, i + 1, names, member);
                    }
                    LOGGER.debug("variable: {}", variable);
                    dataset.getVariables().add(variable);
                }

                XptFormatException textDefect = decodeText(dataset, aTextCharset, member);
                if (dataset.defect == null)
                {
                    dataset.defect = textDefect;
                }

                LOGGER.debug("position: {}", input.getPosition());
                LOGGER.debug("page position: {}", input.getPagePosition());

                SasConstants.debugBytes(input, 79);

                // skip to the next page if we are not already there
                input.nextPage();

                LOGGER.debug("position after page: {}", input.getPosition());
                LOGGER.debug("searching for observations");

                SasConstants.debugBytes(input, 79);

                // this page should be a header
                if (!input.isHeader())
                {
                    throw new XptFormatException(
                            member + ": the OBS header record does not follow its NAMESTR records"
                                    + " (observation header not found)");
                }

                // force skip to the next page where observations should be
                input.nextPage(true);

                dataset.observationStartByte = input.getPosition();
                LOGGER.debug("observationStartByte: {}", dataset.observationStartByte);

                // now skip all data pages until we find another header, which implies multiple
                // datasets

                // check for labelheader

                LOGGER.debug("searching for next dataset");

                if (aParseAllTables)
                {
                    // force skip pages until we fund another header
                    nextMember = input.isHeader();
                    while (!nextMember && input.nextPage(true))
                    {
                        nextMember = input.isHeader();
                    }

                    LOGGER.debug("nextMember: {}", nextMember);
                }

            }
            while (nextMember);

            return library;
        }
    }


    /**
     * Unpacks one header or NAMESTR record. The struct reader checks the constant parts of the
     * layout and reports a mismatch unchecked; that is malformed input, so it becomes an
     * {@link XptFormatException}.
     * <p>
     * UT-C7-2 (PLAN-databrowser-ui-test-campaign): the message is plain text. The struct reader's
     * own message holds the bytes it found, decoded as text (control characters and U+FFFD in a
     * file that is no transport file at all), and that text reached the user's error message and,
     * through the cause, every logged stack. Now a first record that does not match says the file
     * is no transport file; a later one names the record and its byte offset. The record's bytes
     * are logged in hex at DEBUG only, and the cause keeps the struct reader's stack and token
     * number without its text.
     */
    private static <T> T unpack(Struct<T> aStruct, XptInputStream aInput, String aWhat)
        throws IOException
    {
        long start = aInput.getPosition();
        aInput.mark(MISMATCH_MARK);
        try
        {
            return aStruct.unpackEntity(aInput);
        }
        catch (ConstantMismatchException e)
        {
            if (LOGGER.isDebugEnabled())
            {
                aInput.reset();
                LOGGER.debug("XPT {} record at byte {} does not match the layout; its bytes: {}",
                        aWhat, start, HexFormat.of().formatHex(aInput.readNBytes(MISMATCH_DUMP)));
            }
            String message = start == 0
                    ? "Not a SAS transport (XPT) file: the " + aWhat + " record is missing"
                    : "Not a well-formed XPT file: the " + aWhat + " record at byte " + start
                            + " does not match the transport layout";
            throw new XptFormatException(message, LayoutMismatchException.of(e));
        }
    }

    /**
     * The struct reader's {@link ConstantMismatchException} without the found bytes: its token
     * number and its stack (UT-C7-2, see {@link #unpack}).
     */
    static final class LayoutMismatchException extends RuntimeException
    {

        private static final long serialVersionUID = 1L;

        private LayoutMismatchException(String aMessage)
        {
            super(aMessage);
        }


        static LayoutMismatchException of(ConstantMismatchException aMismatch)
        {
            Matcher token = MISMATCH_TOKEN.matcher(String.valueOf(aMismatch.getMessage()));
            LayoutMismatchException plain = new LayoutMismatchException(
                    (token.find() ? token.group() : "A token") + " does not hold its constant");
            plain.setStackTrace(aMismatch.getStackTrace());
            return plain;
        }
    }

    private static boolean declares140ByteNamestrs(DatasetHeaderXpt aHeader, String aMember)
        throws XptFormatException
    {
        try
        {
            return aHeader.getDescriptor140();
        }
        catch (NumberFormatException e)
        {
            throw new XptFormatException(aMember + ": the NAMESTR record size '"
                    + aHeader.getVariableDescriptorSize() + "' is not a number", e);
        }
    }


    private static int variableCount(DatasetHeaderXpt aHeader, String aMember)
        throws XptFormatException
    {
        try
        {
            return aHeader.getVariableCount();
        }
        catch (NumberFormatException e)
        {
            throw new XptFormatException(aMember + ": the variable count '"
                    + aHeader.getVariableCountString() + "' is not a number", e);
        }
    }


    /**
     * Decodes the member's text fields read byte-preserving: the dataset label and every variable
     * label with {@code aCharset}, strictly; the dataset, variable, format and informat names must
     * be ASCII. A decoded label replaces the byte-preserved one; a label that does not decode stays
     * byte-preserved (a variable's, the member is defective) or is dropped (the dataset label,
     * {@link DatasetXpt#getLabel()} then returns {@code null}).
     *
     * @return the member's first text defect, or {@code null} if all of its text decodes
     */
    private static @Nullable XptFormatException decodeText(DatasetXpt aDataset, Charset aCharset,
            String aMember)
    {
        DatasetHeaderXpt header = aDataset.header;
        XptFormatException first = nonAscii(header.getName(), aMember, "the dataset name");
        try
        {
            header.setLabel(decodeStrictly(header.getLabel(), aCharset));
        }
        catch (TextDecodingException e)
        {
            aDataset.labelUndecodable = true;
            first = firstOf(first, undecodable(e, aMember, "the dataset label", aCharset));
        }
        int number = 0;
        for (VariableXpt variable : aDataset.getVariables())
        {
            number++;
            String where = aMember + " variable " + number;
            first = firstOf(first, nonAscii(variable.getName(), where, "the variable name"));
            first = firstOf(first, nonAscii(variable.getFormatTypeString(),
                    where + " (" + variable.getName() + ")", "the format name"));
            first = firstOf(first, nonAscii(variable.getInformatTypeString(),
                    where + " (" + variable.getName() + ")", "the informat name"));
            try
            {
                variable.setLabel(decodeStrictly(variable.getLabel(), aCharset));
            }
            catch (TextDecodingException e)
            {
                first = firstOf(first, undecodable(e, where + " (" + variable.getName() + ")",
                        "the label", aCharset));
            }
        }
        return first;
    }


    private static @Nullable XptFormatException firstOf(@Nullable XptFormatException aFirst,
            @Nullable XptFormatException aNext)
    {
        return aFirst != null ? aFirst : aNext;
    }


    /**
     * The defect of a name field that holds a byte of 0x80 or above, or {@code null} if it is
     * ASCII. The field was read byte-preserving, so each char is one byte.
     */
    private static @Nullable XptFormatException nonAscii(@Nullable String aByteText, String aWhere,
            String aField)
    {
        if (aByteText == null)
        {
            return null;
        }
        for (int i = 0; i < aByteText.length(); i++)
        {
            if (aByteText.charAt(i) >= 0x80)
            {
                byte[] bytes = aByteText.getBytes(StandardCharsets.ISO_8859_1);
                return new XptFormatException(aWhere + ": " + aField + " holds the non-ASCII byte "
                        + StrictText.hex(bytes, i, 1) + " at byte " + (i + 1)
                        + "; names in an XPT (transport version 5) file are ASCII, whatever the"
                        + " charset");
            }
        }
        return null;
    }


    private static XptFormatException undecodable(TextDecodingException aCause, String aWhere,
            String aField, Charset aCharset)
    {
        return new XptFormatException(aWhere + ": " + aField + " cannot be decoded with charset "
                + aCharset.name() + " (bytes " + aCause.getHexBytes() + " at byte "
                + (aCause.getByteOffset() + 1) + " of the field)."
                + StrictText.truncationHint(aCause), aCause);
    }


    /** Decodes a field read byte-preserving (each char one byte) with {@code aCharset}. */
    private static String decodeStrictly(String aByteText, Charset aCharset)
        throws TextDecodingException
    {
        byte[] bytes = aByteText.getBytes(StandardCharsets.ISO_8859_1);
        return StrictText.decode(bytes, 0, bytes.length, aCharset);
    }


    /**
     * The defect of one NAMESTR record, which concerns its member only: the record is read
     * completely, so the next record, the next member and the library listing are still located.
     *
     * @return the defect, or {@code null} if the variable is readable
     */
    private static @Nullable XptFormatException defectOf(VariableXpt aVariable, int aNumber,
            Map<String, Integer> aNames, String aMember)
    {
        try
        {
            checkVariable(aVariable, aMember + " variable " + aNumber);
            checkUniqueName(aVariable, aNumber, aNames, aMember);
            return null;
        }
        catch (XptFormatException e)
        {
            return e;
        }
    }


    /**
     * Refuses a NAMESTR record no reader can use: a type other than numeric (1) or character (2), a
     * numeric length outside 1 to 8 bytes (an IBM double has 8; the decoders reject more), or a
     * character length below 1 (a length beyond 32767 reads as negative from the 2-byte field).
     */
    private static void checkVariable(VariableXpt aVariable, String aWhere)
        throws XptFormatException
    {
        VariableType type;
        try
        {
            type = aVariable.getType();
        }
        catch (IllegalArgumentException e)
        {
            throw new XptFormatException(aWhere + " (" + aVariable.getName() + "): "
                    + e.getMessage() + "; only 1 (numeric) and 2 (character) exist", e);
        }
        int length = aVariable.getLength();
        boolean possible = type == VariableType.NUMERIC ? length >= 1 && length <= 8 : length >= 1;
        if (!possible)
        {
            throw new XptFormatException(aWhere + " (" + aVariable.getName() + "): a "
                    + type.toString().toLowerCase(Locale.ROOT) + " variable of length " + length
                    + " cannot be read");
        }
    }


    /**
     * Refuses a second variable of the same name in one member. SAS variable names are
     * case-insensitive, so {@code VAL1} and {@code val1} are the same name; a table cannot hold
     * both, and by-name access would resolve arbitrarily.
     */
    private static void checkUniqueName(VariableXpt aVariable, int aNumber,
            Map<String, Integer> aNames, String aMember)
        throws XptFormatException
    {
        // the struct reader fills nname with the trimmed field, never null
        String name = aVariable.getName();
        Integer earlier = aNames.putIfAbsent(name.toUpperCase(Locale.ROOT), aNumber);
        if (earlier != null)
        {
            throw new XptFormatException(aMember + ": variable " + aNumber + " is named '" + name
                    + "', the name of variable " + earlier
                    + " (SAS variable names are case-insensitive)");
        }
    }


    /**
     * Parses an XPT header timestamp of the form {@code ddMMMyy:HH:mm:ss} (English month
     * abbreviation, any letter case) with the two-digit year window of
     * {@link LibraryXpt#dateTimeFormat()}; a four-digit year is taken literally. Text that does not
     * parse throws a {@code DateTimeParseException}.
     *
     * @param s
     *            the timestamp text of a header field
     * @return the date-time, without time zone
     */
    public static LocalDateTime parseDateTime(String s)
    {
        return LocalDateTime.from(LibraryXpt.dateTimeFormat().parse(s));

    }


    /**
     * {@link #parseDateTime(String)} for a header field of a file: text that does not parse is an
     * absent timestamp, not a failure.
     *
     * @param s
     *            the timestamp text of a header field
     * @return the date-time, without time zone, or {@code null} if the text does not parse
     */
    static @Nullable LocalDateTime parseDateTimeOrAbsent(String s)
    {
        try
        {
            return parseDateTime(s);
        }
        catch (DateTimeException e)
        {
            return null;
        }
    }

}

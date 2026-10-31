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

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.cumba.sasutils.Dataset;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.Variable;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.jspecify.annotations.Nullable;

// variables is built lazily by getVariables(); the constructor only sets header, so it does not
// initialise variables — hence the Init suppression.
/**
 * One dataset (member) of an XPT (SAS transport version 5) library: the member header records, the
 * variables described by its NAMESTR records, and the byte offset at which its observation records
 * start. Observations are read on demand by {@link ObservationIteratorXpt}. The format records no
 * row count, so {@link #getRowCount()} always returns {@code null}.
 * <p>
 * A member whose NAMESTR records describe a variable no reader can use, or two variables of one
 * name, carries that {@link #getDefect() defect}: it is listed with the variables as recorded, and
 * opening it fails ({@link #requireReadable()}, and every observation stream or iterator of it).
 * The other members of the file are not affected.
 */
@SuppressWarnings("NullAway.Init")
public class DatasetXpt extends Dataset
{

    protected DatasetHeaderXpt header;

    protected List<VariableXpt> variables;

    protected long observationStartByte;

    /** The first defect of the member's NAMESTR records, recorded by {@link ParserXpt}. */
    protected @Nullable XptFormatException defect;

    /** Whether the dataset label could not be decoded with the library's charset. */
    protected boolean labelUndecodable;

    /**
     * Creates a member of {@code lib} described by {@code header}; {@link ParserXpt} then adds the
     * variables and records the observation start byte.
     *
     * @param lib
     *            the library (file) the member belongs to
     * @param header
     *            the member's parsed header records
     */
    public DatasetXpt(LibraryXpt lib, DatasetHeaderXpt header)
    {
        super(lib);
        this.header = header;
    }


    @Override
    public String getName()
    {
        return header.getName();
    }


    @Override
    public void setName(String name)
    {
        header.setName(name);
    }


    /**
     * Returns the dataset label stored in the member header, decoded with the library's
     * {@link LibraryXpt#getTextCharset() text charset}.
     *
     * @return the dataset label, or {@code null} if it could not be decoded with that charset (the
     *         member then carries that {@link #getDefect() defect})
     */
    public @Nullable String getLabel()
    {
        return labelUndecodable ? null : header.getLabel();
    }


    /**
     * Replaces the dataset label held in the member header object; the file is not changed.
     *
     * @param label
     *            the new dataset label
     */
    public void setLabel(String label)
    {
        header.setLabel(label);
    }


    @Override
    public String getType()
    {
        return header.getType();
    }


    @Override
    public void setType(String type)
    {
        header.setType(type);
    }


    @Override
    public List<VariableXpt> getVariables()
    {
        if (variables == null)
        {
            variables = new ArrayList<>();
        }
        return variables;
    }


    @SuppressWarnings("unchecked")
    @Override
    public void setVariables(List<? extends Variable> variables)
    {
        this.variables = (List<VariableXpt>) variables;
        resetVariableMaps();
    }


    public long getObservationStartByte()
    {
        return observationStartByte;
    }


    public void setObservationStartByte(long observationStartByte)
    {
        this.observationStartByte = observationStartByte;
    }


    /**
     * Describes the defect that makes this member unreadable, as {@link ParserXpt} found it in the
     * member's NAMESTR records; {@link #requireReadable()} throws it.
     *
     * @return the defect's message, or {@code null} if the member can be read
     */
    public @Nullable String getDefect()
    {
        XptFormatException found = defect;
        return found == null ? null : String.valueOf(found.getMessage());
    }


    /**
     * Fails if this member cannot be read; call it before using the member's variables or
     * observations.
     *
     * @throws XptFormatException
     *             the member's {@link #getDefect() defect} (a new exception, with the parser's
     *             exception as its cause and its message)
     */
    public void requireReadable() throws XptFormatException
    {
        XptFormatException found = defect;
        if (found != null)
        {
            throw opening(found);
        }
    }


    /**
     * {@inheritDoc}
     * <p>
     * A member with a {@link #getDefect() defect} is not streamed: {@code is} is closed and an
     * {@link IllegalStateException} is thrown whose cause is the {@link XptFormatException}.
     */
    @Override
    public Stream<Observation> streamObservations(RandomAccessFileInputStream is)
    {
        XptFormatException found = defect;
        if (found != null)
        {
            IllegalStateException refusal = new IllegalStateException(opening(found));
            try
            {
                is.close();
            }
            catch (IOException e)
            {
                refusal.addSuppressed(e);
            }
            throw refusal;
        }
        return super.streamObservations(is);
    }


    /**
     * The failure of an attempt to open a member with {@code aDefect}: a new exception, so its
     * stack names the attempt, with the parser's defect as its cause and its message.
     */
    private static XptFormatException opening(XptFormatException aDefect)
    {
        return new XptFormatException(String.valueOf(aDefect.getMessage()), aDefect);
    }


    @Override
    public @Nullable LocalDateTime getModified()
    {
        return header.getModified();
    }


    @Override
    public @Nullable LocalDateTime getCreated()
    {
        return header.getCreated();
    }


    /**
     * {@inheritDoc}
     * <p>
     * Character values are decoded with the charset the library was parsed with
     * ({@link LibraryXpt#getTextCharset()}).
     */
    @Override
    protected Stream<Observation> createObservationStream(RandomAccessFileInputStream is)
    {
        LibraryXpt library = getLibrary();
        Charset charset = library == null ? StandardCharsets.UTF_8 : library.getTextCharset();
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(
                new ObservationIteratorXpt(this, charset, is), Spliterator.NONNULL), false);
    }


    @Override
    public @Nullable LibraryXpt getLibrary()
    {
        return (LibraryXpt) super.getLibrary();
    }


    @Override
    public @Nullable Long getRowCount()
    {
        return null;
    }
}

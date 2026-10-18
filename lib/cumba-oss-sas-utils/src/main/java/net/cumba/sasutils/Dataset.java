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

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.jspecify.annotations.Nullable;

// variableMap / variableMapIgnoreCase are lazily built by initVariableMaps() and null-guarded at
// every read, so the constructor does not initialise them — hence the Init suppression.
/**
 * One SAS dataset (a member of a {@link Library}): its name, type, timestamps and variables, and a
 * stream of its observations. The format-specific subclasses (XPT, SAS7BDAT) supply the metadata
 * and the observation reader.
 * <p>
 * The name-to-variable lookup maps behind {@link #getVariable(String)} and
 * {@link #getVariableIgnoreCase(String)} are built lazily from {@link #getVariables()} and dropped
 * by {@link #setVariables(List)}, which makes the next lookup rebuild them. Instances are mutable
 * and not safe for concurrent use.
 */
@SuppressWarnings("NullAway.Init")
public abstract class Dataset
{

    protected @Nullable Library library;

    protected Map<String, Variable> variableMap;

    protected Map<String, Variable> variableMapIgnoreCase;

    protected Dataset(@Nullable Library l)
    {
        this.library = l;
    }


    /**
     * Looks up a variable by its exact, case-sensitive name.
     *
     * @param name
     *            the variable name as {@link Variable#getName()} returns it
     * @return the variable, or an empty {@code Optional} if no variable has that name (variables
     *         without a name are never found)
     */
    public Optional<? extends Variable> getVariable(String name)
    {
        return Optional.ofNullable(getVariableMap().get(name));
    }


    /**
     * Looks up a variable by name, ignoring case (both sides lower-cased with {@link Locale#ROOT}).
     *
     * @param name
     *            the variable name in any letter case; {@code null} yields an empty result
     * @return the variable, or an empty {@code Optional} if none matches. If several variables
     *         differ only in letter case, the last one in {@link #getVariables()} order is
     *         returned.
     */
    public Optional<? extends Variable> getVariableIgnoreCase(String name)
    {
        if (name == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(getVariableMapIgnoreCase().get(name.toLowerCase(Locale.ROOT)));
    }


    /**
     * Returns the dataset (member) name as stored in the file's metadata.
     *
     * @return the dataset name
     */
    public abstract String getName();


    /**
     * Replaces the dataset name held in this object's metadata; the file itself is not changed.
     *
     * @param name
     *            the new dataset name
     */
    public abstract void setName(String name);


    /**
     * Returns the dataset type (the SAS member type attribute) as stored in the file's metadata.
     *
     * @return the dataset type, or {@code null} when the format has no such field
     */
    public abstract @Nullable String getType();


    /**
     * Replaces the dataset type held in this object's metadata; implementations whose format has no
     * type field ignore the call. The file itself is not changed.
     *
     * @param type
     *            the new dataset type
     */
    public abstract void setType(String type);


    /**
     * Returns the last-modification timestamp recorded in the dataset's header.
     *
     * @return the modification date-time, without time zone, as SAS wrote it, or {@code null} when
     *         the stored value is no date-time
     */
    public abstract @Nullable LocalDateTime getModified();


    /**
     * Returns the creation timestamp recorded in the dataset's header.
     *
     * @return the creation date-time, without time zone, as SAS wrote it, or {@code null} when the
     *         stored value is no date-time
     */
    public abstract @Nullable LocalDateTime getCreated();


    /**
     * Returns the number of rows the file's metadata records for this dataset, without reading the
     * observations.
     *
     * @return the recorded row count, or {@code null} when the format records none (XPT)
     */
    public abstract @Nullable Long getRowCount();


    /**
     * Returns the dataset's variables in the order the file declares them, which is the order of
     * the values in each observation.
     *
     * @return the variable list held by this dataset (not a copy)
     */
    public abstract List<? extends Variable> getVariables();


    public Map<String, Variable> getVariableMap()
    {
        if (variableMap == null)
        {
            initVariableMaps();
        }
        return variableMap;
    }


    public Map<String, Variable> getVariableMapIgnoreCase()
    {
        if (variableMapIgnoreCase == null)
        {
            initVariableMaps();
        }
        return variableMapIgnoreCase;
    }


    protected void initVariableMaps()
    {
        variableMap = new HashMap<>();
        variableMapIgnoreCase = new HashMap<>();
        getVariables().forEach(variable ->
        {
            String name = variable.getName();
            if (name == null)
            {
                return;
            }
            variableMapIgnoreCase.put(name.toLowerCase(Locale.ROOT), variable);
            variableMap.put(name, variable);
        });
    }


    public @Nullable Library getLibrary()
    {
        return library;
    }


    /**
     * Replaces the variable list. The list must contain the implementation's own {@link Variable}
     * subclass: implementations store it with an unchecked cast, so a list of another subclass
     * fails later with a {@code ClassCastException}. Implementations call
     * {@link #resetVariableMaps()}, so the name lookups follow the new list.
     *
     * @param variables
     *            the new variable list, in observation order
     */
    public abstract void setVariables(List<? extends Variable> variables);


    /**
     * Drops the name lookup maps; the next {@link #getVariable(String)} or
     * {@link #getVariableIgnoreCase(String)} rebuilds them from {@link #getVariables()}. Called by
     * {@link #setVariables(List)}: maps built before it would otherwise keep answering for the old
     * list.
     */
    // Back to the never-built state the class-level NullAway.Init suppression already covers for
    // the constructor: both fields are null-guarded at every read.
    @SuppressWarnings("NullAway")
    protected void resetVariableMaps()
    {
        variableMap = null;
        variableMapIgnoreCase = null;
    }


    /**
     * Streams this dataset's observations, read from the file of its {@link Library}. A new
     * read-only handle on {@link Library#getFile()} is opened; close the returned stream to release
     * it.
     *
     * @return a lazy stream of the observations, in file order
     * @throws IOException
     *             if the library's file cannot be opened
     * @throws IllegalStateException
     *             if this dataset has no library, or the library holds no file
     */
    public Stream<Observation> streamObservations() throws IOException
    {
        Library lib = getLibrary();
        if (lib == null || lib.getFile() == null)
        {
            throw new IllegalStateException("Library does not hold a reference to a file");
        }
        return streamObservations(lib.getRandomAccessFileInputStream());
    }


    // The file is owned by the returned stream: its onClose handler closes it.
    /**
     * Streams this dataset's observations from {@code file}, which must be the file this dataset's
     * metadata was read from: the reader positions itself by offsets recorded in that metadata. The
     * returned stream owns the opened file and closes it when the stream is closed.
     *
     * @param file
     *            the file this dataset was parsed from
     * @return a lazy stream of the observations, in file order
     * @throws IOException
     *             if {@code file} cannot be opened for reading
     */
    @SuppressWarnings("PMD.CloseResource")
    public Stream<Observation> streamObservations(File file) throws IOException
    {
        RandomAccessFile raf = new RandomAccessFile(file, "r");
        RandomAccessFileInputStream rafis = new RandomAccessFileInputStream(raf, true);
        return streamObservations(rafis);
    }


    /**
     * Streams this dataset's observations from {@code is}, which must read the file this dataset's
     * metadata was read from, starting at its first byte. Closing the returned stream closes
     * {@code is}; an {@code IOException} from that close is rethrown as an
     * {@link IllegalStateException}.
     *
     * @param is
     *            a stream over this dataset's file; ownership passes to the returned stream
     * @return a lazy stream of the observations, in file order
     */
    public Stream<Observation> streamObservations(RandomAccessFileInputStream is)
    {
        return createObservationStream(is).onClose(() ->
        {
            try
            {
                // NOTE this ensures that we close the file if we close the obs stream
                is.close();
            }
            catch (IOException e)
            {
                throw new IllegalStateException(e);
            }
        });
    }


    protected abstract Stream<Observation> createObservationStream(RandomAccessFileInputStream is);


    @Override
    public String toString()
    {
        StringBuilder builder = new StringBuilder();
        builder.append("Dataset [getName()=");
        builder.append(getName());
        builder.append(", getType()=");
        builder.append(getType());
        builder.append("]");
        return builder.toString();
    }

}

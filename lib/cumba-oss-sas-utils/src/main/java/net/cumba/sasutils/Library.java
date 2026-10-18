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
import java.util.List;
import java.util.Optional;

import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.jspecify.annotations.Nullable;

/**
 * A SAS data library read by a {@link Parser}: the datasets (members) found in one file - for
 * SAS7BDAT also a directory of files - and the creation and modification timestamps of the file. An
 * XPT transport file can hold several datasets. Format-specific subclasses fill it in.
 */
public abstract class Library
{

    protected File file;

    protected Library(File f)
    {
        this.file = f;
    }


    /**
     * Opens a new read-only stream over this library's file, positioned at its first byte. The
     * caller owns the stream; closing it closes the underlying {@link RandomAccessFile}.
     *
     * @return a new stream over {@link #getFile()}
     * @throws IOException
     *             if the file cannot be opened for reading
     */
    public RandomAccessFileInputStream getRandomAccessFileInputStream() throws IOException
    {
        RandomAccessFile raf = new RandomAccessFile(file, "r");
        return new RandomAccessFileInputStream(raf, true);
    }


    /**
     * Returns the last-modification timestamp recorded in the library file's header.
     *
     * @return the modification date-time, without time zone, or {@code null} when the
     *         implementation has none
     */
    public abstract @Nullable LocalDateTime getModified();


    /**
     * Returns the creation timestamp recorded in the library file's header.
     *
     * @return the creation date-time, without time zone, or {@code null} when the implementation
     *         has none
     */
    public abstract @Nullable LocalDateTime getCreated();


    /**
     * Returns the datasets of this library, in the order they were read.
     *
     * @return the dataset list held by this library (not a copy)
     */
    public abstract List<? extends Dataset> getDatasets();


    /**
     * Replaces the dataset list. The list must contain the implementation's own {@link Dataset}
     * subclass: implementations store it with an unchecked cast, so a list of another subclass
     * fails later with a {@code ClassCastException}.
     *
     * @param ds
     *            the new dataset list
     */
    public abstract void setDatasets(List<? extends Dataset> ds);


    /**
     * Finds a dataset by its exact, case-sensitive name.
     *
     * @param name
     *            the dataset name as {@link Dataset#getName()} returns it
     * @return the first dataset with that name, or an empty {@code Optional} if there is none
     */
    public Optional<? extends Dataset> getDataset(String name)
    {
        return getDatasets().stream().filter(d -> d.getName().equals(name)).findFirst();
    }


    public File getFile()
    {
        return file;
    }

}

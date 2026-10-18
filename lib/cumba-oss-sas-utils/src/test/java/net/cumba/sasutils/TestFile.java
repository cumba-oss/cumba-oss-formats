package net.cumba.sasutils;

import java.io.File;
import java.net.URI;

/**
 * A test fixture file and its expected shape. The shape is usually taken from the file name: when
 * the part after the last {@code _} (before the first {@code .}) has the form
 * {@code <columns>x<rows>}, those are the expected column and row counts; otherwise both stay
 * {@code null}, meaning unchecked.
 */
public class TestFile
{

    public File file;

    public Long rows;

    public Integer columns;

    /**
     * Creates a fixture for the file at {@code uri}, taking the expected shape from its name as
     * {@link #TestFile(File)} does.
     *
     * @param uri
     *            an absolute {@code file:} URI
     * @throws IllegalArgumentException
     *             if {@code uri} is not a file URI {@link File#File(URI)} accepts
     */
    public TestFile(URI uri)
    {
        this(new File(uri));
    }


    /**
     * Creates a fixture for {@code f}, taking the expected shape from its name.
     *
     * @param f
     *            the fixture file
     * @throws NumberFormatException
     *             if the last name part splits at {@code x} into two pieces that are not both
     *             numbers
     */
    public TestFile(File f)
    {
        this.file = f;
        String[] parts = file.getName().split("\\.", 0)[0].split("_", 0);
        if (parts.length > 0)
        {
            String[] size = parts[parts.length - 1].split("x", 0);
            if (size.length == 2)
            {
                this.columns = Integer.valueOf(size[0]);
                this.rows = Long.valueOf(size[1]);
            }
        }
    }


    /**
     * Creates a fixture with an explicitly given expected shape.
     *
     * @param uri
     *            an absolute {@code file:} URI
     * @param rows
     *            the expected row count, or {@code null} for unchecked
     * @param columns
     *            the expected column count, or {@code null} for unchecked
     */
    public TestFile(URI uri, Long rows, Integer columns)
    {
        super();
        this.file = new File(uri);
        this.rows = rows;
        this.columns = columns;
    }

}

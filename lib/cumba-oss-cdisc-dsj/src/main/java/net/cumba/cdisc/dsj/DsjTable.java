package net.cumba.cdisc.dsj;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Bean class for a DataSet JSON Table.
 */
// NullAway.Init: the Lombok @Builder/@Value all-args constructor initialises every @NonNull field,
// but NullAway's field-initialization check cannot see through the generated constructor combined
// with @Builder.Default + the custom DsjTableBuilder (NullAway#917). The @NonNull contracts are
// still enforced at build() time by Lombok.
@SuppressWarnings("NullAway.Init")
@Value
@Builder
@Jacksonized
public class DsjTable
{

    /**
     * The date/time the Dataset-JSON file was created.
     */
    @NonNull
    private final String datasetJSONCreationDateTime;

    /**
     * Version of Dataset-JSON standard.
     */
    @NonNull
    @Builder.Default
    private final String datasetJSONVersion = "1.1.0";

    /**
     * Foreign key to ItemGroupDef.OID in Define / MDR.
     */
    @NonNull
    private final String itemGroupOID;

    /**
     * The table name.
     */
    @NonNull
    private final String name;

    /**
     * The table description.
     */
    @NonNull
    private final String label;

    /**
     * Basic information about variables of this table.
     */
    @NonNull
    private final DsjTableColumn[] columns;

    /**
     * The total number of records in this table.
     */
    @Builder.Default
    private final long records = -1;

    /**
     * The date/time the source database was last modified.
     */
    private final @Nullable String dbLastModifiedDateTime;

    /**
     * A unique identifier for the DataSet JSON file of this table.
     */
    private final @Nullable String fileOID;

    /**
     * URL for a metadata file describing the data.
     */
    private final @Nullable String metaDataRef;

    /**
     * See ODM definition for metadata version OID (ODM/Study/MetaDataVersion/@OID).
     */
    private final @Nullable String metaDataVersionOID;

    /**
     * The organization that generated the Dataset-JSON file.
     */
    private final @Nullable String originator;

    /**
     * See ODM definition for study OID (ODM/Study/@OID).
     */
    private final @Nullable String studyOID;

    /**
     * The computer system or database management system that is the source of the information in
     * the DataSet JSON file.
     */
    private final @Nullable DsjSourceSystem sourceSystem;

    /**
     * Returns a copy of the internal columns array.
     *
     * @return a copy of the internal columns array.
     */
    public DsjTableColumn[] getColumns()
    {
        return Arrays.copyOf(columns, columns.length);
    }


    /**
     * Returns the number of columns (variables) of this table. Not serialised to JSON.
     *
     * @return the length of the column array, {@code 0} or more.
     */
    @JsonIgnore
    public int getColumnCount()
    {
        return columns.length;
    }


    /**
     * Returns the column at the given position without copying the column array. Not serialised to
     * JSON.
     *
     * @param aIndex
     *            the 0-based column position; equals that column's {@code index}.
     * @return the column at {@code aIndex}.
     * @throws ArrayIndexOutOfBoundsException
     *             if {@code aIndex} is negative or not less than {@link #getColumnCount()}.
     */
    @JsonIgnore
    public DsjTableColumn getColumn(int aIndex)
    {
        return columns[aIndex];
    }


    /**
     * Streams the columns in position order without copying the column array. Not serialised to
     * JSON.
     *
     * @return a sequential stream over the columns, first column first.
     */
    @JsonIgnore
    public Stream<DsjTableColumn> getColumnsStream()
    {
        return Arrays.stream(columns);
    }

    /**
     * Lombok-generated builder for {@link DsjTable}, extended with timestamp setters that format
     * {@link LocalDateTime} / {@link Instant} values in the Dataset-JSON form
     * {@code yyyy-MM-dd'T'HH:mm:ss}, and with column methods that validate the column positions.
     * {@code build()} fails if no columns are set, since {@code columns} is {@code @NonNull}.
     */
    public static class DsjTableBuilder
    {

        /**
         * Check if the given array is either null or has a length of 0.
         *
         * @param <T>
         *            the type of the array to be checked.
         * @param anArray
         *            the array to be checked.
         * @return true if the given array is null or has a length of 0.
         */
        private static <T> boolean isEmptyOrNull(T[] anArray)
        {
            return anArray == null || anArray.length == 0;
        }


        /**
         * Check if the given Collection is either null or has a size of 0.
         *
         * @param <T>
         *            the type of the Collection to be checked.
         * @param aList
         *            the Collection to be checked.
         * @return true if the given Collection is null or has a size of 0.
         */
        private static <T> boolean isEmptyOrNull(Collection<T> aList)
        {
            return aList == null || aList.isEmpty();
        }

        private static final String DSJ_TS_PATTERN = "yyyy-MM-dd'T'HH:mm:ss";

        // The override zone converts an Instant to its UTC wall-clock; a LocalDateTime carries no
        // instant, so the formatter attaches the zone without changing its date or time.
        private static final DateTimeFormatter DSJ_TS = DateTimeFormatter.ofPattern(DSJ_TS_PATTERN)
                .withZone(ZoneOffset.UTC);

        /**
         * Sets the creation timestamp from a zone-free wall-clock value.
         *
         * <p>
         * Dataset-JSON's {@code datasetJSONCreationDateTime} carries no offset, and neither does a
         * {@link LocalDateTime}: the value is written exactly as given, with no zone conversion.
         * Sub-second precision is dropped, as for the {@link Instant} overload.
         * </p>
         *
         * @param aDateTime
         *            the creation timestamp.
         * @return this builder.
         */
        public DsjTableBuilder setDatasetJSONCreationDateTime(LocalDateTime aDateTime)
        {
            return datasetJSONCreationDateTime(DSJ_TS.format(aDateTime));
        }


        /**
         * Sets the creation timestamp from an instant, rendered in UTC. A local-time rendering
         * would be unreadable after the fact, since the written value carries no offset.
         *
         * @param aInstant
         *            the creation timestamp.
         * @return this builder.
         */
        public DsjTableBuilder setDatasetJSONCreationDateTime(Instant aInstant)
        {
            return datasetJSONCreationDateTime(DSJ_TS.format(aInstant));
        }


        /**
         * Sets the source-database modification timestamp from a zone-free wall-clock value,
         * written as given — see {@link #setDatasetJSONCreationDateTime(LocalDateTime)}.
         *
         * @param aDateTime
         *            the modification timestamp.
         * @return this builder.
         */
        public DsjTableBuilder setDbLastModifiedDateTime(LocalDateTime aDateTime)
        {
            return dbLastModifiedDateTime(DSJ_TS.format(aDateTime));
        }


        /**
         * Sets the source-database modification timestamp from an instant, rendered in UTC — see
         * {@link #setDatasetJSONCreationDateTime(Instant)}.
         *
         * @param aInstant
         *            the modification timestamp.
         * @return this builder.
         */
        public DsjTableBuilder setDbLastModifiedDateTime(Instant aInstant)
        {
            return dbLastModifiedDateTime(DSJ_TS.format(aInstant));
        }


        // NullAway: the Lombok-generated builder field `columns` mirrors the
        // @NonNull model field, but a builder legitimately holds null before
        // build(); clearing it to null is the documented @Builder-customization
        // interaction. addColumns()/columns() guard on `columns == null`.
        /**
         * Removes every column set so far. A {@code build()} without a later
         * {@link #columns(DsjTableColumn...)} or {@link #addColumns(DsjTableColumn...)} then fails,
         * because the table's columns are mandatory.
         *
         * @return this builder.
         */
        @SuppressWarnings("NullAway")
        public DsjTableBuilder clearColumns()
        {
            columns = null;
            return this;
        }


        /**
         * Appends columns after the ones already set. The combined array is validated as by
         * {@link #columns(DsjTableColumn...)}, so each appended column's index must continue the
         * existing positions ({@code 0}-based, no gaps).
         *
         * @param aColumns
         *            the columns to append; {@code null} or empty leaves the builder unchanged.
         * @return this builder.
         * @throws IllegalArgumentException
         *             if a column is {@code null} or its index does not equal its position in the
         *             combined array.
         */
        public DsjTableBuilder addColumns(DsjTableColumn... aColumns)
        {
            if (isEmptyOrNull(aColumns))
            {
                return this;
            }

            if (columns == null)
            {
                return columns(aColumns);
            }

            int oldLen = columns.length;
            int newLen = oldLen + aColumns.length;
            DsjTableColumn[] newCols = Arrays.copyOf(columns, newLen);
            System.arraycopy(aColumns, 0, newCols, oldLen, aColumns.length);
            return columns(newCols);
        }


        /**
         * Appends columns after the ones already set; see {@link #addColumns(DsjTableColumn...)}.
         *
         * @param aColumns
         *            the columns to append, in order; {@code null} or empty leaves the builder
         *            unchanged.
         * @return this builder.
         * @throws IllegalArgumentException
         *             if a column is {@code null} or its index does not equal its position in the
         *             combined array.
         */
        public DsjTableBuilder addColumns(List<DsjTableColumn> aColumns)
        {
            if (isEmptyOrNull(aColumns))
            {
                return this;
            }

            return addColumns(aColumns.toArray(DsjTableColumn[]::new));
        }


        /**
         * Replaces the columns with a copy of the given array. Each column's {@code index} must
         * equal its 0-based position in the array.
         *
         * @param aColumns
         *            the columns in position order; {@code null} or empty clears the columns as
         *            {@link #clearColumns()} does.
         * @return this builder.
         * @throws IllegalArgumentException
         *             if an element is {@code null} or its index does not equal its position.
         */
        public DsjTableBuilder columns(DsjTableColumn... aColumns)
        {
            if (isEmptyOrNull(aColumns))
            {
                return clearColumns();
            }

            for (int i = 0; i < aColumns.length; i++)
            {
                DsjTableColumn c = aColumns[i];
                if (c == null)
                {
                    throw new IllegalArgumentException("Null column found at %d".formatted(i));
                }
                if (c.getIndex() != i)
                {
                    throw new IllegalArgumentException("Invalid column index %d found in column %d."
                            .formatted(c.getIndex(), i));
                }
            }

            columns = Arrays.copyOf(aColumns, aColumns.length);
            return this;
        }


        /**
         * Replaces the columns with the given list; see {@link #columns(DsjTableColumn...)}.
         *
         * @param aColumns
         *            the columns in position order; {@code null} or empty clears the columns as
         *            {@link #clearColumns()} does.
         * @return this builder.
         * @throws IllegalArgumentException
         *             if an element is {@code null} or its index does not equal its position.
         */
        public DsjTableBuilder columns(List<DsjTableColumn> aColumns)
        {
            if (isEmptyOrNull(aColumns))
            {
                return clearColumns();
            }
            return columns(aColumns.toArray(DsjTableColumn[]::new));
        }

    }
}

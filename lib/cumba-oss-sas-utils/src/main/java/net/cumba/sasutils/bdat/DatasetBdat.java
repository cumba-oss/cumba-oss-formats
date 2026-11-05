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

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.cumba.sasutils.Dataset;
import net.cumba.sasutils.EncodingTableMap;
import net.cumba.sasutils.Observation;
import net.cumba.sasutils.StrictText;
import net.cumba.sasutils.TextDecodingException;
import net.cumba.sasutils.Variable;
import net.cumba.sasutils.bdat.x32.PageHeader32;
import net.cumba.sasutils.bdat.x32.SubHeaderPointer32;
import net.cumba.sasutils.bdat.x64.PageHeader64;
import net.cumba.sasutils.bdat.x64.SubHeaderPointer64;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.thshsh.struct.ByteOrder;
import org.thshsh.struct.Struct;

// Header/sub-header fields (header1..4, rowSizeSubHeader, columnNamesSubHeader, …) are populated by
// the parser after construction via setters, and dereferences are guarded by null checks or an
// IllegalStateException ("metadata not yet parsed"), so the constructor does not initialise them --
// hence the Init suppression.
/**
 * A dataset read from a SAS7BDAT file: the parsed file header blocks, the metadata subheaders (row
 * size, column size, column names, column attributes, format and label, column text) and the pages
 * the parser read. {@link ParserBdat} creates instances and fills these parts after construction;
 * until it has, the metadata accessors fail, some with an {@link IllegalStateException}, the others
 * with a {@link NullPointerException}. The parser keeps the pages up to the first one that carries
 * observations; the observation readers read the remaining pages from the file without adding them
 * here.
 * <p>
 * Instances are not synchronised. {@link #getPageHeaderByteCount()} and
 * {@link #getSubHeaderPointerByteCount()} may be called from worker threads.
 */
@SuppressWarnings("NullAway.Init")
public class DatasetBdat extends Dataset
{

    protected static final Logger LOGGER = LoggerFactory.getLogger(DatasetBdat.class);

    static final int COMPRESSION_TRUNCATED = 1;

    static final int TRUNCATED_SUBHEADER_ID = 1;

    List<VariableBdat> variables;

    List<Page> pages = new ArrayList<>();

    Header1 header1;

    Header2 header2;

    Header3 header3;

    Header4 header4;

    protected RowSizeSubHeader rowSizeSubHeader;

    protected ColumnNamesSubHeader columnNamesSubHeader;

    protected ColumnAttributesSubHeader columnAttributesSubHeader;

    protected ColumnSizeSubHeader columnSizeSubHeader;

    List<FormatAndLabelSubHeader> formatAndLabels = new ArrayList<>();

    protected long metadataPageCount = -1;

    /**
     * The column text subheaders the parser read from pages after {@link #metadataPageCount} (the
     * AMD page SAS appends after the data pages on {@code PROC DATASETS MODIFY}, FR-D14), in file
     * order. Filled once by the parser before it returns, never after; the pages they were read
     * from are not held ({@link #getPages()} stays the metadata pass's).
     */
    final List<TextSubHeader> trailingTextSubHeaders = new ArrayList<>();

    /**
     * Memoized {@link #getPageHeaderStruct()} byte count; {@code -1} until first computed. The
     * value is constant once {@code header1} is parsed (it depends only on 32-vs-64-bitness), but
     * {@code Struct.create(...)} allocates a fresh {@code Struct} and token list on every call, and
     * {@link Page#getDataAreaOffset()} asks for it once per page — on every worker thread of the
     * parallel loader. {@code volatile} rather than plain: a benign duplicate computation is fine
     * (it is idempotent), an unpublished write is not.
     */
    private volatile int pageHeaderByteCount = -1;

    /**
     * Memoized {@link #getSubHeaderPointerStruct()} byte count; see {@link #pageHeaderByteCount}.
     */
    private volatile int subHeaderPointerByteCount = -1;

    protected @Nullable File file;

    /**
     * The charset the caller chose to decode the metadata text with instead of the declared one
     * ({@link #setTextCharset(Charset)}); {@code null} uses {@link #getDeclaredCharset()}.
     */
    protected volatile @Nullable Charset textCharset;

    /**
     * Creates an empty dataset with no library and no file, to be filled by the parser.
     */
    public DatasetBdat()
    {
        super(null);
    }


    /**
     * Creates an empty dataset of {@code lib} that is not tied to a file, to be filled by the
     * parser.
     *
     * @param lib
     *            the library the dataset belongs to, or {@code null}
     */
    public DatasetBdat(@Nullable LibraryBdat lib)
    {
        super(lib);
    }


    /**
     * Creates an empty dataset of {@code lib} read from {@code file}, to be filled by the parser.
     *
     * @param lib
     *            the library the dataset belongs to, or {@code null}
     * @param file
     *            the SAS7BDAT file, or {@code null} when the dataset is read from a stream
     */
    public DatasetBdat(@Nullable LibraryBdat lib, @Nullable File file)
    {
        super(lib);
        this.file = file;
    }


    public long getMetadataPageCount()
    {
        return metadataPageCount;
    }


    /**
     * The number of columns, as the column size subheader records it.
     *
     * @return the column count
     * @throws IllegalStateException
     *             if the column size subheader has not been parsed yet
     */
    public Long getColumnCount()
    {
        if (columnSizeSubHeader == null)
        {
            throw new IllegalStateException("Dataset metadata not yet parsed");
        }
        return columnSizeSubHeader.getNumColumns();
    }


    public void setColumnNamesSubHeader(ColumnNamesSubHeader columnNamesSubHeader)
    {
        this.columnNamesSubHeader = columnNamesSubHeader;
        columnNamesSubHeader.setDataset(this);
    }


    public void setColumnAttributesSubHeader(ColumnAttributesSubHeader columnAttributesSubHeader)
    {
        this.columnAttributesSubHeader = columnAttributesSubHeader;
        columnAttributesSubHeader.setDataset(this);
    }


    public void setColumnSizeSubHeader(ColumnSizeSubHeader columnSizeSubHeader)
    {
        this.columnSizeSubHeader = columnSizeSubHeader;
        columnSizeSubHeader.setDataset(this);
    }


    /**
     * The length in bytes of one uncompressed row, from the row size subheader.
     *
     * @return the row length in bytes
     * @throws IllegalStateException
     *             if the row size subheader has not been parsed yet
     */
    public Long getRowLength()
    {
        if (rowSizeSubHeader == null)
        {
            throw new IllegalStateException("Dataset metadata not yet parsed");
        }
        return rowSizeSubHeader.getRowLength();
    }


    @Override
    public Long getRowCount()
    {
        if (rowSizeSubHeader == null)
        {
            throw new IllegalStateException("Dataset metadata not yet parsed");
        }
        return rowSizeSubHeader.getRowCount();
    }


    /**
     * The page count the row size subheader records. The parser and the observation readers iterate
     * over the file header's page count ({@link Header3#getPageCount()}) instead.
     *
     * @return the page count from the row size subheader
     */
    public Long getPageCount()
    {
        return rowSizeSubHeader.getPageCount();
    }


    /**
     * Whether the rows are compressed: true when the row size subheader gives the
     * compression-method text a non-zero length.
     *
     * @return true for a compressed dataset
     */
    public Boolean getCompressed()
    {
        return rowSizeSubHeader.getCompressed();
    }


    /**
     * The row count the row size subheader records, including rows marked deleted; the same value
     * as {@link #getRowCount()}, without its check that the metadata has been parsed.
     *
     * @return the total row count
     */
    public Long getObservationCount()
    {
        return rowSizeSubHeader.getRowCount();
    }


    /**
     * The number of columns; the same value as {@link #getColumnCount()}, without its check that
     * the metadata has been parsed.
     *
     * @return the column count
     */
    public Long getVariableCount()
    {
        return columnSizeSubHeader.getNumColumns();
    }


    /**
     * The number of rows the row size subheader records as deleted; they are included in
     * {@link #getRowCount()}.
     *
     * @return the deleted-row count
     */
    public Long getDeletedObservationCount()
    {
        return rowSizeSubHeader.getDeletedRowCount();
    }


    @Override
    public List<VariableBdat> getVariables()
    {
        if (variables == null)
        {
            variables = new ArrayList<>();
            Iterator<FormatAndLabelSubHeader> fals = getFormatAndLabelSubHeaders().iterator();
            Iterator<ColumnName> names = columnNamesSubHeader.getColumnNames().iterator();
            Iterator<ColumnAttributes> atts = columnAttributesSubHeader.columnAttributes.iterator();

            long colCount = getVariableCount();
            for (int i = 0; i < colCount; i++)
            {
                VariableBdat v = new VariableBdat(fals.next(), names.next(), atts.next());
                variables.add(v);
            }
        }
        return variables;
    }


    /**
     * Streams the column text subheaders ({@link SubHeaderSignature#STRING}) on the pages this
     * dataset holds, in page order and, within a page, in subheader-pointer order, followed by
     * those the parser read from pages after them (the trailing AMD page SAS writes on {@code PROC
     * DATASETS MODIFY}, FR-D14) - file order either way, since those pages follow the held ones. A
     * subheader's position in this stream is the text subheader index that name, label, format and
     * dataset-string references use. The stream is lazy: it walks {@link #getPages()} when
     * consumed.
     *
     * @return the text subheaders
     */
    public Stream<TextSubHeader> getStringSubHeaders()
    {
        return Stream.concat(
                getPages().stream().map(Page::getSubHeaderPointers).flatMap(List::stream)
                        .filter(p -> p.getSignature() == SubHeaderSignature.STRING)
                        .map(p -> (TextSubHeader) p.getSubHeader()),
                trailingTextSubHeaders.stream());
    }


    /**
     * Streams the format and label subheaders ({@link SubHeaderSignature#FORMAT_AND_LABEL}) on the
     * pages this dataset holds, in page and subheader-pointer order; there is one per column, in
     * column order. The stream is lazy: it walks {@link #getPages()} when consumed.
     *
     * @return the format and label subheaders
     */
    public Stream<FormatAndLabelSubHeader> getFormatAndLabelSubHeaders()
    {
        return getPages().stream().map(Page::getSubHeaderPointers).flatMap(List::stream)
                .filter(p -> p.getSignature() == SubHeaderSignature.FORMAT_AND_LABEL)
                .map(p -> (FormatAndLabelSubHeader) p.getSubHeader());
    }


    /**
     * Resolves a column name entry to its text.
     *
     * @param sh
     *            the column name entry
     * @return the name, right-trimmed, or empty when its stored length is 0 or the referenced text
     *         subheader does not exist
     */
    public Optional<String> getColumnName(ColumnName sh)
    {
        return getSubHeaderString(sh.index, sh.start, sh.length);
    }


    /**
     * Resolves the format name a format and label subheader refers to.
     *
     * @param sh
     *            the column's format and label subheader
     * @return the format name, right-trimmed, or empty when the subheader stores none (length 0) or
     *         the referenced text subheader does not exist
     */
    public Optional<String> getFormatName(FormatAndLabelSubHeader sh)
    {
        if (sh.formatLength == 0)
        {
            return Optional.empty();
        }
        return getSubHeaderString(sh.formatIndex, sh.formatOffset, sh.formatLength);
    }


    /**
     * Resolves the label a format and label subheader refers to.
     *
     * @param sh
     *            the column's format and label subheader
     * @return the label, right-trimmed, or empty when the subheader stores none (length 0) or the
     *         referenced text subheader does not exist
     */
    public Optional<String> getLabel(FormatAndLabelSubHeader sh)
    {
        if (sh.labelLength == 0)
        {
            return Optional.empty();
        }
        return getSubHeaderString(sh.labelIndex, sh.labelOffset, sh.labelLength);
    }


    /**
     * Slices a metadata string out of a column text subheader and right-trims it; the same as
     * {@link #getSubHeaderString(int, int, int, boolean)} with {@code trim} set.
     *
     * @param index
     *            the 0-based position of the text subheader in {@link #getStringSubHeaders()}
     * @param start
     *            the string's offset as stored in the file, counted from the end of the text
     *            subheader's signature
     * @param length
     *            the string's length in bytes
     * @return the string, or empty when {@code length} is 0 or there is no text subheader at {@code
     * index} (never the case for a reference of a parsed dataset: the parser refuses a file whose
     *         names, labels, formats or dataset label point at a text subheader it does not hold,
     *         or outside one)
     */
    public Optional<String> getSubHeaderString(int index, int start, int length)
    {
        return getSubHeaderString(index, start, length, true);
    }


    /**
     * Slices a metadata string out of a column text subheader. Every metadata string of a SAS7BDAT
     * file (column names, labels and formats, the dataset label, creator process and software, the
     * compression method) is stored this way. NUL bytes in the slice become spaces, because some
     * writers pad with NUL instead of blanks.
     *
     * @param index
     *            the 0-based position of the text subheader in {@link #getStringSubHeaders()}
     * @param start
     *            the string's offset as stored in the file, counted from the end of the text
     *            subheader's signature
     * @param length
     *            the string's length in bytes
     * @param trim
     *            whether to strip trailing whitespace; leading whitespace is always kept
     * @return the string, or empty when {@code length} is 0 or there is no text subheader at {@code
     * index} (never the case for a reference of a parsed dataset: the parser refuses a file whose
     *         names, labels, formats, dataset label, compression method or creator strings point at
     *         a text subheader it does not hold, or outside one)
     * @throws IllegalArgumentException
     *             if {@code index} is negative
     * @throws StringIndexOutOfBoundsException
     *             if the slice lies outside the text subheader
     * @throws UncheckedIOException
     *             wrapping a {@link TextDecodingException} naming the slice, the charset and the
     *             bytes, if {@link #getMetadataCharset()} cannot decode the slice
     */
    public Optional<String> getSubHeaderString(int index, int start, int length, boolean trim)
    {
        return getSubHeaderString(index, start, length, trim, getMetadataCharset());
    }


    /**
     * {@link #getSubHeaderString(int, int, int, boolean)} with an explicit charset: the metadata
     * text with {@link #getMetadataCharset()}, strictly; the compression method and creator strings
     * (ASCII literals SAS writes) with ISO-8859-1, which decodes every byte, so an override never
     * affects them.
     *
     * @throws UncheckedIOException
     *             wrapping a {@link TextDecodingException} naming the slice, the charset and the
     *             bytes, if {@code aCharset} cannot decode the slice
     */
    private Optional<String> getSubHeaderString(int index, int start, int length, boolean trim,
            Charset aCharset)
    {
        if (index < 0)
        {
            throw new IllegalArgumentException("text subheader index " + index + " is negative");
        }
        if (length == 0)
        {
            return Optional.empty();
        }
        LOGGER.trace("getSubHeaderString index: {} start: {} length: {}", index, start, length);
        return getStringSubHeaders().skip(index).map(h ->
        {
            // The text subheader holds the file's bytes one per char (ISO-8859-1, see
            // ParserBdat.processTextSubHeader); a slice is decoded with the file's charset,
            // strictly: bytes it cannot decode fail (owner rulings XU-Q1 / XU-Q3), never U+FFFD.
            byte[] bytes = h.getSubString(start, length).getBytes(StandardCharsets.ISO_8859_1);
            String s;
            try
            {
                s = StrictText.decode(bytes, 0, bytes.length, aCharset);
            }
            catch (TextDecodingException e)
            {
                TextDecodingException named = new TextDecodingException(
                        "the metadata text at text subheader " + index + ", offset " + start
                                + ", length " + length + " cannot be decoded with charset "
                                + aCharset.name() + " (bytes " + e.getHexBytes() + " at byte "
                                + (e.getByteOffset() + 1) + ")",
                        e.getByteOffset(), e.getHexBytes(), e.getTruncation(), aCharset);
                named.initCause(e);
                throw new UncheckedIOException(named);
            }
            // NUL is padding, not text. Three of the bundled fixtures store the dataset label as
            // "Written by SAS\0\0" and one stores the creator process as "ids\0": those writers
            // pad the text slice with U+0000 instead of spaces. stripTrailing() strips
            // whitespace, and U+0000 is not whitespace, so before this line the NULs travelled on
            // into the UI and into every export. Owner ruling Q3, 2026-09-11: pad with spaces --
            // so each NUL becomes a space here and the right-trim below then removes it, which
            // for trailing padding is the same answer ReadStat gives (readstat_convert strips
            // both ' ' and '\0' off the end of EVERY metadata string it converts).
            // This is the one place every metadata string is sliced -- dataset label, creator
            // process/software, compression method, column names, labels and formats all arrive
            // here -- so fixing it here fixes the siblings too, rather than only the label the
            // defect was found on. String.replace(char, char) returns the same instance when
            // there is nothing to replace, so the untouched case costs one scan.
            String padded = s.replace('\0', ' ');
            // Right-trim only: SAS pads metadata strings (names, labels, formats) on the
            // trailing side. Leading whitespace, however unusual, is intentional and must be
            // preserved (mirrors the record-value fix in ObservationIteratorBdat).
            return trim ? padded.stripTrailing() : padded;
        }).findFirst();
    }


    /**
     * The slice's bytes as ISO-8859-1 text (one char per byte), for a log line: it never fails and
     * decodes nothing the caller's charset governs.
     */
    Optional<String> rawSubHeaderText(int index, int start, int length)
    {
        return getSubHeaderString(index, start, length, true, StandardCharsets.ISO_8859_1);
    }


    /**
     * The charset the metadata strings of this file (column names, labels and formats, the dataset
     * label) are decoded with, strictly: the one {@link #setTextCharset(Charset) set} by the caller
     * (an override of the declared encoding), else {@link #getDeclaredCharset() the declared one},
     * the encoding SAS writes them in. When the file declares none this reader can use (the
     * encoding byte is not in {@link EncodingTableMap#SAS_CHARACTER_ENCODINGS}, or the JVM does not
     * support the charset it names), US-ASCII: an all-ASCII file reads as before, and the first
     * byte of 0x80 or above fails instead of being guessed (owner ruling XU-Q9 Ⓑ, 2026-10-31).
     *
     * @return the charset, never {@code null}
     */
    public Charset getMetadataCharset()
    {
        Charset chosen = textCharset;
        if (chosen != null)
        {
            return chosen;
        }
        Charset declared = getDeclaredCharset();
        return declared != null ? declared : StandardCharsets.US_ASCII;
    }


    /**
     * The charset the encoding byte of the second header block names in
     * {@link EncodingTableMap#SAS_CHARACTER_ENCODINGS}.
     *
     * @return the charset, or {@code null} if the byte is not in that table, the JVM does not
     *         support the charset it names, or the header is not read yet
     */
    public @Nullable Charset getDeclaredCharset()
    {
        if (header2 == null || header2.encoding == null)
        {
            return null;
        }
        String name = EncodingTableMap.SAS_CHARACTER_ENCODINGS
                .get((byte) (header2.encoding & 0xFF));
        if (name == null || !Charset.isSupported(name))
        {
            return null;
        }
        return Charset.forName(name);
    }


    /**
     * Overrides the charset of the metadata text ({@link #getMetadataCharset()}); set it after
     * {@link ParserBdat#parseDataset(File) parsing} and before reading any name, label or format.
     * The parse itself decodes no metadata text, so the override governs every decode.
     *
     * @param aCharset
     *            the charset, or {@code null} to use the declared one again
     */
    public void setTextCharset(@Nullable Charset aCharset)
    {
        this.textCharset = aCharset;
    }


    public void setHeader1(Header1 h1)
    {
        header1 = h1;
    }


    /**
     * The file's byte order, from the endianness flag of the first header block.
     *
     * @return {@code Little} or {@code Big}
     */
    public ByteOrder getByteOrder()
    {
        return header1.littleEndian ? ByteOrder.Little : ByteOrder.Big;
    }


    /**
     * The platform that wrote the file, from the platform byte of the second header block: {@code
     * '1'} is UNIX, {@code '2'} is WINDOWS, anything else UNKNOWN.
     *
     * @return the platform, never {@code null}
     */
    public Platform getPlatform()
    {
        return switch (header2.platform)
        {
        case "1" -> Platform.UNIX;
        case "2" -> Platform.WINDOWS;
        default -> Platform.UNKNOWN;
        };
    }


    /**
     * The compression-method text, read from the first text subheader at the position the row size
     * subheader gives; {@code SASYZCRL} or {@code SASYZCR2} for the methods this reader decodes.
     *
     * @return the method text, right-trimmed, or empty when the file stores none
     */
    public Optional<String> getCompression()
    {
        return getSubHeaderString(0, rowSizeSubHeader.getCompressionMethodOffset(),
                rowSizeSubHeader.getCompressionMethodLength(), true, StandardCharsets.ISO_8859_1);
    }


    /**
     * The compression algorithm named by {@link #getCompression()}. Walks the text subheaders on
     * every call.
     *
     * @return the algorithm, or {@code null} when the file names no method or one that is not a
     *         {@link CompressionAlgorithm} constant
     */
    public @Nullable CompressionAlgorithm getCompressionAlgorithm()
    {
        Optional<String> comp = getCompression();
        if (!comp.isPresent())
        {
            return null;
        }
        else
        {
            try
            {
                return CompressionAlgorithm.valueOf(comp.get());
            }
            catch (IllegalArgumentException _)
            {
                return null;
            }
        }
    }


    /**
     * The dataset label, read from the text subheader the row size subheader names
     * ({@link RowSizeSubHeader#getLabelIndex()}: 0, or 1 once {@code PROC DATASETS MODIFY} put the
     * label on a trailing AMD page, FR-D14) at the position it gives.
     *
     * @return the label, right-trimmed, or empty when the file stores none
     */
    public Optional<String> getDataSetLabel()
    {
        return getSubHeaderString(rowSizeSubHeader.getLabelIndex(),
                rowSizeSubHeader.getLabelOffset(), rowSizeSubHeader.getLabelLength());
    }


    /**
     * The creator process text (the SAS process that wrote the file), read from the first text
     * subheader at the position the row size subheader gives.
     *
     * @return the text, right-trimmed, or empty when the file stores none
     */
    public Optional<String> getCreatorProcess()
    {
        return getSubHeaderString(0, rowSizeSubHeader.getCreatorProcOffset(),
                rowSizeSubHeader.getCreatorProcLength(), true, StandardCharsets.ISO_8859_1);
    }


    /**
     * The creator software text, read from the first text subheader at the position the row size
     * subheader gives.
     *
     * @return the text, right-trimmed, or empty when the file stores none
     */
    public Optional<String> getCreatorSoftware()
    {
        return getSubHeaderString(0, rowSizeSubHeader.getCreatorSoftwareOffset(),
                rowSizeSubHeader.getCreatorSoftwareLength(), true, StandardCharsets.ISO_8859_1);
    }


    public List<Page> getPages()
    {
        return pages;
    }


    public void setPages(List<Page> aPages)
    {
        pages = (aPages != null) ? aPages : new ArrayList<>();
    }


    public void setHeader3(Header3 aHeader3)
    {
        this.header3 = aHeader3;
    }


    public void setHeader4(Header4 aHeader4)
    {
        this.header4 = aHeader4;
    }


    @Override
    public String getName()
    {
        return header2.getDatasetName();
    }


    @Override
    public void setName(String name)
    {
        header2.setDatasetName(name);
    }


    /**
     * Whether the file uses the 64-bit layout (8-byte integers, offsets and subheader pointers), as
     * the first header block's alignment byte says.
     *
     * @return true for a 64-bit file
     */
    public Boolean get64Bit()
    {
        return header1.get64Bit();
    }


    public Header1 getHeader1()
    {
        return header1;
    }


    public Header2 getHeader2()
    {
        return header2;
    }


    public Header3 getHeader3()
    {
        return header3;
    }


    public Header4 getHeader4()
    {
        return header4;
    }


    @Override
    public @Nullable LocalDateTime getCreated()
    {
        return header3.getCreated();
    }


    @Override
    public @Nullable LocalDateTime getModified()
    {
        return header3.getModified();
    }


    @Override
    public @Nullable String getType()
    {
        return null;
    }


    @Override
    public void setType(String type)
    {
        // No-op: BDAT files have no dataset-type field; the abstract setter is satisfied but
        // unused.
    }


    @SuppressWarnings("unchecked")
    @Override
    public void setVariables(List<? extends Variable> variables)
    {
        this.variables = (List<VariableBdat>) variables;
        resetVariableMaps();
    }


    /**
     * Streams the observations from this dataset's own file when it was parsed from one; a dataset
     * of a directory library would otherwise open the library's file, which is the directory.
     * Without a file of its own (parsed from a stream) it reads the library's file, as
     * {@link Dataset#streamObservations()} does.
     */
    @Override
    public Stream<Observation> streamObservations() throws IOException
    {
        File own = file;
        return own != null ? streamObservations(own) : super.streamObservations();
    }


    @Override
    protected Stream<Observation> createObservationStream(RandomAccessFileInputStream file)
    {
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(
                new ObservationIteratorBdat(this, file), Spliterator.NONNULL), false);
    }


    @Override
    public @Nullable LibraryBdat getLibrary()
    {
        return (LibraryBdat) super.getLibrary();
    }


    /**
     * The struct that reads a page header in this file's layout and byte order:
     * {@link PageHeader32} or {@link PageHeader64}. Each call creates a new struct; per-page code
     * should take the size from {@link #getPageHeaderByteCount()}.
     *
     * @return a new page-header struct
     */
    public Struct<? extends PageHeader> getPageHeaderStruct()
    {
        return getStruct(PageHeader32.class, PageHeader64.class);
    }


    /**
     * The struct that reads a subheader pointer in this file's layout and byte order:
     * {@link SubHeaderPointer32} or {@link SubHeaderPointer64}. Each call creates a new struct;
     * per-page code should take the size from {@link #getSubHeaderPointerByteCount()}.
     *
     * @return a new subheader-pointer struct
     */
    public Struct<? extends SubHeaderPointer> getSubHeaderPointerStruct()
    {
        return getStruct(SubHeaderPointer32.class, SubHeaderPointer64.class);
    }


    /**
     * The byte size of one page header, memoized — see {@link #pageHeaderByteCount}. Prefer this
     * over {@code getPageHeaderStruct().byteCount()} on any per-page path.
     *
     * @return the page-header byte count.
     */
    public int getPageHeaderByteCount()
    {
        int cached = pageHeaderByteCount;
        if (cached < 0)
        {
            cached = getPageHeaderStruct().byteCount();
            pageHeaderByteCount = cached;
        }
        return cached;
    }


    /**
     * The byte size of one subheader pointer, memoized — see {@link #pageHeaderByteCount}. Prefer
     * this over {@code getSubHeaderPointerStruct().byteCount()} on any per-page path.
     *
     * @return the subheader-pointer byte count.
     */
    public int getSubHeaderPointerByteCount()
    {
        int cached = subHeaderPointerByteCount;
        if (cached < 0)
        {
            cached = getSubHeaderPointerStruct().byteCount();
            subHeaderPointerByteCount = cached;
        }
        return cached;
    }


    /**
     * Creates a struct for a record whose layout is the same in 32- and 64-bit files, set to this
     * file's byte order.
     *
     * @param <T>
     *            the record type
     * @param classs
     *            the record class
     * @return a new struct
     */
    public <T> Struct<T> getStruct(Class<? extends T> classs)
    {
        return getStruct(classs, null);
    }


    /**
     * Creates a struct set to this file's byte order for the 32-bit or the 64-bit variant of a
     * record, chosen by {@link #get64Bit()}.
     *
     * @param <T>
     *            the common supertype of the variants
     * @param classs
     *            the record class for 32-bit files, and for both layouts when {@code class64} is
     *            {@code null}
     * @param class64
     *            the record class for 64-bit files, or {@code null}
     * @return a new struct for the chosen class
     */
    @SuppressWarnings("unchecked")
    public <T> Struct<T> getStruct(Class<? extends T> classs, @Nullable Class<? extends T> class64)
    {
        Class<? extends T> theClass = class64 != null && header1.get64Bit() ? class64 : classs;
        return (Struct<T>) Struct.create(theClass).byteOrder(getByteOrder());
    }

}

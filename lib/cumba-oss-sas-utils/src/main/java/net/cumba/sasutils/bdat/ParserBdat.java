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
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import net.cumba.sasutils.Parser;
import net.cumba.sasutils.PositionAwareInputStream;
import net.cumba.sasutils.bdat.x32.ColumnAttributes32;
import net.cumba.sasutils.bdat.x32.ColumnSizeSubHeader32;
import net.cumba.sasutils.bdat.x32.FormatAndLabelSubHeader32;
import net.cumba.sasutils.bdat.x32.Header332;
import net.cumba.sasutils.bdat.x32.PageHeader32;
import net.cumba.sasutils.bdat.x32.RowSizeSubHeader32;
import net.cumba.sasutils.bdat.x64.ColumnAttributes64;
import net.cumba.sasutils.bdat.x64.ColumnSizeSubHeader64;
import net.cumba.sasutils.bdat.x64.FormatAndLabelSubHeader64;
import net.cumba.sasutils.bdat.x64.Header364;
import net.cumba.sasutils.bdat.x64.PageHeader64;
import net.cumba.sasutils.bdat.x64.RowSizeSubHeader64;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.input.RandomAccessFileInputStream;
import org.apache.commons.lang3.NotImplementedException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.thshsh.struct.Struct;
import org.thshsh.struct.TokenType;

/**
 * Reads the metadata of SAS7BDAT files. Parsing a dataset reads the four file header blocks and
 * then the pages up to the first one that carries observations, decoding the metadata subheaders on
 * them; the rows themselves are read later by the observation readers. The parser holds no state,
 * so one instance can be shared.
 */
public class ParserBdat implements Parser
{

    private static final Logger LOGGER = LoggerFactory.getLogger(ParserBdat.class);

    public static final String STANDARD_EXTENSION = "sas7bdat";

    @Override
    public LibraryBdat parseLibrary(File f) throws IOException
    {

        LOGGER.debug("parseLibrary: {}", f);

        LibraryBdat lib = new LibraryBdat(f);

        if (f.isDirectory())
        {
            File[] childs = f.listFiles();
            if (childs != null)
            {
                for (File child : childs)
                {
                    if (!child.isDirectory() && child.getName().endsWith(STANDARD_EXTENSION))
                    {
                        DatasetBdat header = parseDataset(lib, child);
                        lib.datasets.add(header);
                    }
                }
            }
        }
        else
        {
            DatasetBdat header = parseDataset(lib, f);
            lib.datasets.add(header);
        }

        return lib;

    }


    /**
     * Parses one SAS7BDAT file into a dataset with a new library rooted at the file, which holds
     * this dataset as its only one. The file is opened and closed by this call.
     *
     * @param file
     *            the SAS7BDAT file
     * @return the parsed dataset
     * @throws IOException
     *             if the file cannot be read
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(File file) throws IOException
    {
        LibraryBdat lib = new LibraryBdat(file);
        try (InputStream in = new FileInputStream(file))
        {
            // The library is this file's own, so it holds this dataset (as parseLibrary(file)
            // does); it used to stay empty, and its timestamps with it.
            DatasetBdat dataset = parseDataset(lib, file, in);
            lib.datasets.add(dataset);
            return dataset;
        }
    }


    /**
     * Parses one SAS7BDAT file as a dataset of {@code lib}. The dataset is not added to {@code
     * lib}'s dataset list. The file is opened and closed by this call.
     *
     * @param lib
     *            the library the dataset belongs to
     * @param file
     *            the SAS7BDAT file
     * @return the parsed dataset
     * @throws IOException
     *             if the file cannot be read
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(LibraryBdat lib, File file) throws IOException
    {
        try (InputStream in = new FileInputStream(file))
        {
            return parseDataset(lib, file, in);
        }
    }


    /**
     * Parses a SAS7BDAT dataset from a stream, with no library and no file. See
     * {@link #parseDataset(LibraryBdat, File, InputStream)} for how the stream is read and closed.
     *
     * @param aStream
     *            the file content, positioned at its first byte
     * @return the parsed dataset
     * @throws IOException
     *             if the stream cannot be read
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(InputStream aStream) throws IOException
    {
        return parseDataset(null, null, aStream);
    }


    /**
     * Parses a SAS7BDAT dataset of {@code lib} from a stream, with no file. See
     * {@link #parseDataset(LibraryBdat, File, InputStream)} for how the stream is read and closed.
     *
     * @param lib
     *            the library the dataset belongs to
     * @param aStream
     *            the file content, positioned at its first byte
     * @return the parsed dataset
     * @throws IOException
     *             if the stream cannot be read
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(LibraryBdat lib, InputStream aStream) throws IOException
    {
        return parseDataset(lib, null, aStream);
    }


    /**
     * Parses a SAS7BDAT dataset from a stream. Positions are counted from the stream's current
     * position, which must be the first byte of the file. A {@link PositionAwareInputStream} is
     * used as is and left open; any other stream is wrapped in one and closed when this method
     * returns.
     *
     * @param lib
     *            the library the dataset belongs to, or {@code null}; the dataset is not added to
     *            its dataset list
     * @param file
     *            the file the stream reads, or {@code null}
     * @param aStream
     *            the file content
     * @return the parsed dataset
     * @throws IOException
     *             if the stream cannot be read
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(@Nullable LibraryBdat lib, @Nullable File file,
            InputStream aStream)
        throws IOException
    {
        if (aStream instanceof PositionAwareInputStream pais)
        {
            return parseDatasetImpl(lib, file, pais);
        }
        try (PositionAwareInputStream pais = new PositionAwareInputStream(aStream))
        {
            return parseDatasetImpl(lib, file, pais);
        }
    }


    private DatasetBdat parseDatasetImpl(@Nullable LibraryBdat lib, @Nullable File file,
            PositionAwareInputStream aStream)
        throws IOException
    {
        DatasetBdat dataset = new DatasetBdat(lib, file);

        dataset.setHeader1(Header1.STRUCT.unpackEntity(aStream));
        LOGGER.debug("Header1: {}", dataset.header1);

        dataset.header2 = dataset.getStruct(Header2.class).unpackEntity(aStream);
        LOGGER.debug("Header2: {}", dataset.header2);

        IOUtils.skip(aStream, dataset.header1.getHeader1Padding());

        dataset.setHeader3(
                dataset.getStruct(Header332.class, Header364.class).unpackEntity(aStream));
        LOGGER.debug("Header3: {}", dataset.header3);

        dataset.setHeader4(dataset.getStruct(Header4.class).unpackEntity(aStream));
        LOGGER.debug("Header4: {}", dataset.header4);

        LOGGER.debug("jumping to end of page header: from {} to {}", aStream.getPosition(),
                dataset.header3.headerSize);

        byte[] padding = (byte[]) Struct.unpack(TokenType.Bytes,
                (int) (dataset.header3.headerSize - aStream.getPosition()), dataset.getByteOrder(),
                Charset.defaultCharset(), aStream);

        LOGGER.debug("Header Padding: {}", padding.length);

        for (int p = 0; p < dataset.header3.getPageCount(); p++)
        {
            long mark = aStream.getPosition();

            LOGGER.trace("page: {}", p);

            Page page = new Page(dataset);
            page.startByte = mark;

            byte[] pageBuffer = new byte[dataset.header3.pageSize];
            IOUtils.readFully(aStream, pageBuffer);

            // The page keeps the stream as its buffer; it wraps a byte array and holds no resource.
            @SuppressWarnings("PMD.CloseResource")
            SeekableByteArrayInputStream pageStream = new SeekableByteArrayInputStream(pageBuffer);
            page.pageBuffer = pageStream;

            dataset.getPages().add(page);
            LOGGER.trace("page start: {}", page.startByte);
            LOGGER.trace("page end: {}", page.startByte + dataset.header3.pageSize);

            LOGGER.trace("potential sub headers: {}", dataset.header3.pageSize);

            {
                PageHeader pageHeader = dataset.getStruct(PageHeader32.class, PageHeader64.class)
                        .unpackEntity(pageStream);

                page.setHeader(pageHeader);

                LOGGER.trace("PageHeader: {}", pageHeader);
                LOGGER.trace("Page: {}", page);

                // Read the page type ONCE. PageHeader.getPageType() recomputes it via
                // PageType.fromId on every call rather than returning a stored field, and the
                // null check below should guard the value actually dereferenced rather than a
                // separate invocation of it. Same idiom as parseSubHeaders below.
                PageType pageType = page.getPageType();
                if (pageType == null)
                {
                    LOGGER.debug("Skipping page {} with unknown page type id: {}", p,
                            pageHeader.getPageTypeId());
                    continue;
                }

                if (pageType.data && !pageType.meta)
                {
                    // Pure data page (not mixed) — no metadata here, but keep it in
                    // the pre-parsed list so the iterator doesn't need to seek backward.
                    dataset.metadataPageCount = (long) p + 1;
                    break;
                }

                if (pageType.meta)
                {

                    if (page.getSubHeaderCount() > 0)
                    {
                        LOGGER.trace("reading {} page sub header pointers",
                                page.getSubHeaderCount());

                        for (int i = 0; i < page.getSubHeaderCount(); i++)
                        {
                            page.getSubHeaderPointers()
                                    .add(processSubHeaderPointer(dataset, pageStream));
                        }
                    }

                    LOGGER.trace("current position: {}", pageStream.getPosition());
                    LOGGER.trace("page.startByte: {}", page.startByte);

                    // process subheaderpointers
                    for (SubHeaderPointer pointer : page.getSubHeaderPointers())
                    {

                        long seekTo = pointer.getPageOffset();

                        LOGGER.trace("Processing subheader POINTER: {}", pointer);

                        LOGGER.trace("position: {} seekTo: {} length: {}", pageStream.getPosition(),
                                seekTo, pointer.getLength() + seekTo);

                        pageStream.seek(seekTo);

                        // unpack signature first so we can select the correct struct to unpack
                        Number signature = (Number) Struct.unpack(
                                dataset.header1.getIntegerTokenType(), dataset.getByteOrder(),
                                pageStream);

                        SubHeaderSignature type = SubHeaderSignature.fromId(signature.longValue());

                        if (type == null && dataset.getCompressed()
                                && (pointer.getCompressionType() == CompressionType.COMPRESSED
                                        || (pointer.getCompressionType() == CompressionType.NONE
                                                && Long.compare(pointer.getLength(),
                                                        dataset.getRowLength()) == 0))
                                && pointer.getCategory() == SubHeaderCategory.B)
                        {
                            // There are data sub headers in compressed files:
                            // compressionType Compressed = compressed row (length < rowLength)
                            // compressionType None + length == rowLength = uncompressed row
                            type = SubHeaderSignature.DATA;
                        }

                        // A pointer marked truncated has no subheader behind it, and its offset
                        // can land on bytes that read as a signature: on the first page of a
                        // SAS-written 4500-column file with 28 KiB pages they read as the column
                        // text signature. Such a pointer gets no signature, as in
                        // loadPageSubHeaderPointers, so the column text and the format and label
                        // lists never hold a subheader that was not read (a phantom text
                        // subheader shifted every later text index by one).
                        if (pointer.getCompressionType() != CompressionType.TRUNCATED)
                        {
                            pointer.setSignature(type);
                        }

                        if (pointer.getCompressionType() == CompressionType.TRUNCATED)
                        {
                            LOGGER.trace("Skipping Truncated SubHeader pointer: {}", pointer);
                        }
                        else
                        {

                            LOGGER.trace("Signature: {} = {}", signature, type);

                            if (type == null)
                            {
                                LOGGER.debug("Skipping subheader with unknown signature: {}",
                                        signature);
                                continue;
                            }

                            // 'type' is non-null here (guarded above) and was just stored via
                            // pointer.setSignature(type); use it directly so NullAway sees the
                            // proven-non-null switch selector.
                            if (type != SubHeaderSignature.DATA)
                            {

                                processMetadataSubHeader(type, dataset, page, pointer, pageStream);
                            }

                        }

                    }

                    LOGGER.trace("done with sub header pointers");
                    LOGGER.trace("compression: {}", dataset.getCompression());

                }

                // Read deleted record bitmap for pages with deleted records (Mixed2, Data2)
                page.readDeletedMarkers();

                // Stop at first page containing observation data — remaining pages loaded
                // lazily
                if (page.getTotalObservationCount() > 0)
                {
                    dataset.metadataPageCount = (long) p + 1;
                    break;
                }
            }

        }

        // If all pages were meta (e.g. compressed files), metadataPageCount was never set
        if (dataset.metadataPageCount < 0)
        {
            dataset.metadataPageCount = dataset.header3.getPageCount();
        }

        // The parse decodes no metadata text with the file's charset, at any log level: the caller
        // may override that charset after the parse (DatasetBdat.setTextCharset), and a strict
        // decode here would fail before it could. The label is logged as its raw bytes.
        if (LOGGER.isDebugEnabled() && dataset.rowSizeSubHeader != null)
        {
            LOGGER.debug("dataset strings: comp: {} label (raw bytes): {} proc: {}",
                    dataset.getCompression(),
                    dataset.rawSubHeaderText(0, dataset.rowSizeSubHeader.getLabelOffset(),
                            dataset.rowSizeSubHeader.getLabelLength()),
                    dataset.getCreatorProcess());
        }

        // The column size subheader holds the column count. The row size subheader's two
        // "column count" fields are not a split of it: SAS 9.4 stores there how many format and
        // label subheaders sit on the first and the second page carrying any, so they add up to
        // the column count only while those subheaders fit on two pages (a SAS-written 4500-column
        // file stores 1185 + 1488). Comparing against their sum refused every wider file. What
        // getVariables() needs is a name, an attributes entry and a format and label subheader
        // for every column. A file with no column size subheader records no column count at all.
        if (dataset.columnSizeSubHeader == null)
        {
            throw new IllegalArgumentException(
                    "No column size subheader: the file does not record its column count");
        }
        long columns = dataset.getColumnCount();
        long names = dataset.columnNamesSubHeader == null ? 0
                : dataset.columnNamesSubHeader.getColumnNames().size();
        long attributes = dataset.columnAttributesSubHeader == null ? 0
                : dataset.columnAttributesSubHeader.getColumnAttributes().size();
        long formatsAndLabels = dataset.getFormatAndLabelSubHeaders().count();
        if (names < columns || attributes < columns || formatsAndLabels < columns)
        {
            throw new IllegalArgumentException("Column Count Mismatch: " + columns
                    + " columns, but " + names + " names, " + attributes + " attributes and "
                    + formatsAndLabels + " formats and labels");
        }

        return dataset;
    }


    /**
     * Processes one metadata subheader by its kind.
     *
     * <p>
     * ⚠ A method of its own on purpose: Pitest's enum-switch filter ({@code feswitch}, 1.30.1)
     * dropped every mutant from an enum {@code switch} to the end of the method that holds it.
     * Inline in {@code parseDatasetImpl} that blinded the rest of the metadata pass, including the
     * column count check.
     * </p>
     */
    private static void processMetadataSubHeader(SubHeaderSignature aType, DatasetBdat aDataset,
            Page aPage, SubHeaderPointer aPointer, SeekableByteArrayInputStream aStream)
        throws IOException
    {
        switch (aType)
        {
        case COLUMN_ATTRIBUTES -> processColumnAttributesSubHeader(aDataset, aPage, aPointer,
                aStream);
        case COLUMN_NAME -> processColumnNameSubHeader(aDataset, aPage, aPointer, aStream);
        case STRING -> processTextSubHeader(aDataset, aPage, aPointer, aStream);
        case COLUMN_SIZE -> processColumnCountSubHeader(aDataset, aPage, aPointer, aStream);
        case ROW_SIZE -> processRowSizeSubHeader(aDataset, aPage, aPointer, aStream);
        case FORMAT_AND_LABEL -> processFormatAndLabelSubHeader(aDataset, aPage, aPointer, aStream);
        case SUB_HEADER_COUNT, COLUMN_LIST ->
        {
            /* no-op */ }
        default ->
        {
            /* no-op */ }
        }
    }


    /**
     * Reads subheader pointers and their signatures for a page without processing metadata
     * subheaders. Used for lazily loading pages during observation iteration where only data
     * subheader pointers are needed.
     */
    protected static void loadPageSubHeaderPointers(DatasetBdat dataset, Page page)
        throws IOException
    {
        // A null page type means an unrecognised page; it carries no metadata subheaders to load.
        PageType pageType = page.getPageType();
        if (pageType == null || !pageType.meta || page.getSubHeaderCount() <= 0)
        {
            return;
        }

        // Seek past the page header to the subheader pointer area. Memoized byte count: this also
        // runs on worker threads via BdatPageProducer#decodePageAt on the mmap fast path.
        long pointerStart = dataset.getPageHeaderByteCount();
        page.pageBuffer.seek(pointerStart);

        // Read all subheader pointers
        for (int i = 0; i < page.getSubHeaderCount(); i++)
        {
            SubHeaderPointer pointer = dataset.getSubHeaderPointerStruct()
                    .unpackEntity(page.pageBuffer);
            page.getSubHeaderPointers().add(pointer);
        }

        // Determine the signature for each pointer
        for (SubHeaderPointer pointer : page.getSubHeaderPointers())
        {
            if (pointer.getCompressionType() == CompressionType.TRUNCATED)
            {
                continue;
            }

            // A pointer shorter than a signature is no subheader, so it is not probed for one: a
            // compressed row can be 2 bytes long, and SAS packs the rows of a later page from the
            // page end, so a probe there would read past the page (CMP-F3).
            SubHeaderSignature type = null;
            if (pointer.getLength() >= dataset.header1.getIntegerLength())
            {
                long seekTo = pointer.getPageOffset();
                page.pageBuffer.seek(seekTo);

                Number signature = (Number) Struct.unpack(dataset.header1.getIntegerTokenType(),
                        dataset.getByteOrder(), page.pageBuffer);
                type = SubHeaderSignature.fromId(signature.longValue());
            }

            if (type == null && dataset.getCompressed() && (pointer
                    .getCompressionType() == CompressionType.COMPRESSED
                    || (pointer.getCompressionType() == CompressionType.NONE
                            && Long.compare(pointer.getLength(), dataset.getRowLength()) == 0))
                    && pointer.getCategory() == SubHeaderCategory.B)
            {
                type = SubHeaderSignature.DATA;
            }

            pointer.setSignature(type);
        }
    }


    protected SubHeaderPointer processSubHeaderPointer(DatasetBdat dataset, InputStream stream)
        throws IOException
    {
        // python process_subheader_pointers
        SubHeaderPointer subHeaderPointer = dataset.getSubHeaderPointerStruct()
                .unpackEntity(stream);
        LOGGER.trace("subHeaderPointer: {}", subHeaderPointer);
        return subHeaderPointer;
    }


    protected static void processRowSizeSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {

        RowSizeSubHeader rowSize = dataset
                .getStruct(RowSizeSubHeader32.class, RowSizeSubHeader64.class).unpackEntity(stream);
        LOGGER.debug("rowSize: {}", rowSize);

        pointer.subHeader = rowSize;
        dataset.rowSizeSubHeader = rowSize;

    }


    protected static void processColumnCountSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {
        dataset.columnSizeSubHeader = dataset
                .getStruct(ColumnSizeSubHeader32.class, ColumnSizeSubHeader64.class)
                .unpackEntity(stream);

        LOGGER.debug("ColumnSizeSubHeader: {}", dataset.columnSizeSubHeader);

    }


    protected static void processTextSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {

        TextSubHeader subHeader = dataset.getStruct(TextSubHeader.class).unpackEntity(stream);

        LOGGER.debug("TextSubHeader: {}", subHeader);
        pointer.subHeader = subHeader;
        // Use the larger of the remainder field and the actual remaining bytes.
        // Real SAS files use remainder = len - (4 + 2*sigSize) which may be smaller
        // than the full content after the Short. Using the pointer length ensures
        // all text data is accessible regardless of the remainder value.
        int sigSize = dataset.header1.getIntegerLength();
        int fullRemaining = Math.toIntExact(pointer.getLength()) - sigSize - 2;
        int stringLen = Math.max(Math.toIntExact(subHeader.getLength()), fullRemaining);
        // ISO-8859-1 maps every byte to the char of the same value, so the text keeps the file's
        // bytes and the byte offsets the name, label and format references carry stay char
        // offsets. DatasetBdat.getSubHeaderString decodes each slice with the file's charset.
        // US-ASCII used to be used here, which turned every non-ASCII byte into U+FFFD.
        subHeader.string = (String) Struct.unpack(TokenType.String, stringLen,
                StandardCharsets.ISO_8859_1, stream);
        LOGGER.debug("string: {}", subHeader.string);

    }


    protected static void processColumnNameSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {

        Struct<ColumnNamesSubHeader> struct = dataset.getStruct(ColumnNamesSubHeader.class);
        Struct<ColumnName> columnNameStruct = dataset.getStruct(ColumnName.class);

        ColumnNamesSubHeader subHeader = struct.unpackEntity(stream);
        subHeader.setPointer(pointer);
        subHeader.setDataset(dataset);
        // A dataset whose names do not fit one subheader stores them in several, each counting its
        // own entries; their entries, in file order, are the columns. The first one is kept on
        // the dataset and later ones append to it (ReadStat and parso read them the same way);
        // replacing it used to drop every name but the last subheader's, and getVariables() then
        // failed with NoSuchElementException.
        ColumnNamesSubHeader target = dataset.columnNamesSubHeader;
        if (target == null)
        {
            dataset.setColumnNamesSubHeader(subHeader);
            target = subHeader;
        }

        LOGGER.debug("ColumnNamesSubHeader: {}", subHeader);
        LOGGER.debug("header length: {}", pointer.getLength());
        LOGGER.debug("subHeader.remainingLength: {}", subHeader.remainingLength);

        // Entry count comes from the subheader pointer's length, the same formula
        // ColumnAttributesSubHeader.getNumColumnAttributes uses for the attributes subheader
        // (F-sas-07: previously a second, remainingLength-based formula was computed here and
        // discarded).
        int count = subHeader.getNumColumnNames();
        LOGGER.debug("column name count: {}", count);

        for (int i = 0; i < count; i++)
        {
            ColumnName cns = columnNameStruct.unpackEntity(stream);
            cns.dataset = dataset;
            LOGGER.debug("ColumnName: {}", cns);
            target.getColumnNames().add(cns);

        }

    }


    protected static void processColumnAttributesSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {

        LOGGER.debug("processColumnAttributesSubHeader");

        Struct<ColumnAttributes> columnAttributesStruct = dataset
                .getStruct(ColumnAttributes32.class, ColumnAttributes64.class);
        ColumnAttributesSubHeader subHeader = dataset.getStruct(ColumnAttributesSubHeader.class)
                .unpackEntity(stream);
        subHeader.setPointer(pointer);
        subHeader.setDataset(dataset);
        // Several attributes subheaders append to the first, as the names do above.
        ColumnAttributesSubHeader target = dataset.columnAttributesSubHeader;
        if (target == null)
        {
            dataset.setColumnAttributesSubHeader(subHeader);
            target = subHeader;
        }

        LOGGER.debug("ColumnAttributesSubHeader {}", subHeader);

        // Entry count from the subheader pointer's length - the same formula, in the same place,
        // as processColumnNameSubHeader uses via getNumColumnNames (F-sas-07: this method used to
        // derive the count from the subheader's remainingLength field instead, leaving
        // getNumColumnAttributes dead and the two paths free to disagree on a file whose pointer
        // length and remainingLength differ).
        int count = subHeader.getNumColumnAttributes();

        LOGGER.debug("count: {}", count);

        for (int i = 0; i < count; i++)
        {
            ColumnAttributes ca = columnAttributesStruct.unpackEntity(stream);
            LOGGER.debug("ColumnAttributes: {}", ca);
            target.getColumnAttributes().add(ca);
        }
    }


    protected static void processFormatAndLabelSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, InputStream stream)
        throws IOException
    {

        LOGGER.debug("processFormatAndLabelSubHeader");

        Struct<FormatAndLabelSubHeader> s = dataset.getStruct(FormatAndLabelSubHeader32.class,
                FormatAndLabelSubHeader64.class);

        FormatAndLabelSubHeader fal = s.unpackEntity(stream);
        fal.dataset = dataset;
        pointer.subHeader = fal;

        dataset.formatAndLabels.add(fal);

        // The slice coordinates only: decoding the format or label here would apply the declared
        // charset before the caller can override it (DatasetBdat.setTextCharset).
        LOGGER.debug("FormatAndLabelSubHeader: {}", fal);

    }


    protected static void processDataSubHeader(DatasetBdat dataset, Page page,
            SubHeaderPointer pointer, RandomAccessFileInputStream stream)
        throws IOException
    {

        LOGGER.debug("processDataSubHeader");

        if (dataset.getCompressed())
        {
            // TODO
            throw new NotImplementedException();
        }

        // skip 24 bytes
        IOUtils.skipFully(stream, 24);

    }

}

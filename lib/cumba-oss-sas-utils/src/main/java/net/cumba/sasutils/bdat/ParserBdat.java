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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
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
     * this dataset as its only one. The file is opened and closed by this call, and opened once
     * more if SAS stored metadata text after the data pages (see
     * {@link #parseDataset(LibraryBdat, File, InputStream, BdatSourceReopener)}).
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
            DatasetBdat dataset = parseDataset(lib, file, in, () -> new FileInputStream(file));
            lib.datasets.add(dataset);
            return dataset;
        }
    }


    /**
     * Parses one SAS7BDAT file as a dataset of {@code lib}. The dataset is not added to {@code
     * lib}'s dataset list. The file is opened and closed by this call, and opened once more if SAS
     * stored metadata text after the data pages (see
     * {@link #parseDataset(LibraryBdat, File, InputStream, BdatSourceReopener)}).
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
            return parseDataset(lib, file, in, () -> new FileInputStream(file));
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
     * Parses a SAS7BDAT dataset from a stream, with no way to read it again; the same as
     * {@link #parseDataset(LibraryBdat, File, InputStream, BdatSourceReopener)} without a reopener,
     * even when {@code file} is given (the stream need not be that file's bytes).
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
     *             if the stream cannot be read, or if metadata text lies after the data pages (a
     *             bare stream cannot be read again)
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(@Nullable LibraryBdat lib, @Nullable File file,
            InputStream aStream)
        throws IOException
    {
        return parseDataset(lib, file, aStream, null);
    }


    /**
     * Parses a SAS7BDAT dataset from a stream. Positions are counted from the stream's current
     * position, which must be the first byte of the file. A {@link PositionAwareInputStream} is
     * used as is and left open; any other stream is wrapped in one and closed when this method
     * returns. The stream is read up to the first page carrying rows; the rows are left for the
     * observation readers.
     *
     * <p>
     * After {@code PROC DATASETS MODIFY}, SAS 9.4 appends an AMD page after the last data page and
     * stores the changed names, labels, formats and dataset label there (FR-D14). When a reference
     * points at text the pages read so far do not hold and pages follow them, the parser opens the
     * source again through {@code aReopener}, checks that its header is the one just read, and
     * reads the column text subheaders of the META / AMD pages after them (only those). Without a
     * reopener such a file is refused, as is any reference still unresolved after the last page or
     * lying outside its text subheader: an unresolved text is never read as empty (FR-D2).
     * </p>
     *
     * @param lib
     *            the library the dataset belongs to, or {@code null}; the dataset is not added to
     *            its dataset list
     * @param file
     *            the file the stream reads, or {@code null}
     * @param aStream
     *            the file content
     * @param aReopener
     *            opens the same source again at its first byte, or {@code null} if it cannot be;
     *            called at most once, only for a file that needs it
     * @return the parsed dataset
     * @throws IOException
     *             if the stream cannot be read, or if a name, label, format or the dataset label
     *             points at text the file does not hold (or that lies after the data pages with no
     *             reopener), or if the reopened source differs from the first
     * @throws IllegalArgumentException
     *             if the column size and row size subheaders disagree on the column count
     */
    public DatasetBdat parseDataset(@Nullable LibraryBdat lib, @Nullable File file,
            InputStream aStream, @Nullable BdatSourceReopener aReopener)
        throws IOException
    {
        if (aStream instanceof PositionAwareInputStream pais)
        {
            return parseDatasetImpl(lib, file, pais, aReopener);
        }
        try (PositionAwareInputStream pais = new PositionAwareInputStream(aStream))
        {
            return parseDatasetImpl(lib, file, pais, aReopener);
        }
    }


    private DatasetBdat parseDatasetImpl(@Nullable LibraryBdat lib, @Nullable File file,
            PositionAwareInputStream aStream, @Nullable BdatSourceReopener aReopener)
        throws IOException
    {
        DatasetBdat dataset = new DatasetBdat(lib, file);
        readHeaders(dataset, aStream);
        parseMetadataPages(dataset, aStream);
        requireRowSize(dataset, -1);

        // If all pages were meta (e.g. compressed files), metadataPageCount was never set
        if (dataset.metadataPageCount < 0)
        {
            dataset.metadataPageCount = dataset.header3.getPageCount();
        }

        // Text SAS stored after the data pages (FR-D14), then every reference checked once, here:
        // no worker thread ever resolves a reference the file cannot serve.
        resolveTrailingText(dataset, aReopener);

        // The parse decodes no metadata text with the file's charset, at any log level: the caller
        // may override that charset after the parse (DatasetBdat.setTextCharset), and a strict
        // decode here would fail before it could. The label is logged as its raw bytes.
        if (LOGGER.isDebugEnabled() && dataset.rowSizeSubHeader != null)
        {
            LOGGER.debug("dataset strings: comp: {} label (raw bytes): {} proc: {}",
                    dataset.getCompression(),
                    dataset.rawSubHeaderText(dataset.rowSizeSubHeader.getLabelIndex(),
                            dataset.rowSizeSubHeader.getLabelOffset(),
                            dataset.rowSizeSubHeader.getLabelLength()),
                    dataset.getCreatorProcess());
        }

        checkColumnCount(dataset);
        return dataset;
    }


    /**
     * Refuses a file whose pages read so far hold no row size subheader (SAS writes it first on
     * page 1): every page and the rows depend on its row length and counts.
     *
     * @param aPage
     *            the 0-based page that needs it, or -1 for the metadata pages as a whole
     */
    private static void requireRowSize(DatasetBdat dataset, int aPage) throws IOException
    {
        if (dataset.rowSizeSubHeader == null)
        {
            throw new IOException((aPage < 0 ? "The metadata pages hold"
                    : "Page " + (aPage + 1) + " is read before the file holds")
                    + " no row size subheader; the file is not a valid SAS7BDAT file");
        }
    }


    /** Reads the four header blocks and the padding up to the header size. */
    private static void readHeaders(DatasetBdat dataset, PositionAwareInputStream aStream)
        throws IOException
    {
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
    }


    /**
     * Reads the pages up to the first one carrying rows, decoding their metadata subheaders; sets
     * {@code metadataPageCount} when a page with rows ends the pass.
     */
    private void parseMetadataPages(DatasetBdat dataset, PositionAwareInputStream aStream)
        throws IOException
    {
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

                        LOGGER.trace("Processing subheader POINTER: {}", pointer);

                        // The signature selects the struct to unpack; the classifier leaves the
                        // stream right after it.
                        SubHeaderSignature type = classifySubHeader(dataset, pageStream, pointer);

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

                            LOGGER.trace("Signature: {}", type);

                            if (type == null)
                            {
                                LOGGER.debug("Skipping subheader with unknown signature: {}",
                                        pointer);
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

                    // No text is decoded here: the compression method is a reference the
                    // load-time check (resolveTrailingText) has not validated yet.
                    LOGGER.trace("done with sub header pointers");

                }

                requireRowSize(dataset, p);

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
    }

    /**
     * One reference to metadata text: the column it belongs to (1-based; 0 for the dataset), what
     * it is, and the text subheader index, offset and length it names.
     */
    private record TextReference(int column, String item, int index, int offset, int length)
    {

        /** "Column 3: its label" or "The dataset label", the subject of a refusal. */
        String subject()
        {
            return column == 0 ? "The " + item : "Column " + column + ": its " + item;
        }
    }

    /**
     * Every reference with text (length &gt; 0) a parsed dataset resolves: per column its name,
     * format and label, then the dataset label and the compression method, creator process and
     * creator software, which SAS stores in text subheader 0.
     */
    private static List<TextReference> textReferences(DatasetBdat dataset)
    {
        List<TextReference> refs = new ArrayList<>();
        List<ColumnName> names = dataset.columnNamesSubHeader == null ? List.of()
                : dataset.columnNamesSubHeader.getColumnNames();
        List<FormatAndLabelSubHeader> formats = dataset.getFormatAndLabelSubHeaders().toList();
        for (int i = 0; i < Math.max(names.size(), formats.size()); i++)
        {
            if (i < names.size())
            {
                ColumnName n = names.get(i);
                addReference(refs, i + 1, "name", n.index, n.start, n.length);
            }
            if (i < formats.size())
            {
                FormatAndLabelSubHeader f = formats.get(i);
                addReference(refs, i + 1, "format", f.formatIndex, f.formatOffset, f.formatLength);
                addReference(refs, i + 1, "label", f.labelIndex, f.labelOffset, f.labelLength);
            }
        }
        RowSizeSubHeader rowSize = dataset.rowSizeSubHeader;
        if (rowSize != null)
        {
            addReference(refs, 0, "dataset label", rowSize.labelIndex, rowSize.labelOffset,
                    rowSize.labelLength);
            addReference(refs, 0, "compression method", (short) 0, rowSize.compressionMethodOffset,
                    rowSize.compressionMethodLength);
            addReference(refs, 0, "creator process", (short) 0, rowSize.creatorProcOffset,
                    rowSize.creatorProcLength);
            addReference(refs, 0, "creator software", (short) 0, rowSize.creatorSoftwareOffset,
                    rowSize.creatorSoftwareLength);
        }
        return refs;
    }


    private static void addReference(List<TextReference> aRefs, int aColumn, String aItem,
            @Nullable Short aIndex, @Nullable Short aOffset, @Nullable Short aLength)
    {
        if (aIndex != null && aOffset != null && aLength != null && aLength != 0)
        {
            aRefs.add(new TextReference(aColumn, aItem, aIndex, aOffset, aLength));
        }
    }


    /**
     * Reads the text SAS stored after the data pages when a reference needs it (FR-D14), then
     * checks every reference once: one pointing at a text subheader the file does not hold, or a
     * slice outside its text subheader, is refused, never read as empty (FR-D2). The pass runs only
     * when a reference points past the text subheaders read so far and pages follow the last one
     * read; without a reopener such a file is refused.
     */
    private static void resolveTrailingText(DatasetBdat dataset,
            @Nullable BdatSourceReopener aReopener)
        throws IOException
    {
        List<TextReference> refs = textReferences(dataset);
        int needed = -1;
        for (TextReference r : refs)
        {
            needed = Math.max(needed, r.index());
        }
        long held = dataset.getStringSubHeaders().count();
        if (needed >= held && dataset.metadataPageCount < dataset.header3.getPageCount())
        {
            if (aReopener == null)
            {
                TextReference first = firstUnresolved(refs, held);
                throw new IOException(first.subject() + " is in text subheader " + first.index()
                        + ", but the pages before the first rows hold only " + held
                        + " text subheader(s); the text may lie after the data pages, and the"
                        + " stream cannot be read again (no BdatSourceReopener was given)");
            }
            readTrailingText(dataset, aReopener, needed);
            held = dataset.getStringSubHeaders().count();
        }

        List<TextSubHeader> texts = dataset.getStringSubHeaders().toList();
        for (TextReference r : refs)
        {
            if (r.index() < 0 || r.index() >= held)
            {
                throw new IOException(r.subject() + " is in text subheader " + r.index()
                        + ", but the file holds only " + held + " text subheader(s)");
            }
            TextSubHeader text = texts.get(r.index());
            if (!text.holdsSlice(r.offset(), r.length()))
            {
                throw new IOException(r.subject() + " (text subheader " + r.index() + ", offset "
                        + r.offset() + ", length " + r.length() + ") lies outside that text"
                        + " subheader's " + text.getString().length() + " bytes");
            }
        }
    }


    private static TextReference firstUnresolved(List<TextReference> aRefs, long aHeld)
    {
        for (TextReference r : aRefs)
        {
            if (r.index() >= aHeld)
            {
                return r;
            }
        }
        throw new IllegalStateException("no unresolved reference");
    }


    /**
     * The second read (FR-D14): opens the source again, refuses it if its header is not the one the
     * first read parsed, skips the pages already read and collects the column text subheaders of
     * the META / AMD pages after them - only uncompressed pointers the classifier types as text, so
     * a compressed row is never taken for one - until the text subheader {@code aNeeded} is held or
     * the last page is read. Every other page is skipped after its header; the pages read here are
     * not kept.
     */
    private static void readTrailingText(DatasetBdat dataset, BdatSourceReopener aReopener,
            int aNeeded)
        throws IOException
    {
        long pageCount = dataset.header3.getPageCount();
        int pageSize = dataset.header3.pageSize;
        int pageHeaderSize = dataset.getPageHeaderByteCount();
        long held = dataset.getStringSubHeaders().count();
        try (InputStream raw = aReopener.open();
                PositionAwareInputStream in = new PositionAwareInputStream(raw))
        {
            DatasetBdat again = new DatasetBdat();
            readHeaders(again, in);
            String changed = headerChange(dataset, again);
            if (changed != null)
            {
                throw new IOException("The source changed between the two reads: the reopened"
                        + " source's " + changed + " differs from the first read's");
            }
            in.skipNBytes(dataset.header3.headerSize + dataset.metadataPageCount * pageSize
                    - in.getPosition());
            // one buffer for every page: a page read here is not kept, and the text subheaders
            // taken from it copy their text out of it
            byte[] buffer = new byte[pageSize];
            Struct<PageHeader> headerStruct = dataset.getStruct(PageHeader32.class,
                    PageHeader64.class);
            for (long p = dataset.metadataPageCount; p < pageCount && aNeeded >= held; p++)
            {
                IOUtils.readFully(in, buffer, 0, pageHeaderSize);
                PageHeader header = headerStruct
                        .unpackEntity(new SeekableByteArrayInputStream(buffer));
                PageType type = header.getPageType();
                if (type == null || !type.meta || type.data)
                {
                    in.skipNBytes((long) pageSize - pageHeaderSize);
                    continue;
                }
                IOUtils.readFully(in, buffer, pageHeaderSize, pageSize - pageHeaderSize);
                held += collectTrailingText(dataset, buffer,
                        dataset.header3.headerSize + p * pageSize);
            }
        }
    }


    /**
     * The column text subheaders of one META / AMD page read by the second read, appended to
     * {@code dataset.trailingTextSubHeaders}.
     *
     * @return how many were appended
     */
    static int collectTrailingText(DatasetBdat dataset, byte[] aPage, long aStartByte)
        throws IOException
    {
        Page page = new Page(dataset);
        page.startByte = aStartByte;
        // the page wraps a byte array and holds no resource
        @SuppressWarnings("PMD.CloseResource")
        SeekableByteArrayInputStream pageStream = new SeekableByteArrayInputStream(aPage);
        page.pageBuffer = pageStream;
        page.setHeader(
                dataset.getStruct(PageHeader32.class, PageHeader64.class).unpackEntity(pageStream));
        loadPageSubHeaderPointers(dataset, page);
        int added = 0;
        for (SubHeaderPointer pointer : page.getSubHeaderPointers())
        {
            if (pointer.getSignature() == SubHeaderSignature.STRING
                    && pointer.getCompressionType() == CompressionType.NONE)
            {
                pageStream.seek(pointer.getPageOffset() + dataset.header1.getIntegerLength());
                processTextSubHeader(dataset, page, pointer, pageStream);
                if (pointer.subHeader instanceof TextSubHeader text)
                {
                    dataset.trailingTextSubHeaders.add(text);
                    added++;
                }
            }
        }
        return added;
    }


    /**
     * What differs between the header of the first read and the reopened one: header size, page
     * size, page count, created and modified timestamps; {@code null} if none does.
     */
    private static @Nullable String headerChange(DatasetBdat aFirst, DatasetBdat aAgain)
    {
        Header3 a = aFirst.header3;
        Header3 b = aAgain.header3;
        if (!Objects.equals(a.headerSize, b.headerSize))
        {
            return "header size (" + b.headerSize + " vs " + a.headerSize + ")";
        }
        if (!Objects.equals(a.pageSize, b.pageSize))
        {
            return "page size (" + b.pageSize + " vs " + a.pageSize + ")";
        }
        if (!Objects.equals(a.getPageCount(), b.getPageCount()))
        {
            return "page count (" + b.getPageCount() + " vs " + a.getPageCount() + ")";
        }
        if (!Objects.equals(a.createdTimestamp, b.createdTimestamp))
        {
            return "created timestamp";
        }
        if (!Objects.equals(a.modifiedTimestamp, b.modifiedTimestamp))
        {
            return "modified timestamp";
        }
        return null;
    }


    /** The column count check: every column needs a name, attributes and formats and labels. */
    private static void checkColumnCount(DatasetBdat dataset)
    {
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

        // Determine the signature for each pointer; a truncated one gets none
        for (SubHeaderPointer pointer : page.getSubHeaderPointers())
        {
            if (pointer.getCompressionType() != CompressionType.TRUNCATED)
            {
                pointer.setSignature(classifySubHeader(dataset, page.pageBuffer, pointer));
            }
        }
    }


    /**
     * Classifies one subheader pointer - the one classifier the metadata loop, the lazy page load
     * ({@link #loadPageSubHeaderPointers}) and the trailing-text pass share (FR-D14 AM-D3). A
     * pointer at least a signature long is read for one, which leaves {@code aPage} right after it;
     * a shorter pointer is no subheader and is not probed: a compressed row can be 2 bytes long,
     * and SAS packs the rows of a later page from the page end, so a probe there would read past
     * the page (CMP-F3). With no known signature, a category-B pointer of a compressed file is a
     * row stored as a subheader: compressed (compression type 4), or uncompressed with the row's
     * length. Stateless: it also runs on the parallel loader's worker threads.
     *
     * @return the signature, {@link SubHeaderSignature#DATA} for a row, or {@code null} for a
     *         truncated pointer or an unknown signature
     */
    static @Nullable SubHeaderSignature classifySubHeader(DatasetBdat dataset,
            SeekableByteArrayInputStream aPage, SubHeaderPointer aPointer)
        throws IOException
    {
        if (aPointer.getCompressionType() == CompressionType.TRUNCATED)
        {
            return null;
        }
        SubHeaderSignature type = null;
        if (aPointer.getLength() >= dataset.header1.getIntegerLength())
        {
            aPage.seek(aPointer.getPageOffset());
            Number signature = (Number) Struct.unpack(dataset.header1.getIntegerTokenType(),
                    dataset.getByteOrder(), aPage);
            type = SubHeaderSignature.fromId(signature.longValue());
        }
        // Before the row size subheader is read nothing can be a row; the parse then refuses the
        // file (requireRowSize).
        if (type == null && dataset.rowSizeSubHeader != null && dataset.getCompressed()
                && (aPointer.getCompressionType() == CompressionType.COMPRESSED
                        || (aPointer.getCompressionType() == CompressionType.NONE
                                && Long.compare(aPointer.getLength(), dataset.getRowLength()) == 0))
                && aPointer.getCategory() == SubHeaderCategory.B)
        {
            type = SubHeaderSignature.DATA;
        }
        return type;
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

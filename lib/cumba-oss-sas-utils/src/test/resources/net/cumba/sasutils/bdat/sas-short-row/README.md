# sas-short-row — a compressed row shorter than a signature at a page end

`blank25_c.sas7bdat.gz` (gzipped, 32 768 bytes unpacked): one `$25` column, 400 rows, all blank except every
50th from row 8 (`ABCDEFGHIJKLMNOPQRSTUVWXY`), `COMPRESS=CHAR`, 8 192-byte pages — page 1 (metadata + 238 rows:
233 compressed, the 5 non-blank ones stored raw), page 2 the row index (`0x9000`), page 3 the remaining 162 rows
(counted from the pointers).

**Not written by SAS**: written by a SAS7BDAT writer (PLAN-feature-bdat-compression) in SAS 9.4's compressed
layout, whose rules that writer's tests check against SAS-written files. A blank
25-byte row encodes to 2 bytes (`0x60 0x08`), and SAS packs the rows of a later page downwards from the page end,
so page 3's first row is a 2-byte pointer target ending at the page end. A reader that probes every pointer
for an 8-byte subheader signature reads past the page there (finding CMP-F3; `ParserBdat` did until the fix
this fixture pins).

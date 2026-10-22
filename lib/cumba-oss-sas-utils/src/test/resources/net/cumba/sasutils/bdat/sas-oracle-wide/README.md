# SAS-written oracle files for wide datasets (column metadata over several subheaders)

The `.sas7bdat.gz` files here are gzip copies of datasets written by **SAS 9.4** (release `9.0401M9`,
Linux x86_64, encoding UTF-8) by the project owner on **2026-10-21**, with the program
`wide_columns.sas` beside them. Unpacked, each is the SAS-written file byte for byte (md5 below); they
are stored compressed only to keep the repository small. The data is synthetic and our own; no
third-party licence applies.

They exist to test the SAS7BDAT reader against what SAS itself writes when a dataset's column names
and column attributes do not fit one subheader each. The program writes 3000 numeric columns
`n0001`..`n3000` and 1500 character columns `c0001`..`c1500` (`$3`), three rows; row `r` holds
`n{i} = r*10000 + i` and `c{i} = put(mod(r*7 + i, 1000), z3.)`. SAS's `PROC CONTENTS` reported
4500 variables in that order, numeric length 8 and character length 3, and positions `8*(i-1)` and
`24000 + 3*(i-1)`; its `PROC EXPORT` of the data held exactly the values above.

| dataset | page size | what it exercises |
|---|---|---|
| `wide_4500` | 131072 | names in two subheaders, attributes in four over two pages, format and label subheaders over four pages, so the row size subheader's two "column count" fields hold 1185 and 1488 |
| `wide_4500_p4k` | 28672 (`bufsize=4096`) | the same data over 20 metadata pages (156 and 325 in those fields); each metadata page ends with a pointer SAS marks truncated, and on the first page its offset lands on bytes that read as the column text signature |

The program was run with `out` set to the SAS `WORK` library. The release, host and encoding above are
read from the files' own headers. Those headers also carry the operating system's kernel release
(`5.14.0-284.30.1`), as every SAS7BDAT header records the OS it was written on; they hold no host name,
account or path.

| file | md5 of the unpacked file |
|---|---|
| `wide_4500.sas7bdat.gz` | `62e3cfcc5962e1145f0f440b993d556c` |
| `wide_4500_p4k.sas7bdat.gz` | `ae3689bb6e4493e7eb9b9d0b8013608a` |
| `wide_columns.sas` | `f00fa9bac7952b8b5b88fb04c4b97540` (the program itself) |

This directory exists in two byte-identical copies:

- `cumba-sas-utils`: `src/test/resources/net/cumba/sasutils/bdat/sas-oracle-wide/`
- `cumba-oss-sas-utils`: `src/test/resources/net/cumba/sasutils/bdat/sas-oracle-wide/`

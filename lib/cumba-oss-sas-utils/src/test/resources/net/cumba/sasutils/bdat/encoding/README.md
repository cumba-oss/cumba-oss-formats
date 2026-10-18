# Non-ASCII metadata fixtures

| File | Written by | Encoding byte | Column name |
|---|---|---|---|
| `chinese_column_works.sas7bdat` | SAS 9.0401M3, X64_7PRO | `0x7D` (GBK) | `测试` |
| `chinese_column_fails.sas7bdat` | SAS 9.0401M3, X64_7PRO | `0x7D` (GBK) | `柯妮丝麗` |

Copied byte-identical from `cumba-parso/src/test/resources/sas7bdat/`, which carries them from the
EPAM parso test suite (Apache License 2.0; see this module's README for the attribution notice).

The expected column names were not taken from this reader: ReadStat (pyreadstat 1.3.3,
`read_sas7bdat(..., metadataonly=True)`) reports them as above, and so does the parso fork in
`cumba-parso`.

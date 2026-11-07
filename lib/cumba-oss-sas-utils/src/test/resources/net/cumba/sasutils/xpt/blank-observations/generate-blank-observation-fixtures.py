#!/usr/bin/env python3
# Regenerates the blank-observation XPT fixtures of ObservationFrameReaderXptBlankObservationTest.
# Built from the XPORT v5 record layout (TS-140), NOT from this product's own writer. Every value
# is synthetic and all-character, so no third-party data is involved.
#
# TS-140: "All transport data set records are 80 bytes in length. If there is not sufficient data
# to reach 80 bytes, then a record is padded with ASCII blanks to 80 bytes" and, of the data
# records, "There is ASCII blank padding at the end of the last record if necessary. There is no
# special trailing record." A character observation whose values are all blank is ALSO all ASCII
# blanks, so a reader may only treat a blank observation-sized frame as padding where padding can
# actually be: inside the member's last 80-byte record, with nothing but blanks after it up to that
# record's end. Each fixture below places a blank observation somewhere that rule has to decide.
#
# Run it from anywhere:  python3 generate-blank-observation-fixtures.py
# It rewrites the .xpt files beside itself and must reproduce them byte for byte (md5sum after
# regenerating; the provenance table in README.md carries the digests).
#
# Checked in deliberately: a binary test resource nobody can regenerate is the next
# silent-erosion candidate. Same convention as generate-threemembers-fixture.py.
import os
import struct

DT = '07NOV26:12:00:00'


def rec(b):
    assert len(b) <= 80, len(b)
    return b + b' ' * (80 - len(b))


def pad80(b):
    r = len(b) % 80
    return b + (b' ' * (80 - r) if r else b'')


def a(s, n):
    return s.encode('ascii').ljust(n)[:n]


def namestr(nlng, nvar0, name, npos):
    out = struct.pack('>hhhh', 2, 0, nlng, nvar0)          # ntype 2 = character
    out += a(name, 8) + a('', 40) + a('', 8)                # nname nlabel nform
    out += struct.pack('>hhh', 0, 0, 0) + b'\x00\x00'       # nfl nfd nfj nfill
    out += a('', 8) + struct.pack('>hh', 0, 0)              # niform nifl nifd
    out += struct.pack('>i', npos)
    out += b'\x00' * 52                                     # rest
    assert len(out) == 140, len(out)
    return out


def library():
    out = rec(b'HEADER RECORD*******LIBRARY HEADER RECORD!!!!!!!000000000000000000000000000000')
    out += rec(a('SAS', 8) + a('SAS', 8) + a('SASLIB', 8) + a('9.4', 8) + a('Linux', 8)
               + b' ' * 24 + a(DT, 16))
    out += rec(a(DT, 16))
    return out


def member(name, vars_, rows):
    """vars_: list of (length, name), all character. rows: list of tuples of str ('' = blank)."""
    out = rec(b'HEADER RECORD*******MEMBER  HEADER RECORD!!!!!!!000000000000000001600000000140')
    out += rec(b'HEADER RECORD*******DSCRPTR HEADER RECORD!!!!!!!000000000000000000000000000000')
    out += rec(a('SAS', 8) + a(name, 8) + a('SASDATA', 8) + a('9.4', 8) + a('Linux', 8)
               + b' ' * 24 + a(DT, 16))
    out += rec(a(DT, 16) + b' ' * 16 + a('blank observation fixture', 40) + a('', 8))
    out += rec(('HEADER RECORD*******NAMESTR HEADER RECORD!!!!!!!%010d%s'
                % (len(vars_), '0' * 20)).encode('ascii'))
    ns = b''
    pos = 0
    for i, (nlng, vname) in enumerate(vars_):
        ns += namestr(nlng, i + 1, vname, pos)
        pos += nlng
    out += pad80(ns)
    out += rec(b'HEADER RECORD*******OBS     HEADER RECORD!!!!!!!000000000000000000000000000000')
    data = b''
    for row in rows:
        assert len(row) == len(vars_)
        for (nlng, _), val in zip(vars_, row):
            data += a(val, nlng)
    assert len(data) == pos * len(rows)
    return out + pad80(data)


BLANK = ('', '')

# file name -> [(member name, variables, rows)]
FIXTURES = {
    # 30-byte observations, 4 rows = 120 bytes padded to 160. The FIRST observation is blank:
    # the old reader returned 0 rows here.
    'blank_first.xpt': [('BFIRST', [(8, 'ID'), (22, 'TXT')],
                         [BLANK, ('2', 'second'), ('3', 'third'), ('4', 'fourth')])],
    # Same shape, the SECOND observation is blank and a non-blank one follows in the same record.
    'blank_mid.xpt': [('BMID', [(8, 'ID'), (22, 'TXT')],
                       [('1', 'first'), BLANK, ('3', 'third'), ('4', 'fourth')])],
    # 20-byte observations, 5 rows = 100 bytes padded to 160. Rows 3 and 4 are blank and fill
    # record 1 to its end exactly ([40, 80)); row 5 starts record 2. Only data after the record
    # boundary shows the two blank frames are rows, so the reader must look past the boundary and
    # give back what it read.
    'blank_run_to_record_end.xpt': [('BRUN', [(8, 'ID'), (12, 'TXT')],
                                     [('1', 'first'), ('2', 'second'), BLANK, BLANK,
                                      ('5', 'fifth')])],
    # 75-byte observations, 3 rows = 225 bytes padded to 240. The LAST observation is blank and
    # occupies [150, 225): it starts in record 2 of 3, so it cannot be padding of record 3.
    'blank_last_straddling.xpt': [('BSTRAD', [(8, 'ID'), (67, 'TXT')],
                                   [('1', 'first'), ('2', 'second'), BLANK])],
    # 20-byte observations, 3 rows = 60 bytes padded to 80. The last observation is blank and lies
    # wholly inside the final record with only blanks after it: byte for byte identical to a
    # 2-row member padded with 40 blanks. Ambiguous by construction (see the test).
    'blank_last_in_final_record.xpt': [('BTAIL', [(8, 'ID'), (12, 'TXT')],
                                        [('1', 'first'), ('2', 'second'), BLANK])],
    # 40-byte observations, 4 rows = 160 bytes: exactly two records, no padding. The last row's
    # values are short, so the last 80-byte card ends in 8-byte groups of blanks - the shape that
    # makes pandas' _record_count subtract them as "tail padding" and undercount.
    'last_card_blank_tail.xpt': [('LCARD', [(8, 'ID'), (32, 'TXT')],
                                  [('1', 'first row text'), ('2', 'second row text'),
                                   ('3', 'third row text'), ('4', 'x')])],
    # Two members. ONE: 16-byte observations, 3 rows = 48 bytes padded to 80, its second row
    # blank; the 32 padding bytes are TWO blank frames before TWO's HEADER RECORD tag. TWO:
    # 20-byte observations, 2 rows, the ordinary end of file.
    'blank_mid_twomembers.xpt': [('ONE', [(8, 'ID'), (8, 'TXT')],
                                  [('1', 'one'), BLANK, ('3', 'three')]),
                                 ('TWO', [(8, 'ID'), (12, 'TXT')],
                                  [('A', 'alpha'), ('B', 'beta')])],
    # 20-byte observations, 4 rows = 80 bytes = exactly one record, the last TWO blank. Byte for
    # byte a 2-row member padded with 40 blanks: the whole trailing run of blank rows inside the
    # last record is read as padding, not only the last row.
    'blank_run_in_final_record.xpt': [('BRUNT', [(8, 'ID'), (12, 'TXT')],
                                       [('1', 'first'), ('2', 'second'), BLANK, BLANK])],
    # 80-byte observations, 3 rows = 240 bytes = exactly three records, no padding, the last row
    # blank. Padding is shorter than one record, so a blank 80-byte frame is never padding: 3 rows.
    # The boundary of the "observation shorter than a record" condition.
    'obs80_blank_last.xpt': [('OBS80', [(8, 'ID'), (72, 'TXT')],
                              [('1', 'first'), ('2', 'second'), BLANK])],
    # Two members. WIDE: five 200-byte variables = 1000-byte observations, 2 rows = 2000 bytes =
    # exactly 25 records, no padding. SMALL: one 8-byte variable, 1 row - its header records,
    # NAMESTR and padded data are 720 bytes, fewer than one WIDE observation, so WIDE's third read
    # comes back SHORT and starts with SMALL's HEADER RECORD tag.
    'wide_then_small.xpt': [('WIDE', [(200, 'A'), (200, 'B'), (200, 'C'), (200, 'D'), (200, 'E')],
                             [('a1', 'b1', 'c1', 'd1', 'e1'), ('a2', 'b2', 'c2', 'd2', 'e2')]),
                            ('SMALL', [(8, 'ID')], [('S1',)])],
    # The same with ONE WIDE row: 1000 bytes padded to 1040, so the short read holds 40 blanks of
    # padding before SMALL's tag.
    'wide_padded_then_small.xpt': [('WIDE', [(200, 'A'), (200, 'B'), (200, 'C'), (200, 'D'),
                                             (200, 'E')],
                                    [('a1', 'b1', 'c1', 'd1', 'e1')]),
                                   ('SMALL', [(8, 'ID')], [('S1',)])],
    # Two members. TAGTXT: 28-byte observations, 3 rows = 84 bytes padded to 160. Row 2's ID is
    # blank and its TXT value is exactly the header tag text, so the first non-blank byte of that
    # observation starts "HEADER RECORD*******" - at data offset 36, not on a record boundary,
    # where no header record can start (the parser looks for members only on record boundaries).
    # It is a character value: the reader used to end TAGTXT there, dropping rows 2 and 3. NEXT:
    # one row, to show the next member still starts cleanly after the padding.
    'tag_text_in_row.xpt': [('TAGTXT', [(8, 'ID'), (20, 'TXT')],
                             [('1', 'first'), ('', 'HEADER RECORD*******'), ('3', 'third')]),
                            ('NEXT', [(8, 'ID')], [('N1',)])],
}

here = os.path.dirname(os.path.abspath(__file__))
for fname, members in FIXTURES.items():
    out = library()
    for mname, vars_, rows in members:
        out += member(mname, vars_, rows)
    assert len(out) % 80 == 0
    with open(os.path.join(here, fname), 'wb') as f:
        f.write(out)
    print('wrote', fname, len(out), 'bytes')

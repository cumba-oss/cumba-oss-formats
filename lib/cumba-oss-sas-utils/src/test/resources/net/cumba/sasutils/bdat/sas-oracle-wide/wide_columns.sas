/* fmt-bugs DEFER-owner-SAS-run #1: a SAS-written wide dataset whose column NAMES and
   column ATTRIBUTES do not fit one subheader each.

   Why: ParserBdat now appends column-name / column-attribute subheaders (fmt-bugs F1-8);
   the red-first test splits a real single subheader synthetically. A SAS-written file is the
   oracle that (a) SAS really splits them, (b) where, and (c) gives the reader a real fixture.
   It also settles the WRITER question: WriterBdat (and ReadStat's writer) always write ONE
   subheader whose 16-bit remainder field overflows above ~2046 columns (attributes, 64-bit).

   Run on the usual SAS 9.4 host, 64-bit (X64) and, if available, a 32-bit/other platform.
   Output to /data/sas_results/wide_columns/  (owner copies the files back).            */

options validvarname=v7;
%LET outdir=%SYSFUNC(pathname(WORK));
libname out "&outdir";   /* e.g. a fresh directory */

/* 3000 numeric + 1500 character columns, 3 rows: 4500 names (8 B each = 36 000 B) and
   4500 attributes (16 B each = 72 000 B) - far beyond one 32 KiB subheader. */
data out.wide_4500;
  array n{3000} n0001-n3000;
  array c{1500} $3 c0001-c1500;
  do row = 1 to 3;
    do i = 1 to 3000; n{i} = row * 10000 + i; end;
    do i = 1 to 1500; c{i} = put(mod(row * 7 + i, 1000), z3.); end;
    output;
  end;
  drop i row;
run;

/* Same with the default page size forced small, so the split also happens across PAGES. */
data out.wide_4500_p4k (bufsize=4096);
  set out.wide_4500;
run;

/* Expected oracle output (what the reader must return):
   - proc contents varnum: 4500 variables, in order n0001..n3000, c0001..c1500;
     n* numeric length 8, c* character length 3; record length 3000*8 + 1500*3 = 28500.
   - row r (1..3): n{i} = r*10000 + i ; c{i} = put(mod(r*7+i,1000), z3.)
     e.g. row 1: n0001=10001, n3000=13000, c0001='008', c1500='507'.                       */
proc contents data=out.wide_4500 varnum out=work.meta noprint; run;
proc export data=work.meta(keep=varnum name type length npos)
  outfile="&outdir/wide_4500_contents.csv" dbms=csv replace; run;
proc export data=out.wide_4500 outfile="&outdir/wide_4500_data.csv" dbms=csv replace; run;
proc options option=(encoding) ; run;  /* record the session encoding in the log */

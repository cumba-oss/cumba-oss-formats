/*---------------------------------------------------------------------------------------------
  SAS hand-over #1 (PACK K), topic fr-d14-amd
  databrowser-meta plans/done/PLAN-bugfix-formats-r-and-sas7bdat-readers.md FR-D14 / phase 0.6
  (A4-7s): does SAS write an AMD (amended metadata) page AFTER the data pages when the metadata of
  an existing, uncompressed data set with rows is changed by PROC DATASETS; MODIFY?
  Synthetic data only. Run once in SAS 9.4. Writes to &outdir, each in two page sizes
  (_p8k = BUFSIZE=8192, _pdef = SAS's default):
    amd_base_*      12 variables, 5000 rows, no labels, no formats; never modified (the control)
    amd_labels_*    the same, then MODIFY: a 256-byte label on every variable + a data set label
    amd_formats_*   the same, then MODIFY: formats and informats on every variable
    amd_all_*       the same, then MODIFY: labels + formats + informats, then a second MODIFY
                    renaming every variable to a 30/31-character name
    amd_zero_*      0 observations, then MODIFY: 256-byte labels + formats (formats-r MED-1:
                    may put an AMD page into a 0-row file)
    fr-d14-amd-npage.csv        pages and file size of every member before and after the MODIFY
    fr-d14-amd-rows-sample.csv  rows 1, 2, 2500, 4999, 5000 of amd_base_p8k, exact (hex)
    fr-d14-amd-*                manifest (dictionary facts, PROC CONTENTS, page facts)
---------------------------------------------------------------------------------------------*/
%let outdir = SET_ME;     /* <-- an existing, empty folder; forward slashes work on Windows */

%macro check_outdir;
  %if %superq(outdir) = SET_ME or %sysfunc(fileexist(%superq(outdir))) = 0 %then %do;
    %put ERROR: Set OUTDIR at the top of the program to an existing, empty folder.;
    %abort cancel;
  %end;
%mend;
%check_outdir

options source notes nosyntaxcheck compress=no validvarname=v7 nodate nonumber linesize=150
        pagesize=max missing='.' timezone='UTC';
libname o "&outdir";

/* 1. create: identical rows in every member with rows, minimal metadata (names only) */
%macro make(name, bufsize, nobs=5000);
  data o.&name(compress=no encoding='utf-8' %if &bufsize ne default %then bufsize=&bufsize;);
    length n1-n6 8 c1-c6 $20;
    array c{6} $ c1-c6;
    do id = 1 to &nobs;
      n1 = dhms('01JAN2020'd, 0, 0, 0) + id * 3600.5;
      n2 = n1 + 0.25;
      n3 = id * 1.25;
      n4 = id;
      n5 = '01JAN2020'd + id;
      n6 = mod(id * 37, 86400);
      do i = 1 to 6; c{i} = cats('c', i, '_', put(id, z6.)); end;
      output;
    end;
    drop id i;
  run;
%mend;

%macro make_all;
  %local ps kind bs sfx nm;
  %do ps = 1 %to 2;
    %let bs = %scan(8192 default, &ps);
    %let sfx = %scan(p8k pdef, &ps);
    %do kind = 1 %to 4;
      %let nm = amd_%scan(base labels formats all, &kind)_&sfx;
      %make(&nm, &bs)
    %end;
    %make(amd_zero_&sfx, &bs, nobs=0)
  %end;
%mend;
%make_all

proc sql;
  create table _before as
  select memname, npage as npage_before, filesize as filesize_before
  from dictionary.tables where libname = 'O' and memtype = 'DATA';
quit;

/* 2. the new metadata: 256-byte labels (letters, digits, blanks only) */
data _null_;
  length fill $300 lab $256;
  fill = repeat('abcdefghij', 29);
  do i = 1 to 6;
    lab = 'Label of numeric variable n' || put(i, 1.) || ' ' || fill;   call symputx(cats('nlab', i), lab);
    lab = 'Label of character variable c' || put(i, 1.) || ' ' || fill; call symputx(cats('clab', i), lab);
  end;
  lab = 'Data set label ' || fill;
  call symputx('dslab', lab);
run;

%macro labels;
  %local i;
  label %do i = 1 %to 6; n&i = "&&nlab&i" c&i = "&&clab&i" %end; ;
%mend;
%macro formats;
  format n1 e8601dt26.6 n2 datetime22.2 n3 comma32.2 n4 best32. n5 yymmdd10. n6 time12.3
         c1 c2 c3 c4 c5 c6 $char20.;
  informat n1 e8601dt26.6 n2 datetime22. n3 comma32. n4 best32. n5 yymmdd10. n6 time12.
           c1 c2 c3 c4 c5 c6 $char20.;
%mend;
%macro renames;
  %local i;
  rename %do i = 1 %to 6; n&i = num_variable_with_a_long_name_&i c&i = chr_variable_with_a_long_name_&i %end; ;
%mend;

/* 3. MODIFY in place (no rows are rewritten) */
%macro modify_all;
  %local ps sfx;
  %do ps = 1 %to 2;
    %let sfx = %scan(p8k pdef, &ps);
    proc datasets library=o nolist;
      modify amd_labels_&sfx(label="&dslab");
        %labels
      modify amd_formats_&sfx;
        %formats
      modify amd_all_&sfx(label="&dslab");
        %labels
        %formats
      modify amd_zero_&sfx(label="&dslab");
        %labels
        %formats
    quit;
    proc datasets library=o nolist;
      modify amd_all_&sfx;
        %renames
    quit;
  %end;
%mend;
%modify_all

/* 4. pages before / after, and a row sample */
proc sql;
  create table _npage as
  select a.memname, b.npage_before, a.npage as npage_after, b.filesize_before, a.filesize as filesize_after,
         a.nobs, a.bufsize
  from dictionary.tables a, _before b
  where a.libname = 'O' and a.memtype = 'DATA' and a.memname = b.memname
  order by a.memname;
quit;
filename _nf "&outdir/fr-d14-amd-npage.csv" encoding='utf-8' termstr=lf;
proc export data=_npage outfile=_nf dbms=csv replace; run;
filename _nf clear;

data _null_;
  file "&outdir/fr-d14-amd-rows-sample.csv" termstr=lf encoding='utf-8' lrecl=1000;
  length line $600;
  put 'row,n1_hex,n2_hex,n3_hex,n4_hex,n5_hex,n6_hex,c1,c2,c3,c4,c5,c6';
  do row = 1, 2, 2500, 4999, 5000;
    set o.amd_base_p8k point=row;
    line = catx(',', row, put(n1, hex16.), put(n2, hex16.), put(n3, hex16.), put(n4, hex16.),
                put(n5, hex16.), put(n6, hex16.), c1, c2, c3, c4, c5, c6);
    put line;
  end;
  stop;
run;

/* ---- manifest of library O: SAS's own dictionary facts and a PROC CONTENTS listing ----------
   No paths, no host facts: the Directory and EngineHost tables (they show the file path and the
   owner) are never printed; EngineHost reaches only an allowlisted CSV of page facts. */
%macro manifest(topic, meta=);
  %local mems i m;
  %if %length(&meta) = 0 %then %let meta = &topic-meta.csv;
  proc sql noprint;
    create table _tables as
      select memname, nobs, delobs, nvar, obslen, npage, bufsize, filesize, compress, pcompress,
             reuse, datarep, datarepname, encoding, memlabel
        from dictionary.tables where libname = 'O' and memtype = 'DATA' order by memname;
    create table _columns as
      select memname, varnum, name, type, length, npos, format, informat, label
        from dictionary.columns where libname = 'O' and memtype = 'DATA' order by memname, varnum;
    select memname into :mems separated by ' ' from _tables;
  quit;
  filename _mf "&outdir/&topic-tables.csv" encoding='utf-8' termstr=lf;
  proc export data=_tables outfile=_mf dbms=csv replace; run;
  filename _mf "&outdir/&topic-columns.csv" encoding='utf-8' termstr=lf;
  proc export data=_columns outfile=_mf dbms=csv replace; run;

  proc datasets library=work nolist nowarn; delete _ehall; quit;
  ods listing file="&outdir/&topic-contents.txt";
  %do i = 1 %to %sysfunc(countw(&mems, %str( )));
    %let m = %scan(&mems, &i, %str( ));
    proc datasets library=work nolist nowarn; delete _eh; quit;
    ods listing select Attributes Variables;
    ods output EngineHost=_eh;
    proc contents data=o.&m; run;
    %if %sysfunc(exist(work._eh)) %then %do;
      data _eh; length memname $32 label1 $64 cvalue1 $256; set _eh; memname = "&m"; keep memname label1 cvalue1; run;
      proc append base=_ehall data=_eh force; run;
    %end;
  %end;
  ods listing close;
  %if %sysfunc(exist(work._ehall)) %then %do;
    data _ehall;
      set _ehall;
      if label1 in ('Data Set Page Size', 'Number of Data Set Pages', 'First Data Page',
                    'Max Obs per Page', 'Obs in First Data Page', 'Number of Data Set Repairs',
                    'Release Created', 'Host Created') or label1 =: 'File Size';
    run;
    filename _mf "&outdir/&topic-enginehost.csv" encoding='utf-8' termstr=lf;
    proc export data=_ehall outfile=_mf dbms=csv replace; run;
  %end;
  filename _mf clear;

  data _null_;
    file "&outdir/&meta" termstr=lf encoding='utf-8';
    length line $300;
    put 'key,value';
    line = cats('sysvlong,', "&sysvlong");                     put line;
    line = cats('sysscpl,', "&sysscpl");                       put line;
    line = cats('sysencoding,', "&sysencoding");               put line;
    line = cats('sysendian,', "&sysendian");                   put line;
    line = cats('locale,', getoption('locale'));               put line;
    line = cats('dflang,', getoption('dflang'));               put line;
    line = cats('timezone,', getoption('timezone'));           put line;
    line = cats('missing,', getoption('missing'));             put line;
    line = cats('compress,', getoption('compress'));           put line;
    line = cats('run_datetime,', put(datetime(), e8601dt19.)); put line;
  run;
%mend;

%manifest(fr-d14-amd)

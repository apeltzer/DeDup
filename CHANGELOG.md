# Changelog

## [0.13.0] - 2026-12-11

This release fixes several bugs that affect results, so output can differ from 0.12.9. Please read
"Changes to results" before upgrading a pipeline.

### Changes to results

- **Merged reads on opposite strands are no longer duplicates**, with and without `-m`: two merged reads must
  have the same start, end and strand. Reads on opposite strands come from different library molecules, so
  they are not PCR copies of each other; 0.12.9 kept only one of them. Expect fewer removed reads, most of all
  at high depth (such as chrM), where distinct molecules often share both ends.
  ([#18](https://github.com/apeltzer/DeDup/issues/18))
- **R_ reads are compared on their 5′ end**, like F_ reads: the alignment start on the forward strand,
  the alignment end on the reverse strand. 0.12.9 compared R_ reads on their 3′ end, which kept PCR copies
  that differ only in trimmed length and removed distinct molecules that happened to share a 3′ end.
  F_ and R_ reads with the same 5′ end and strand are now also duplicates of each other.
  `-m` (all reads merged) is not affected. ([#24](https://github.com/apeltzer/DeDup/issues/24))
- **Secondary and supplementary alignments are passed through** unchanged and no longer take part in
  deduplication. 0.12.9 could keep a secondary alignment as an extra molecule, or drop a primary alignment
  because of its secondary. `Mapped reads` and the duplication rate now count primary alignments only.
  ([#25](https://github.com/apeltzer/DeDup/issues/25))
- **The cluster factor** in `.dedup.json` is now mapped reads before deduplication / mapped reads after it.
  0.12.9 reported 1 + duplication rate, which can never exceed 2. Expect larger values.
  ([#20](https://github.com/apeltzer/DeDup/issues/20))
- **Unmerged reads no longer join merged reads with different ends into one group.** An unmerged read that
  matches a merged read (the same end on its 5′ side, and at most as long) is removed in favour of the merged
  read, whatever their base qualities, and merged reads are deduplicated among themselves only. In 0.12.9, an
  unmerged read matching two merged reads with different ends made all three duplicates, and only one of them
  was kept, sometimes the unmerged read. Expect slightly fewer removed reads when unmerged reads are present,
  and more `F_`/`R_` reads among the removed ones. ([#19](https://github.com/apeltzer/DeDup/issues/19))
- **Reads with equal quality are resolved deterministically.** Among duplicates with the same summed base
  quality, the read with the smallest name is kept. In 0.12.9 the choice depended on input order.
  ([#21](https://github.com/apeltzer/DeDup/issues/21))

### Changes to output

- **The output BAM is coordinate-sorted** (`SO:coordinate`) and can be indexed directly; a `samtools sort`
  after DeDup is no longer needed. `-u`/`--unsorted`, which had no effect in 0.12.9, now gives the previous
  unsorted output. ([#26](https://github.com/apeltzer/DeDup/issues/26))
- The duplication rate and cluster factor always use a decimal point. Under some locales, such as German,
  0.12.9 wrote `0,3`. ([#46](https://github.com/apeltzer/DeDup/issues/46))
- The `.log` reports `Duplication Rate: 0` instead of `NaN` when no reads are mapped.
  ([#28](https://github.com/apeltzer/DeDup/issues/28))

### Added

- **CRAM input**, with the new `-r`/`--reference` option for the reference FASTA. CRAM input gives CRAM output
  (`<name>_rmdup.cram`, CRAM 3.1); piped mode reads CRAM and writes SAM as before. CRAM 3.0 and 3.1, the
  default of current samtools, are read. ([#8](https://github.com/apeltzer/DeDup/issues/8),
  [#60](https://github.com/apeltzer/DeDup/issues/60))

### Fixed

- Piped mode (no `-i`) lost the end of its output on stdout; small inputs gave only a header.
  ([#41](https://github.com/apeltzer/DeDup/issues/41))
- Errors now exit with status 1: unknown options, `-i` without `-o`, and failures while writing outputs all
  exited 0 before. Unexpected errors print one `DeDup: error: …` line instead of a stack trace.
  ([#27](https://github.com/apeltzer/DeDup/issues/27))
- The `-o` folder is created if it does not exist. An `-o` path that is a file is reported clearly.
  ([#12](https://github.com/apeltzer/DeDup/issues/12))
- Without `-m`, a mapped read without an `M_`/`F_`/`R_` prefix stops DeDup with a message that suggests `-m`.
  Before, it printed a warning per comparison, then crashed.
  ([#29](https://github.com/apeltzer/DeDup/issues/29))

### Performance

- Up to about 7× faster on deep or piled-up data, with the same memory use: the read buffer now shrinks after
  a pileup ([#22](https://github.com/apeltzer/DeDup/issues/22)), and the duplicate rules are checked with
  bit masks ([#23](https://github.com/apeltzer/DeDup/issues/23)).
- Run time now grows linearly with coverage depth. Each read was compared with every buffered read that
  overlaps it, so very deep contigs such as chrM took quadratic time; now only reads with the same alignment
  start or end are compared. 1M reads on a 16.5 kb contig: 65 s before, 2 s now.
  ([#9](https://github.com/apeltzer/DeDup/issues/9))
- BAM output is compressed with libdeflate through htsjdk 6: 10M reads take 8.6 s instead of 13.0 s.
  ([#60](https://github.com/apeltzer/DeDup/issues/60))

### Build and documentation

- **Requires Java 17 or later**; 0.12.9 ran on Java 11. htsjdk 6, which reads CRAM 3.1, needs Java 17.
  ([#60](https://github.com/apeltzer/DeDup/issues/60))
- The release jar no longer bundles test classes or JUnit; dependencies are pinned and a Gradle wrapper is
  included. ([#30](https://github.com/apeltzer/DeDup/issues/30))
- CI runs on GitHub Actions with Java 17 and 21. ([#31](https://github.com/apeltzer/DeDup/issues/31))
- The user guide documents the duplicate rules, all options, the output files and their metrics, piped mode
  and the exit status. ([#32](https://github.com/apeltzer/DeDup/issues/32))
- The user guide explains how to use DeDup on single-end data, and how to check single-end data that was
  deduplicated with `-m`. ([#17](https://github.com/apeltzer/DeDup/issues/17))
- Removed the outdated Arch Linux package, an IGV plotting script and unused classes.
  ([#33](https://github.com/apeltzer/DeDup/issues/33))

## Earlier versions

See the [GitHub releases](https://github.com/apeltzer/DeDup/releases) for 0.12.9 and earlier.

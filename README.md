# DeDup

> [!IMPORTANT]
> **DeDup is no longer developed, and this repository is archived.** Its successor is
> [dedup-rs](https://github.com/apeltzer/dedup-rs), a Rust port of DeDup 0.13.0 with the same
> results and the same command line. It is 4 to 6 times faster and needs a few MB of memory.
> DeDup stays available from its [releases](https://github.com/apeltzer/DeDup/releases) and
> from Bioconda.

A merged read deduplication tool capable to perform merged read deduplication on paired-end sequencing data of BAM, SAM or CRAM files. 

[![CI](https://github.com/apeltzer/DeDup/actions/workflows/ci.yml/badge.svg)](https://github.com/apeltzer/DeDup/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/apeltzer/DeDup/branch/master/graph/badge.svg)](https://codecov.io/gh/apeltzer/DeDup)
[![install with bioconda](https://img.shields.io/badge/install%20with-bioconda-brightgreen.svg?style=flat-square)](http://bioconda.github.io/recipes/dedup/README.html)

Author: Alexander Peltzer <alexander.peltzer@uni-tuebingen.de>

###### Method
This DeDup tool is a PCR duplicate removal tool of paired-end and merged sequenced data designed for ultra-short DNA (e.g. ancient DNA).

The basic concept is that when dealing with ultra-short DNA, with typical sequencing chemistry cycles, you will sequence the entire molecule and therefore find both ends. 

Compared to typical deduplication tools, that only look for reads with the same starting position at the 5' end of a read, DeDup will remove 'true' duplicates using BOTH (5' and 3') ends of the reads. This can help increase coverage in low-preservation samples such used in ancient DNA by being more exact as to what are duplicates or not.

While the DeDup tool is designed to work primarily with merged reads, it can also account for additional unmerged reads in the same library. DeDup expects the different kinds of reads to have read names that begin with one of the following prefixes:

- `F_`
- `R_`
- `M_`

> The companion tool [AdapterRemovalFixPrefix](https://github.com/apeltzer/AdapterRemovalFixPrefix) can be used to add prefixes on reads merged with [AdapterRemoval](https://github.com/MikkelSchubert/adapterremoval).

To remove PCR duplicates we only retain a single read for a given genomic position and read direction. For `M_` (merged) reads we know both the start and end of the sequenced fragment. Two `M_` reads with the same start and end position on the same strand will be deduplicated (i.e. best quality read retained). Merged reads on opposite strands are kept: they come from different library molecules, so they are not PCR copies of each other. 

For `F_` and `R_` prefixed-reads we only know one end of the sequenced fragment, the read's 5' end, because the read length is variable: the alignment start for reads on the forward strand, the alignment end for reads on the reverse strand. In this case, only that end will be considered for deduplication (as with standard deduplication tools), for read 1 and read 2 alike. In the case of a mixture of two read types, e.g. `M_` and `F_`, the unmerged read is removed when a merged read has the same end on the unmerged read's 5' side and is at least as long: the merged read is kept, because it shows both ends of the molecule. Merged reads are only deduplicated among themselves, so an unmerged read never makes two merged reads with different ends duplicates of each other. Note this could sometimes lead to slightly over-zealous deduplication, as the unmerged read (`F_`, in this example) may not truly have the same other end as the `M_`.

:warning: **DeDup is NOT designed for solely single-end data**. If single-end data is supplied and the `--merged` flag is used, both start and end positions will _still_ be considered for deduplication. This is correct for reads shorter than the number of sequencing cycles, but if full-length reads were trimmed for base quality, PCR copies can end at different positions and some duplicates stay in your BAM file. The [user guide](https://dedup.readthedocs.io/en/latest/) explains how to check this and how to deduplicate on the 5' end only.

The [user guide](https://dedup.readthedocs.io/en/latest/) describes the options, the output files and the exact duplicate rules. DeDup needs Java 17 or later.

###### Citation

DeDup was originally published in:

Peltzer, A., Jäger, G., Herbig, A., Seitz, A., Kniep, C., Krause, J., & Nieselt, K. (2016). EAGER: efficient ancient genome reconstruction. Genome Biology, 17(1), 1–14. [https://doi.org/10.1186/s13059-016-0918-z](https://doi.org/10.1186/s13059-016-0918-z)

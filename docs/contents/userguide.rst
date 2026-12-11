General Usage of DeDup
================================

DeDup removes PCR duplicates from BAM files of **merged paired-end** reads, as produced for ultra-short
(e.g. ancient) DNA. A merged read covers the whole molecule, so DeDup compares both of its ends, where most
deduplication tools only compare the 5' end.

DeDup is not designed for single-end data: see the warning in the README.

Prerequisites
-------------

DeDup needs Java 11 or later.

Install it with `Bioconda <https://bioconda.github.io/recipes/dedup/README.html>`_, which provides a ``dedup``
command::

   conda install -c bioconda dedup

or download ``DeDup-<version>.jar`` from the GitHub releases and run it with ``java -jar``.

Input
-----

DeDup reads a **coordinate-sorted** BAM, SAM or CRAM file (``samtools sort``).

CRAM input needs the reference FASTA it was written against, with its ``.fai`` index: give it with
``-r``/``--reference``. DeDup reads CRAM up to version 3.0. Recent samtools versions write CRAM 3.1 by default;
convert such files first::

   samtools view -C --output-fmt-option version=3.0 -T reference.fa -o sample.v30.cram sample.cram

Unless ``-m`` is given, every mapped read name must start with a prefix that says what kind of read it is:

- ``M_``: a merged read, which covers the whole molecule;
- ``F_``: an unmerged read 1;
- ``R_``: an unmerged read 2.

`AdapterRemovalFixPrefix <https://github.com/apeltzer/AdapterRemovalFixPrefix>`_ adds these prefixes to reads
merged with AdapterRemoval, and ClipAndMerge adds them itself. A mapped read without a prefix stops DeDup with an
error that suggests ``-m``.

With ``-m``/``--merged``, all reads are treated as merged and names are not examined.

Which reads are duplicates
--------------------------

Reads are compared by alignment position and strand:

- Two **merged** reads are duplicates when they have the same start and the same end and map to the same
  strand. Reads on opposite strands come from different library molecules, so they are not PCR copies of each
  other. With ``-m``, this rule applies to all reads.
- An **unmerged** read (``F_`` or ``R_``) only shows the end of the molecule at its 5' end: its alignment start
  when it maps to the forward strand, its alignment end when it maps to the reverse strand. Two unmerged reads
  are duplicates when they map to the same strand with the same 5' end. This holds for read 1 and read 2 alike,
  and for a read 1 compared with a read 2.
- An unmerged read is removed when a merged read has the same end on the unmerged read's 5' side and is at
  least as long as the unmerged read. The merged read shows both ends of the molecule, so it is kept instead,
  whatever the base qualities. Such an unmerged read does not join merged reads into one group: merged reads
  with different ends are never duplicates of each other.

From each group of duplicates, DeDup keeps the read with the highest sum of base qualities, and on equal quality
the read with the alphabetically smallest name, so results do not depend on input order.

Unmapped reads, and secondary and supplementary alignments, are written to the output unchanged. They take no
part in deduplication and are not counted as mapped reads.

Running DeDup
-------------

File mode
^^^^^^^^^

.. code-block:: bash

   dedup -i sample.bam -o results/
   # or
   java -jar DeDup.jar -i sample.bam -o results/

``-o`` is a **folder**. It is created if it does not exist. DeDup writes four files into it, named after the
input file without its last extension (``sample.sorted.bam`` gives ``sample.sorted_rmdup.bam``, and so on):

``<name>_rmdup.bam``
   The deduplicated reads, coordinate-sorted (``SO:coordinate``) unless ``-u`` is given. For CRAM input this is
   ``<name>_rmdup.cram``, a CRAM 3.0 file written against the same reference.

``<name>.log``
   Read counts: ``Total reads`` (all records), ``Mapped reads`` (primary mapped reads), ``Forward removed``,
   ``Reverse removed`` and ``Merged removed`` (duplicates removed per read type), ``Total removed`` and
   ``Duplication Rate`` (total removed / mapped reads).

``<name>.hist``
   A histogram of duplicate group sizes. Each line holds a number of copies and the number of groups with that
   many merged reads (all reads with ``-m``).

``<name>.dedup.json``
   The same counts for MultiQC: ``metadata`` (``sample_name``, ``tool_name``, ``version``) and ``metrics``
   (``total_reads``, ``mapped_reads``, ``forward_removed``, ``reverse_removed``, ``merged_removed``,
   ``total_removed``, ``dup_rate`` and ``clusterfactor``). ``dup_rate`` is total removed / mapped reads, and
   ``clusterfactor`` is mapped reads / mapped reads kept, i.e. how many reads there are per unique molecule.
   Rates always use a decimal point.

Piped mode
^^^^^^^^^^

Without ``-i``, DeDup reads BAM, SAM or CRAM (with ``-r``) from standard input and writes uncompressed SAM to
standard output.
Statistics go to standard error, and ``-o`` is ignored:

.. code-block:: bash

   dedup < sample.bam | samtools view -b -o sample_rmdup.bam -

Options
^^^^^^^

.. code-block:: text

   -i, --input FILE    coordinate-sorted BAM, SAM or CRAM input; read from stdin if not given
   -r, --reference FA  reference FASTA (with .fai index) for CRAM input; CRAM input gives CRAM output
   -o, --output DIR    output folder, created if needed; required with -i
   -m, --merged        treat all reads as merged: compare both ends and the strand, ignore name prefixes
   -u, --unsorted      write reads as they are resolved, without sorting (SO:unsorted)
   -v, --version       print the version and exit
   -h, --help          print the help and exit

Exit status
^^^^^^^^^^^

DeDup exits with status 0 on success, including ``-h`` and ``-v``. On an error it prints a message to standard
error, such as ``DeDup: error: <reason>`` or the usage for a bad option, and exits with status 1, so pipelines
can detect failures.

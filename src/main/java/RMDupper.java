package main.java;/*
 * Copyright (c) 2016. DeDup Alexander Peltzer
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */



import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import htsjdk.samtools.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.io.File;

import main.java.datastructure.OccurenceCounterMerged;
import main.java.datastructure.DupStats;

import org.apache.commons.cli.BasicParser;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.CommandLineParser;
import org.apache.commons.cli.HelpFormatter;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.apache.commons.lang3.tuple.ImmutableTriple;

/**
 * DeDup Tool for Duplicate Removal of short read duplicates in BAM/SAM Files.
 *
 * @author Alexander Peltzer
 * @version 0.13.0
 * @Date: 09/17/15
 */
public class RMDupper{
    private static final String CLASS_NAME = "dedup";
    private static final String VERSION = "0.13.0";
    private static boolean piped = true;

    private final Boolean allReadsAsMerged;
    private final SamReader inputSam;
    private final SAMFileWriter outputSam;
    private final CoordinateOrderedWriter orderedOutput; // null when writing unsorted output
    private final DupStats dupStats = new DupStats();
    private OccurenceCounterMerged oc = new OccurenceCounterMerged();

    //private final EnumSet<DL>[] duplicatConditionsValues = new EnumSet<DL>[] {};
    private static final List<EnumSet<DL>> duplicateCondition = Arrays.asList(
      // Merged reads (M_) cover the whole molecule: duplicates have the same start and end.
      EnumSet.of(DL.buffer_read_merged,DL.maybed_read_merged,DL.equal_alignment_start,DL.equal_alignment_end),

      // Unmerged reads (F_ = read 1, R_ = read 2) only show the molecule end at their 5' end:
      // the alignment start when mapped forward, the alignment end when mapped reverse. This is
      // the same for read 1 and read 2, which are mapped as sequenced (issue #24).
      // An unmerged read is a duplicate of a merged read that shares that end and is at least as long ...
      EnumSet.of(DL.buffer_read_merged,DL.maybed_read_one,DL.equal_alignment_start,DL.maybed_shorter_or_equal,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_merged,DL.maybed_read_one,DL.equal_alignment_end,DL.maybed_shorter_or_equal,DL.maybed_reverse_strand),
      EnumSet.of(DL.buffer_read_merged,DL.maybed_read_two,DL.equal_alignment_start,DL.maybed_shorter_or_equal,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_merged,DL.maybed_read_two,DL.equal_alignment_end,DL.maybed_shorter_or_equal,DL.maybed_reverse_strand),

      EnumSet.of(DL.buffer_read_one,DL.maybed_read_merged,DL.equal_alignment_start,DL.maybed_longer_or_equal,DL.buffer_forward_strand),
      EnumSet.of(DL.buffer_read_one,DL.maybed_read_merged,DL.equal_alignment_end,DL.maybed_longer_or_equal,DL.buffer_reverse_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_merged,DL.equal_alignment_start,DL.maybed_longer_or_equal,DL.buffer_forward_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_merged,DL.equal_alignment_end,DL.maybed_longer_or_equal,DL.buffer_reverse_strand),

      // ... and of another unmerged read with the same 5' end and mapped strand, whether F_ or R_.
      EnumSet.of(DL.buffer_read_one,DL.maybed_read_one,DL.equal_alignment_start,DL.buffer_forward_strand,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_one,DL.maybed_read_one,DL.equal_alignment_end,DL.buffer_reverse_strand,DL.maybed_reverse_strand),
      EnumSet.of(DL.buffer_read_one,DL.maybed_read_two,DL.equal_alignment_start,DL.buffer_forward_strand,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_one,DL.maybed_read_two,DL.equal_alignment_end,DL.buffer_reverse_strand,DL.maybed_reverse_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_one,DL.equal_alignment_start,DL.buffer_forward_strand,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_one,DL.equal_alignment_end,DL.buffer_reverse_strand,DL.maybed_reverse_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_two,DL.equal_alignment_start,DL.buffer_forward_strand,DL.maybed_forward_strand),
      EnumSet.of(DL.buffer_read_two,DL.maybed_read_two,DL.equal_alignment_end,DL.buffer_reverse_strand,DL.maybed_reverse_strand)

    );
    private static final Set<EnumSet<DL>> duplicateConditionSet =  new HashSet<EnumSet<DL>>(duplicateCondition);
    // The same conditions as bit masks over DL.ordinal(), so the per-pair test needs no allocation (issue #23).
    private static final int[] duplicateConditionMasks = duplicateConditionSet.stream().mapToInt(RMDupper::mask).toArray();

    private static int bit(DL d) { return 1 << d.ordinal(); }

    private static int mask(Set<DL> flags) {
        int m = 0;
        for (DL d : flags) { m |= bit(d); }
        return m;
    }

    /** True if the flags describing a (buffer head, candidate) pair satisfy one of the duplicate conditions. */
    public static boolean isDuplicateCondition(int flags) {
        for (int condition : duplicateConditionMasks) {
            if ((flags & condition) == condition) { return true; }
        }
        return false;
    }

    /** Reference implementation of {@link #isDuplicateCondition(int)} on EnumSets, kept for tests. */
    public static boolean isDuplicateCondition(EnumSet<DL> flags) {
        return duplicateConditionSet.stream().anyMatch(flags::containsAll);
    }

    public static int toFlags(EnumSet<DL> flags) { return mask(flags); }

    public RMDupper(File inputFile, File outputFile, Boolean merged, Boolean unsorted) {
        this(inputFile, outputFile, merged, unsorted, null);
    }

    /**
     * @param reference the reference FASTA (with a .fai index) for CRAM input and output, or null to use
     *                  htsjdk's default (the samjdk.reference_fasta property). An output file ending in
     *                  .cram is written as CRAM (issue #8).
     */
    public RMDupper(File inputFile, File outputFile, Boolean merged, Boolean unsorted, File reference) {
        File ref = effectiveReference(reference);
        inputSam = readerFactory(ref).open(inputFile);
        boolean cramOutput = outputFile.getName().endsWith(".cram");
        if ( ref == null && (inputSam.type() == SamReader.Type.CRAM_TYPE || cramOutput) ) {
            throw new IllegalArgumentException(NEEDS_REFERENCE);
        }
        SAMFileHeader header = outputHeader(inputSam, unsorted);
        SAMFileWriter writer = cramOutput
            ? new SAMFileWriterFactory().makeCRAMWriter(header, true, outputFile.toPath(), ref.toPath())
            : new SAMFileWriterFactory().makeSAMOrBAMWriter(header, true, outputFile);
        orderedOutput = unsorted ? null : new CoordinateOrderedWriter(writer);
        outputSam = unsorted ? writer : orderedOutput;
        allReadsAsMerged = merged;
    }

    public RMDupper(InputStream in, OutputStream out, Boolean merged, Boolean unsorted) {
        this(in, out, merged, unsorted, null);
    }

    /** Piped mode: SAM, BAM or CRAM in (CRAM needs the reference), SAM out. */
    public RMDupper(InputStream in, OutputStream out, Boolean merged, Boolean unsorted, File reference) {
        File ref = effectiveReference(reference);
        InputStream input = in.markSupported() ? in : new BufferedInputStream(in);
        try {
            checkCramVersion(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        inputSam = readerFactory(ref).open(SamInputResource.of(input));
        if ( ref == null && inputSam.type() == SamReader.Type.CRAM_TYPE ) {
            throw new IllegalArgumentException(NEEDS_REFERENCE);
        }
        SAMFileWriter writer = new SAMFileWriterFactory().makeSAMWriter(outputHeader(inputSam, unsorted), true, out);
        orderedOutput = unsorted ? null : new CoordinateOrderedWriter(writer);
        outputSam = unsorted ? writer : orderedOutput;
        allReadsAsMerged = merged;
    }

    private static final String NEEDS_REFERENCE = "CRAM needs the reference FASTA it was written against: give it with -r/--reference";

    private static File effectiveReference(File reference) {
        return reference != null ? reference : Defaults.REFERENCE_FASTA;
    }

    private static SamReaderFactory readerFactory(File reference) {
        SamReaderFactory factory = SamReaderFactory.make().enable(SamReaderFactory.Option.DONT_MEMORY_MAP_INDEX).validationStringency(ValidationStringency.LENIENT);
        return reference == null ? factory : factory.referenceSequence(reference.toPath());
    }

    /** True if the file is a CRAM file that htsjdk can read. */
    static boolean isCram(File input, File reference) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(input))) {
            checkCramVersion(in);
        }
        try (SamReader reader = readerFactory(effectiveReference(reference)).open(input)) {
            return reader.type() == SamReader.Type.CRAM_TYPE;
        }
    }

    /**
     * htsjdk 3 reads CRAM up to version 3.0, but recent samtools versions write CRAM 3.1. Says how
     * to convert instead of htsjdk's bare "not supported". The stream must support mark/reset.
     */
    private static void checkCramVersion(InputStream in) throws IOException {
        in.mark(6);
        byte[] head = in.readNBytes(6);
        in.reset();
        boolean cram = head.length == 6 && head[0] == 'C' && head[1] == 'R' && head[2] == 'A' && head[3] == 'M';
        if ( cram && (head[4] > 3 || (head[4] == 3 && head[5] > 0)) ) {
            throw new IllegalArgumentException("CRAM " + head[4] + "." + head[5] + " is not supported, only CRAM 3.0 and older: convert with"
                + " 'samtools view -C --output-fmt-option version=3.0 -T <reference.fa> -o <out.cram> <in.cram>'");
        }
    }

    /**
     * Output is coordinate-sorted unless unsorted output is asked for (issue #26). The writer is
     * created as presorted, so htsjdk checks the order instead of sorting again.
     */
    private static SAMFileHeader outputHeader(SamReader inputSam, Boolean unsorted) {
        SAMFileHeader header = inputSam.getFileHeader().clone();
        header.setSortOrder(unsorted ? SAMFileHeader.SortOrder.unsorted : SAMFileHeader.SortOrder.coordinate);
        return header;
    }


    static void run(String[] args) throws IOException {
        System.err.println("DeDup v" + VERSION);
        // the command line parameters
        Options helpOptions = new Options();
        helpOptions.addOption("h", "help", false, "show this help page");
        Options options = new Options();
        options.addOption("h", "help", false, "show this help page");
        options.addOption("i", "input", true, "the input file if this option is not specified,\nthe input is expected to be piped in");
        options.addOption("o", "output", true, "the output folder. Has to be specified if input is set.");
        options.addOption("r", "reference", true, "the reference FASTA (with a .fai index) for CRAM input.\n CRAM input gives CRAM output.");
        options.addOption("u", "unsorted", false, "Do not automatically sort the output");
        options.addOption("m", "merged", false, "the input only contains merged reads.\n If this option is specified read names are not examined for prefixes.\n Both the start and end of the aligment are considered for all reads.");
        options.addOption("v", "version", false, "the version of DeDup.");
        HelpFormatter helpformatter = new HelpFormatter();
        CommandLineParser parser = new BasicParser();
        try {
            CommandLine cmd = parser.parse(helpOptions, args);
            if (cmd.hasOption('h')) {
                helpformatter.printHelp(CLASS_NAME, options);
                System.exit(0);
            }
        } catch (ParseException e1) {
        }

        String input = "";
        String outputpath = "";
        Boolean merged = Boolean.FALSE;
        Boolean unsorted = Boolean.FALSE;
        File reference = null;
        try {
            CommandLine cmd = parser.parse(options, args);

            if (cmd.hasOption('i')) {
                input = cmd.getOptionValue('i');
                piped = false;
            }
            if (cmd.hasOption('o')) {
                outputpath = cmd.getOptionValue('o');
            }
            if (cmd.hasOption('m')) {
              merged = Boolean.TRUE;
            }
            if (cmd.hasOption('r')) {
              reference = new File(cmd.getOptionValue('r'));
            }
            if(cmd.hasOption('v')){
                System.out.println("DeDup v" + VERSION);
                System.exit(0);
            }
          if (cmd.hasOption('u')){
            unsorted = true;
          }
        } catch (ParseException e) {
            helpformatter.printHelp(CLASS_NAME, options);
            System.err.println(e.getMessage());
            System.exit(1);
        }
        DecimalFormat df = new DecimalFormat("##.##", DecimalFormatSymbols.getInstance(Locale.ROOT)); // always a decimal point (issue #46)

        if (piped) {
            RMDupper rmdup = new RMDupper(System.in, System.out, merged, unsorted, reference);
            rmdup.readSAMFile();
            rmdup.finish(); // flushes the SAM written to stdout (issue #41)

            System.err.println("We are in piping mode!");
            System.err.println("Total reads: " + rmdup.dupStats.total + "\n");
            System.err.println("Mapped reads: " + rmdup.dupStats.mapped_reads + "\n");
            System.err.println("Reverse removed: " + rmdup.dupStats.removed_reverse + "\n");
            System.err.println("Forward removed: " + rmdup.dupStats.removed_forward + "\n");
            System.err.println("Merged removed: " + rmdup.dupStats.removed_merged + "\n");
            System.err.println("Total removed: " + (rmdup.dupStats.removed_forward + rmdup.dupStats.removed_merged
                    + rmdup.dupStats.removed_reverse) + "\n");
            if (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_forward + rmdup.dupStats.removed_reverse == 0) {
                System.err.println("Duplication Rate: " + df.format(0.00));
            } else {
                System.err.println("Duplication Rate: " + df.format((double) (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_forward) / (double) rmdup.dupStats.mapped_reads));
            }


        } else {
            if (outputpath.length() == 0) {
                System.err.println("The output folder has to be specified");
                helpformatter.printHelp(CLASS_NAME, options);
                System.exit(1);
            }

            //Check whether we have a directory as output path, else produce error message and quit!

            File f = new File(outputpath);
            f.mkdirs(); // create the output folder, and its parents, if needed (issue #12)
            if(!f.isDirectory()) {
                System.err.println(f.exists() ? "The output path " + outputpath + " exists and is not a folder"
                    : "Could not create the output folder " + outputpath);
                System.exit(1);
            }

            File inputFile = new File(input);
            // file name without its last extension, e.g. "sample.sorted.bam" -> "sample.sorted"
            String baseName = inputFile.getName().replaceFirst("\\.[^.]*$", "");
            // CRAM input gives CRAM output (issue #8)
            File outputFile = new File(outputpath + "/" + baseName + (isCram(inputFile, reference) ? "_rmdup.cram" : "_rmdup.bam"));
            File outputlog = new File(outputpath + "/" + baseName + ".log");
            File outputhist = new File(outputpath + "/" + baseName + ".hist");
            File outputjson = new File(outputpath + "/" + baseName + ".dedup.json");






            try {
                FileWriter fw = new FileWriter(outputlog);
                FileWriter histfw = new FileWriter(outputhist);
                FileWriter jsonfw = new FileWriter(outputjson);
                BufferedWriter bfw = new BufferedWriter(fw);
                BufferedWriter histbfw = new BufferedWriter(histfw);

                RMDupper rmdup = new RMDupper(inputFile, outputFile, merged, unsorted, reference);
                rmdup.readSAMFile();
                rmdup.inputSam.close();
                rmdup.outputSam.close();

                bfw.write("Input file: " + inputFile.getName() + "\n");
                bfw.write("Total reads: " + rmdup.dupStats.total + "\n");
                bfw.write("Mapped reads: " + rmdup.dupStats.mapped_reads + "\n");
                bfw.write("Reverse removed: " + rmdup.dupStats.removed_reverse + "\n");
                bfw.write("Forward removed: " + rmdup.dupStats.removed_forward + "\n");
                bfw.write("Merged removed: " + rmdup.dupStats.removed_merged + "\n");
                bfw.write("Total removed: " + (rmdup.dupStats.removed_forward + rmdup.dupStats.removed_merged
                    + rmdup.dupStats.removed_reverse) + "\n");
                bfw.write("Duplication Rate: " + df.format(rmdup.dupStats.mapped_reads == 0 ? 0.0 // no NaN without mapped reads (issue #28)
                    : (double) (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_forward) / (double) rmdup.dupStats.mapped_reads));
                bfw.flush();
                bfw.close();

                //Write JSON output, too
                //Add Sample Name to yaml
                String sampleName = input.split("/")[input.split("/").length-1];


                //Add Metadata to JSON output
                HashMap<String, Object> json_map = new HashMap<>();

                HashMap<String, Object> meta_map = new HashMap<>();
                meta_map.put("sample_name", sampleName);
                meta_map.put("tool_name", "DeDup");
                meta_map.put("version", VERSION);

                json_map.put("metadata", meta_map);

                HashMap<String, Object> metric_map = new HashMap<>();
                metric_map.put("total_reads", rmdup.dupStats.total);
                metric_map.put("mapped_reads", rmdup.dupStats.mapped_reads);
                metric_map.put("reverse_removed", rmdup.dupStats.removed_reverse);
                metric_map.put("forward_removed", rmdup.dupStats.removed_forward);
                metric_map.put("merged_removed", rmdup.dupStats.removed_merged);
                metric_map.put("total_removed", rmdup.dupStats.removed_forward + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_merged);
                if(rmdup.dupStats.mapped_reads == 0 ) { //Division by zero bugfix for low coverage / no mapped reads case
                    metric_map.put("dup_rate", df.format((double) 0));
                    metric_map.put("clusterfactor", df.format((double) 0));
                } else {
                    metric_map.put("dup_rate", df.format((double) (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_forward) / (double) rmdup.dupStats.mapped_reads));
                    // Cluster factor: mapped reads before deduplication / mapped reads after it (issue #20)
                    long retained = rmdup.dupStats.mapped_reads - (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_forward);
                    metric_map.put("clusterfactor", df.format(retained > 0 ? (double) rmdup.dupStats.mapped_reads / (double) retained : 0.0));
                }

                json_map.put("metrics", metric_map);
                Gson gson = new GsonBuilder().setPrettyPrinting().create();

                String json = gson.toJson(json_map);

                jsonfw.write(json);
                jsonfw.flush();
                jsonfw.close();

                histbfw.write(rmdup.oc.getHistogram());
                histbfw.flush();
                histbfw.close();


                System.out.println("Total reads: " + rmdup.dupStats.total + "\n");
                System.out.println("Unmerged removed: " + (rmdup.dupStats.removed_forward + rmdup.dupStats.removed_reverse) + "\n");
                System.out.println("Merged removed: " + rmdup.dupStats.removed_merged + "\n");
                System.out.println("Total removed: " + (rmdup.dupStats.removed_forward + rmdup.dupStats.removed_merged
                    + rmdup.dupStats.removed_reverse) + "\n");
                if (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_forward + rmdup.dupStats.removed_reverse == 0) {
                    System.out.println("Duplication Rate: " + df.format(0.00));
                } else {
                    System.out.println("Duplication Rate: " + df.format((double) (rmdup.dupStats.removed_merged + rmdup.dupStats.removed_reverse + rmdup.dupStats.removed_forward) / (double) rmdup.dupStats.mapped_reads));
                }
            } catch (IOException e) {
                throw new IOException("could not write the outputs in " + outputpath + ": " + e.getMessage(), e);
            }
        }
    }

    /**
     * This Method reads a SAM File and parses the input
     * Currently, only merged Reads with the "M" Flag in front are checked for Duplicates.
     * R/F Flags are simply written into output File, also other "non-flagged" ones.
     */
    public void readSAMFile() {
        Comparator<SAMRecord> samRecordComparatorForRecordBuffer = new SAMRecordPositionAndQualityComparator();
        Comparator<SAMRecord> samRecordComparatorForDuplicateBuffer;

        if ( this.allReadsAsMerged ) {
          samRecordComparatorForDuplicateBuffer = new SAMRecordQualityComparator();
        } else {
          samRecordComparatorForDuplicateBuffer = new SAMRecordQualityComparatorPreferMerged();
        }

        PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> recordBuffer = new PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>>(1000, Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, samRecordComparatorForRecordBuffer));
        PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> duplicateBuffer = new PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>>(1000, Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, samRecordComparatorForDuplicateBuffer.reversed()));
        Set<String> discardSet = new HashSet<String>(1000);
        String referenceName = SAMRecord.NO_ALIGNMENT_REFERENCE_NAME;

        Iterator it = inputSam.iterator();
        while (it.hasNext()) {
            SAMRecord curr = (SAMRecord) it.next();
            if ( curr.getReferenceName() == SAMRecord.NO_ALIGNMENT_REFERENCE_NAME ) {
                // Reads without a position come last in sorted input: resolve the mapped reads first
                flushQueue (this.dupStats, this.oc, this.outputSam, this.allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet);
                this.outputSam.addAlignment(curr);
            } else {
                if ( referenceName == curr.getReferenceName() ) {
                    queueOrOutput (this.dupStats, this.oc, this.outputSam, this.allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet, curr);
                } else {
                    flushQueue (this.dupStats, this.oc, this.outputSam, this.allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet);
                    queueOrOutput (this.dupStats, this.oc, this.outputSam, this.allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet, curr);
                    referenceName = curr.getReferenceName();
                }
                if ( this.orderedOutput != null ) {
                    // Nothing written from now on starts before the next input read or an undecided read
                    int watermark = curr.getAlignmentStart();
                    if ( !recordBuffer.isEmpty() ) { watermark = Math.min(watermark, recordBuffer.peek().left); }
                    this.orderedOutput.releaseBefore(curr.getReferenceIndex(), watermark);
                }
            }

            this.dupStats.total++;
            //Do the same for mapped reads, counting each read once (its primary alignment)
            if(! curr.getReadUnmappedFlag() && ! curr.isSecondaryOrSupplementary()){
                this.dupStats.mapped_reads++;
            }
            if(this.dupStats.total % 100000 == 0){
                if(!piped) {
                    System.err.println("Reads treated: " + this.dupStats.total);
                }
            }
        }
        flushQueue(this.dupStats, this.oc, this.outputSam, this.allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet);
    }

    public static void queueOrOutput (DupStats dupStats, OccurenceCounterMerged occurenceCounterMerged, SAMFileWriter outputSam, Boolean allReadsAsMerged, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> recordBuffer, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> duplicateBuffer, Set<String> discardSet, SAMRecord curr) {
        //Don't do anything with unmapped reads, just write them into the output!
        //Secondary and supplementary alignments are not molecules of their own and share the
        //read name of their primary alignment: pass them through without deduplicating (issue #25).
        if (curr.getReadUnmappedFlag() || curr.isSecondaryOrSupplementary()) {
          outputSam.addAlignment(curr);
        } else {
            // Resolve every buffered head that ends before this read starts: such heads cannot have
            // further duplicates. Resolving only one per incoming read let the buffer stay at the
            // size of the deepest pileup for the rest of the contig (issue #22).
            while ( recordBuffer.size() > 0 && recordBuffer.peek().middle < curr.getAlignmentStart() ) {
                checkForDuplication(dupStats, occurenceCounterMerged, outputSam, allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet);
            }
            // Check the read type prefix once, as the read enters the buffer (issue #29)
            String readName = curr.getReadName();
            if ( !allReadsAsMerged && !(readName.startsWith("M_") || readName.startsWith("F_") || readName.startsWith("R_")) ) {
                throw new IllegalArgumentException("read '" + readName + "' has no M_/F_/R_ prefix; use -m/--merged if all reads are merged");
            }
            recordBuffer.add (new ImmutableTriple<Integer, Integer, SAMRecord>(curr.getAlignmentStart(), curr.getAlignmentEnd(), curr));
        }
    }

    public static void flushQueue (DupStats dupStats, OccurenceCounterMerged occurenceCounterMerged, SAMFileWriter outputSam, Boolean allReadsAsMerged, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> recordBuffer, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> duplicateBuffer, Set<String> discardSet) {
        while ( !recordBuffer.isEmpty() ) {
            checkForDuplication (dupStats, occurenceCounterMerged, outputSam, allReadsAsMerged, recordBuffer, duplicateBuffer, discardSet);
        }
        discardSet.clear();
    }

    public static void checkForDuplication (DupStats dupStats, OccurenceCounterMerged occurenceCounterMerged, SAMFileWriter outputSam, Boolean allReadsAsMerged, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> recordBuffer, PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> duplicateBuffer, Set<String> discardSet) {
        // At this point recordBuffer contains all alignments that overlap with its first entry
        // Therefore the task here is to de-duplicate for the first entry in recordBuffer
        duplicateBuffer.clear();

        Iterator<ImmutableTriple<Integer, Integer, SAMRecord>> it = recordBuffer.iterator();
        while (it.hasNext()) {
          ImmutableTriple<Integer, Integer, SAMRecord> maybeDuplicate = it.next();

          if ( allReadsAsMerged ) {
            if ( recordBuffer.peek().left.equals(maybeDuplicate.left)  &&
                 recordBuffer.peek().middle.equals(maybeDuplicate.middle) ) {
                 duplicateBuffer.add(maybeDuplicate);
            }
          } else {
            // We build a logic table
            int testConditon = 0;
            if ( recordBuffer.peek().right.getReadName().startsWith("M_") ) {
              testConditon |= bit(DL.buffer_read_merged);
            } else if ( recordBuffer.peek().right.getReadName().startsWith("F_") ) {
              testConditon |= bit(DL.buffer_read_one);
            } else if ( recordBuffer.peek().right.getReadName().startsWith("R_") ) {
              testConditon |= bit(DL.buffer_read_two);
            } else {
              throw new RuntimeException("Unlabelled read '" + recordBuffer.peek().right.getReadName() + "' read name must start with one of M_,F_,R when not treating all reads as merged");
            }

            if ( maybeDuplicate.right.getReadName().startsWith("M_") ) {
              testConditon |= bit(DL.maybed_read_merged);
            } else if ( maybeDuplicate.right.getReadName().startsWith("F_") ) {
              testConditon |= bit(DL.maybed_read_one);
            } else if ( maybeDuplicate.right.getReadName().startsWith("R_") ) {
              testConditon |= bit(DL.maybed_read_two);
            } else {
              System.err.println("Unlabelled read '" + maybeDuplicate.right.getReadName() + "' read name must start with one of M_,F_,R when not treating all reads as merged");
            }

            if ( recordBuffer.peek().left.equals(maybeDuplicate.left) ) { testConditon |= bit(DL.equal_alignment_start); }
            if ( recordBuffer.peek().middle.equals(maybeDuplicate.middle) ) { testConditon |= bit(DL.equal_alignment_end); }

            boolean duplicateIsShorterOrEqual = maybeDuplicate.middle - maybeDuplicate.left <= recordBuffer.peek().middle - recordBuffer.peek().left;
            boolean duplicateIsLongerOrEqual = recordBuffer.peek().middle - recordBuffer.peek().left <= maybeDuplicate.middle - maybeDuplicate.left;

            if ( duplicateIsShorterOrEqual ) { testConditon |= bit(DL.maybed_shorter_or_equal); }
            if ( duplicateIsLongerOrEqual ) { testConditon |= bit(DL.maybed_longer_or_equal); }

            if ( recordBuffer.peek().right.getReadNegativeStrandFlag() ) { testConditon |= bit(DL.buffer_reverse_strand); } else { testConditon |= bit(DL.buffer_forward_strand); }
            if ( maybeDuplicate.right.getReadNegativeStrandFlag() ) { testConditon |= bit(DL.maybed_reverse_strand); } else { testConditon |= bit(DL.maybed_forward_strand); }

            //System.out.println("Testing for duplication: "+testConditon);
            //System.out.println(recordBuffer.peek().right.getReadName()+"\t"+recordBuffer.peek().right.getAlignmentStart()+"\t"+recordBuffer.peek().right.getAlignmentEnd());
            //System.out.println(maybeDuplicate.right.getReadName()+"\t"+maybeDuplicate.right.getAlignmentStart()+"\t"+maybeDuplicate.right.getAlignmentEnd());

            //for ( EnumSet<DL> match : duplicateConditionSet.stream().filter(dc -> testConditon.containsAll(dc) ).collect(Collectors.toList()) ) {
            //  System.out.println("Match to: "+match);
            //}
            //for ( EnumSet<DL> match : duplicateConditionSet.stream().collect(Collectors.toList()) ) {
            //  System.out.println("Try to match: "+match);
            //  if ( match.containsAll(testConditon) )
            //  {
            //    System.out.println("success");
            //  }
            //}

            // Test for Duplication
            if ( isDuplicateCondition(testConditon) ) {
              duplicateBuffer.add(maybeDuplicate);
            }
          }
        }
        //START DEBUG
/*
System.out.println ("recordBuffer");

Comparator<SAMRecord> samRecordComparatorForRecordBuffer = new SAMRecordPositionAndQualityComparator();
Comparator<SAMRecord> samRecordComparatorForDuplicateBuffer;

if ( allReadsAsMerged ) {
  samRecordComparatorForDuplicateBuffer = new SAMRecordQualityComparator();
} else {
  samRecordComparatorForDuplicateBuffer = new SAMRecordQualityComparatorPreferMerged();
}

ArrayList<ImmutableTriple<Integer, Integer, SAMRecord>> sortedRecordBuffer = new ArrayList<ImmutableTriple<Integer, Integer, SAMRecord>>(recordBuffer.size());
Iterator<ImmutableTriple<Integer, Integer, SAMRecord>> rit = recordBuffer.iterator();

while (rit.hasNext()) {
  sortedRecordBuffer.add(rit.next());
}
sortedRecordBuffer.sort(Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, samRecordComparatorForRecordBuffer));

for ( ImmutableTriple<Integer, Integer, SAMRecord> currTriple : sortedRecordBuffer ) {
    System.out.println(" srb: "+(currTriple.right.getReadNegativeStrandFlag()?"-":"+")+" "+currTriple+" "+SAMRecordQualityComparator.getQualityScore(currTriple.right.getBaseQualityString()));
}

System.out.println ("duplicateBuffer");
ArrayList<ImmutableTriple<Integer, Integer, SAMRecord>> sortedDuplicateBuffer = new ArrayList<ImmutableTriple<Integer, Integer, SAMRecord>>(duplicateBuffer.size());
Iterator<ImmutableTriple<Integer, Integer, SAMRecord>> dit = duplicateBuffer.iterator();
while (dit.hasNext()) {
    sortedDuplicateBuffer.add(dit.next());
}
sortedDuplicateBuffer.sort(Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getMiddle));

for ( ImmutableTriple<Integer, Integer, SAMRecord> currTriple : sortedDuplicateBuffer ) {
    System.out.println(" dbe: "+(currTriple.right.getReadNegativeStrandFlag()?"-":"+")+" "+currTriple+" "+SAMRecordQualityComparator.getQualityScore(currTriple.right.getBaseQualityString()));
}

// Sort again with priority queue order
sortedDuplicateBuffer.sort(Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, samRecordComparatorForDuplicateBuffer.reversed()));
for ( ImmutableTriple<Integer, Integer, SAMRecord> currTriple : sortedDuplicateBuffer ) {
    System.out.println("sdbe: "+(currTriple.right.getReadNegativeStrandFlag()?"-":"+")+" "+currTriple+" "+SAMRecordQualityComparator.getQualityScore(currTriple.right.getBaseQualityString()));
}
*/
//END DEBUG
       if ( !duplicateBuffer.isEmpty() && !discardSet.contains(duplicateBuffer.peek().right.getReadName()) ) {
         //System.out.println("WRITE "+duplicateBuffer.peek());
         decrementDuplicateStats(dupStats, allReadsAsMerged, duplicateBuffer.peek().right.getReadName());
         occurenceCounterMerged.putValue(Long.valueOf(duplicateBuffer.stream().filter(d -> allReadsAsMerged || d.right.getReadName().startsWith("M_")).count()).intValue() - 1);
         outputSam.addAlignment(duplicateBuffer.peek().right);
       }
       while ( !duplicateBuffer.isEmpty() ) {
         discardSet.add(duplicateBuffer.poll().right.getReadName());
       }
       // Maintain the invariant that the first item in recordBuffer may have duplicates
       while ( !recordBuffer.isEmpty() && discardSet.contains(recordBuffer.peek().right.getReadName()) ) {
         String duplicateReadName = recordBuffer.poll().right.getReadName();
         incrementDuplicateStats(dupStats, allReadsAsMerged, duplicateReadName);
         discardSet.remove(duplicateReadName);
       }
    }

    public void finish () throws IOException {
        this.inputSam.close();
        this.outputSam.close();
    }

    public static void incrementDuplicateStats (DupStats dupStats, Boolean allReadsAsMerged, String readName) {
      if ( allReadsAsMerged || readName.startsWith("M_") ) {
        dupStats.removed_merged++;
      } else if ( readName.startsWith("F_") ) {
        dupStats.removed_forward++;
      } else if ( readName.startsWith("R_") ) {
        dupStats.removed_reverse++;
      }
    }

    public static void decrementDuplicateStats (DupStats dupStats, Boolean allReadsAsMerged, String readName) {
      if ( allReadsAsMerged || readName.startsWith("M_") ) {
        dupStats.removed_merged--;
      } else if ( readName.startsWith("F_") ) {
        dupStats.removed_forward--;
      } else if ( readName.startsWith("R_") ) {
        dupStats.removed_reverse--;
      }
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {
            // One line on stderr and a non-zero exit status, so pipelines notice (issue #27)
            System.err.println("DeDup: error: " + (e.getMessage() != null ? e.getMessage() : e.toString()));
            System.exit(1);
        }
    }
}

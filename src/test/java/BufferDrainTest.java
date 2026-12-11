package test.java;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.util.Comparator;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;

import htsjdk.samtools.SAMFileHeader;
import htsjdk.samtools.SAMFileWriter;
import htsjdk.samtools.SAMFileWriterFactory;
import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SAMSequenceRecord;
import org.apache.commons.lang3.tuple.ImmutableTriple;
import org.junit.Test;

import main.java.RMDupper;
import main.java.SAMRecordPositionAndQualityComparator;
import main.java.SAMRecordQualityComparator;
import main.java.datastructure.DupStats;
import main.java.datastructure.OccurenceCounterMerged;

/** After a pileup, the record buffer must shrink back to the local depth (issue #22). */
public class BufferDrainTest {

  private static SAMRecord read(SAMFileHeader header, String name, int start, int length) {
    SAMRecord r = new SAMRecord(header);
    r.setReadName(name);
    r.setReferenceName("chr1");
    r.setAlignmentStart(start);
    r.setCigarString(length + "M");
    r.setReadString("A".repeat(length));
    r.setBaseQualityString("I".repeat(length));
    return r;
  }

  @Test
  public void bufferDrainsAfterPileup () {
    SAMFileHeader header = new SAMFileHeader();
    header.addSequence(new SAMSequenceRecord("chr1", 1000000));
    SAMFileWriter out = new SAMFileWriterFactory().makeSAMWriter(header, true, new ByteArrayOutputStream());
    PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> recordBuffer = new PriorityQueue<>(
        Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, new SAMRecordPositionAndQualityComparator()));
    PriorityQueue<ImmutableTriple<Integer, Integer, SAMRecord>> duplicateBuffer = new PriorityQueue<>(
        Comparator.comparing(ImmutableTriple<Integer, Integer, SAMRecord>::getRight, new SAMRecordQualityComparator().reversed()));
    Set<String> discardSet = new HashSet<>();
    DupStats stats = new DupStats();
    OccurenceCounterMerged hist = new OccurenceCounterMerged();

    // 1000 distinct merged molecules stacked over ~100 bp: all of them overlap each other
    int n = 0;
    for (int i = 0; i < 1000; i++) {
      SAMRecord r = read(header, "M_pile" + (n++), 1000 + i / 20, 30 + (i % 20) * 3);
      RMDupper.queueOrOutput(stats, hist, out, Boolean.TRUE, recordBuffer, duplicateBuffer, discardSet, r);
    }
    // then sparse, non-overlapping reads
    for (int j = 0; j < 300; j++) {
      SAMRecord r = read(header, "M_tail" + (n++), 5000 + 200 * j, 50);
      RMDupper.queueOrOutput(stats, hist, out, Boolean.TRUE, recordBuffer, duplicateBuffer, discardSet, r);
      assertEquals("only the newest read may remain buffered", 1, recordBuffer.size());
    }
    assertEquals(0, stats.removed_merged);
  }
}

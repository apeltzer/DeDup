package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import htsjdk.samtools.SAMFileHeader;
import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SAMSequenceRecord;
import org.junit.Test;

import main.java.ReadBuffer;
import main.java.SAMRecordPositionAndQualityComparator;

/** The start and end index of the record buffer stay in step with its queue (issue #9). */
public class ReadBufferTest {

  private static final SAMFileHeader HEADER = new SAMFileHeader();
  static {
    HEADER.addSequence(new SAMSequenceRecord("chr1", 1000000));
  }

  private static SAMRecord read(String name, int start, int length, char quality) {
    SAMRecord r = new SAMRecord(HEADER);
    r.setReadName(name);
    r.setReferenceName("chr1");
    r.setAlignmentStart(start);
    r.setCigarString(length + "M");
    r.setReadString("A".repeat(length));
    r.setBaseQualityString(String.valueOf(quality).repeat(length));
    return r;
  }

  private static List<SAMRecord> records(List<ReadBuffer.Entry> entries) {
    List<SAMRecord> result = new ArrayList<>();
    for (ReadBuffer.Entry e : entries) {
      result.add(e.record);
    }
    return result;
  }

  /** Same records, compared by identity, in any order. */
  private static void assertSameRecords(List<SAMRecord> expected, List<SAMRecord> actual) {
    assertEquals(expected.size(), actual.size());
    Map<SAMRecord, Boolean> seen = new IdentityHashMap<>();
    for (SAMRecord r : actual) {
      seen.put(r, Boolean.TRUE);
    }
    for (SAMRecord r : expected) {
      assertEquals("missing " + r.getReadName(), Boolean.TRUE, seen.get(r));
    }
  }

  @Test
  public void indexMatchesContentAfterEveryChange() {
    Random random = new Random(7);
    ReadBuffer buffer = new ReadBuffer();
    List<SAMRecord> content = new ArrayList<>();
    for (int step = 0; step < 5000; step++) {
      if (content.isEmpty() || random.nextInt(3) > 0) {
        // few distinct starts and lengths, so that the index lists hold many reads
        SAMRecord r = read("M_" + step, 100 + random.nextInt(8), 5 + random.nextInt(6), "5?I".charAt(random.nextInt(3)));
        buffer.add(r);
        content.add(r);
      } else {
        SAMRecord expectedHead = Collections.min(content, new SAMRecordPositionAndQualityComparator());
        assertSame(expectedHead, buffer.peek().record);
        ReadBuffer.Entry polled = buffer.poll();
        assertSame(expectedHead, polled.record);
        content.remove(expectedHead);
      }
      assertEquals(content.size(), buffer.size());
      for (int pos = 95; pos < 125; pos++) {
        List<SAMRecord> withStart = new ArrayList<>();
        List<SAMRecord> withEnd = new ArrayList<>();
        for (SAMRecord r : content) {
          if (r.getAlignmentStart() == pos) { withStart.add(r); }
          if (r.getAlignmentEnd() == pos) { withEnd.add(r); }
        }
        assertSameRecords(withStart, records(buffer.withStart(pos)));
        assertSameRecords(withEnd, records(buffer.withEnd(pos)));
      }
    }
  }

  @Test
  public void emptyBuffer() {
    ReadBuffer buffer = new ReadBuffer();
    assertEquals(0, buffer.size());
    assertEquals(null, buffer.peek());
    assertEquals(null, buffer.poll());
    assertEquals(0, buffer.withStart(100).size());
    assertEquals(0, buffer.withEnd(100).size());
  }
}

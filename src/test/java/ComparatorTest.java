package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Comparator;
import java.util.PriorityQueue;

import htsjdk.samtools.SAMFileHeader;
import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SAMSequenceRecord;
import org.junit.Test;

import main.java.QualityScore;
import main.java.SAMRecordPositionAndQualityComparator;
import main.java.SAMRecordQualityComparator;
import main.java.SAMRecordQualityComparatorPreferMerged;

/** Comparators must define a total, deterministic order (issue #21). */
public class ComparatorTest {

  private static final SAMFileHeader HEADER = new SAMFileHeader();
  static {
    HEADER.addSequence(new SAMSequenceRecord("chr1", 100000));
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

  private static void assertConsistent(Comparator<SAMRecord> c, SAMRecord a, SAMRecord b) {
    assertEquals("compare(a,b) must be -compare(b,a)", Integer.signum(c.compare(a, b)), -Integer.signum(c.compare(b, a)));
  }

  @Test
  public void preferMergedComparatorIsAntisymmetricForUnmergedTies () {
    SAMRecord f1 = read("F_1", 100, 40, 'I');
    SAMRecord f2 = read("F_2", 100, 40, 'I');
    Comparator<SAMRecord> c = new SAMRecordQualityComparatorPreferMerged();
    assertConsistent(c, f1, f2);
    assertTrue("distinct reads must not compare equal", c.compare(f1, f2) != 0);
  }

  @Test
  public void qualityTiesKeepTheSmallestReadName () {
    // the duplicate buffer uses the reversed comparator: its head is the read that is kept
    SAMRecord a = read("M_b", 100, 40, 'I');
    SAMRecord b = read("M_a", 100, 40, 'I');
    SAMRecord c = read("M_c", 100, 40, 'I');
    for (Comparator<SAMRecord> base : new Comparator[] {new SAMRecordQualityComparator(), new SAMRecordQualityComparatorPreferMerged()}) {
      PriorityQueue<SAMRecord> q = new PriorityQueue<>(base.reversed());
      q.add(a); q.add(c); q.add(b);
      assertEquals("M_a", q.peek().getReadName());
    }
  }

  @Test
  public void mergedReadWinsAQualityTieWhenPreferred () {
    SAMRecord f = read("F_a", 100, 40, 'I');
    SAMRecord m = read("M_z", 100, 40, 'I');
    PriorityQueue<SAMRecord> q = new PriorityQueue<>(new SAMRecordQualityComparatorPreferMerged().reversed());
    q.add(f); q.add(m);
    assertEquals("M_z", q.peek().getReadName());
  }

  @Test
  public void higherQualityStillWins () {
    SAMRecord low = read("M_a", 100, 40, '5');
    SAMRecord high = read("M_b", 100, 40, 'I');
    PriorityQueue<SAMRecord> q = new PriorityQueue<>(new SAMRecordQualityComparator().reversed());
    q.add(low); q.add(high);
    assertEquals("M_b", q.peek().getReadName());
  }

  @Test
  public void positionComparatorOrdersByStartThenQualityThenName () {
    Comparator<SAMRecord> c = new SAMRecordPositionAndQualityComparator();
    SAMRecord early = read("M_z", 100, 40, '5');
    SAMRecord late = read("M_a", 101, 40, 'I');
    SAMRecord better = read("M_y", 100, 40, 'I');
    SAMRecord tieA = read("M_a", 100, 40, 'I');
    assertTrue(c.compare(early, late) < 0);
    assertTrue(c.compare(better, early) < 0);
    assertTrue(c.compare(tieA, better) < 0);
    assertConsistent(c, tieA, better);
  }

  @Test
  public void cachedQualityScoreEqualsSumOfQualityCharacters () {
    SAMRecord r = read("M_a", 100, 3, 'I');
    r.setBaseQualityString("I5#");
    assertEquals('I' + '5' + '#', QualityScore.of(r));
    SAMRecord missing = read("M_b", 100, 3, 'I');
    missing.setBaseQualities(SAMRecord.NULL_QUALS);
    assertEquals(SAMRecordQualityComparator.getQualityScore(missing.getBaseQualityString()), QualityScore.of(missing));
  }
}

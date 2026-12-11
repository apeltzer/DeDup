package main.java;

import java.util.PriorityQueue;

import htsjdk.samtools.SAMFileHeader;
import htsjdk.samtools.SAMFileWriter;
import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SAMRecordCoordinateComparator;
import htsjdk.samtools.util.ProgressLoggerInterface;

/**
 * Writes records in coordinate order although they are added in the order in which duplicate
 * groups are resolved (issue #26). Added records are held until {@link #releaseBefore} says that
 * nothing added later can start before them. Records without a reference (unplaced unmapped reads)
 * come last in coordinate order: adding one writes everything held first.
 */
public final class CoordinateOrderedWriter implements SAMFileWriter {

  private final SAMFileWriter out;
  private final PriorityQueue<SAMRecord> held = new PriorityQueue<>(1000, new SAMRecordCoordinateComparator());

  public CoordinateOrderedWriter(SAMFileWriter out) {
    this.out = out;
  }

  @Override
  public void addAlignment(SAMRecord record) {
    if (record.getReferenceIndex() == SAMRecord.NO_ALIGNMENT_REFERENCE_INDEX) {
      releaseAll();
      out.addAlignment(record);
    } else {
      held.add(record);
    }
  }

  /** Writes the held records that start before the given position, in coordinate order. */
  public void releaseBefore(int referenceIndex, int alignmentStart) {
    while (!held.isEmpty()) {
      SAMRecord first = held.peek();
      int ref = first.getReferenceIndex();
      if (ref > referenceIndex || (ref == referenceIndex && first.getAlignmentStart() >= alignmentStart)) {
        return;
      }
      out.addAlignment(held.poll());
    }
  }

  private void releaseAll() {
    while (!held.isEmpty()) {
      out.addAlignment(held.poll());
    }
  }

  /** The number of records held back; for tests. */
  public int heldCount() {
    return held.size();
  }

  @Override
  public SAMFileHeader getFileHeader() {
    return out.getFileHeader();
  }

  @Override
  public void setProgressLogger(ProgressLoggerInterface progress) {
    out.setProgressLogger(progress);
  }

  @Override
  public void close() {
    releaseAll();
    out.close();
  }
}

package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import htsjdk.samtools.SAMFileHeader;
import htsjdk.samtools.SAMFileWriter;
import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SAMRecordCoordinateComparator;
import htsjdk.samtools.SAMSequenceRecord;
import htsjdk.samtools.SamInputResource;
import htsjdk.samtools.SamReader;
import htsjdk.samtools.SamReaderFactory;
import htsjdk.samtools.util.ProgressLoggerInterface;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.CoordinateOrderedWriter;
import main.java.RMDupper;

/** Output is coordinate-sorted by default, and written as resolved with -u (issue #26). */
public class SortedOutputTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private static final String HEADER = "@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n@SQ\tSN:chr2\tLN:100000\n";

  private static String read(String name, int flag, String ref, int start, int length) {
    boolean unmapped = (flag & 4) != 0;
    return String.join("\t", name, String.valueOf(flag), ref, String.valueOf(start), unmapped ? "0" : "37",
        unmapped ? "*" : length + "M", "*", "0", "0", "A".repeat(length), "I".repeat(length)) + "\n";
  }

  /**
   * Reads whose order of resolution differs from coordinate order: the unmapped read placed at
   * chr1:120 and the unplaced read are passed through as soon as they are read, while M_a and M_b
   * wait in the buffer.
   */
  private static final String OUT_OF_ORDER = HEADER
      + read("M_a", 0, "chr1", 100, 50)
      + read("M_b", 0, "chr1", 110, 50)
      + read("M_u", 4, "chr1", 120, 50)
      + read("M_c", 0, "chr1", 300, 50)
      + read("M_d", 16, "chr2", 50, 40)
      + read("M_x", 4, "*", 0, 30);

  private static SamReader dedup(InputStream in, boolean unsorted) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    RMDupper rmdup = new RMDupper(in, out, false, unsorted);
    rmdup.readSAMFile();
    rmdup.finish();
    return SamReaderFactory.makeDefault().open(SamInputResource.of(new ByteArrayInputStream(out.toByteArray())));
  }

  private static InputStream sam(String text) {
    return new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
  }

  private static List<SAMRecord> records(SamReader reader) {
    List<SAMRecord> result = new ArrayList<>();
    reader.forEach(result::add);
    return result;
  }

  private static void assertCoordinateSorted(List<SAMRecord> records) {
    SAMRecordCoordinateComparator c = new SAMRecordCoordinateComparator();
    for (int i = 1; i < records.size(); i++) {
      assertTrue("record " + i + " (" + records.get(i).getSAMString().trim() + ") is out of order",
          c.fileOrderCompare(records.get(i - 1), records.get(i)) <= 0);
    }
  }

  @Test
  public void defaultOutputIsCoordinateSorted() throws IOException {
    SamReader reader = dedup(sam(OUT_OF_ORDER), false);
    assertEquals(SAMFileHeader.SortOrder.coordinate, reader.getFileHeader().getSortOrder());
    List<SAMRecord> out = records(reader);
    assertCoordinateSorted(out);
    List<String> names = new ArrayList<>();
    out.forEach(r -> names.add(r.getReadName()));
    assertEquals(List.of("M_a", "M_b", "M_u", "M_c", "M_d", "M_x"), names);
  }

  @Test
  public void testBamsComeOutSorted() throws IOException {
    for (String bam : new String[] {"/stack_test.bam", "/yield_test.bam", "/reverse_merged_test.bam"}) {
      SamReader reader = dedup(getClass().getResourceAsStream(bam), false);
      assertEquals(bam, SAMFileHeader.SortOrder.coordinate, reader.getFileHeader().getSortOrder());
      assertCoordinateSorted(records(reader));
    }
  }

  @Test
  public void unsortedOutputKeepsTheSameReads() throws IOException {
    SamReader reader = dedup(sam(OUT_OF_ORDER), true);
    assertEquals(SAMFileHeader.SortOrder.unsorted, reader.getFileHeader().getSortOrder());
    List<String> names = new ArrayList<>();
    records(reader).forEach(r -> names.add(r.getReadName()));
    names.sort(null);
    assertEquals(List.of("M_a", "M_b", "M_c", "M_d", "M_u", "M_x"), names);
  }

  @Test
  public void commandLineSortsByDefaultAndNotWithU() throws IOException {
    File input = tmp.newFile("in.sam");
    Files.write(input.toPath(), OUT_OF_ORDER.getBytes(StandardCharsets.US_ASCII));

    File sorted = tmp.newFolder("sorted");
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", sorted.getPath()});
    try (SamReader r = SamReaderFactory.makeDefault().open(new File(sorted, "in_rmdup.bam").toPath())) {
      assertEquals(SAMFileHeader.SortOrder.coordinate, r.getFileHeader().getSortOrder());
      assertCoordinateSorted(records(r));
    }

    File unsorted = tmp.newFolder("unsorted");
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", unsorted.getPath(), "-u"});
    try (SamReader r = SamReaderFactory.makeDefault().open(new File(unsorted, "in_rmdup.bam").toPath())) {
      assertEquals(SAMFileHeader.SortOrder.unsorted, r.getFileHeader().getSortOrder());
    }
  }

  /** A writer that records what reaches it. */
  private static final class Collecting implements SAMFileWriter {
    final List<String> written = new ArrayList<>();
    public void addAlignment(SAMRecord r) { written.add(r.getReadName()); }
    public SAMFileHeader getFileHeader() { return null; }
    public void setProgressLogger(ProgressLoggerInterface p) { }
    public void close() { }
  }

  private static SAMRecord record(SAMFileHeader header, String name, int ref, int start) {
    SAMRecord r = new SAMRecord(header);
    r.setReadName(name);
    r.setReferenceIndex(ref);
    r.setAlignmentStart(start);
    r.setCigarString("10M");
    if (ref < 0) {
      r.setReadUnmappedFlag(true);
      r.setCigarString("*");
    }
    return r;
  }

  @Test
  public void writerReleasesOnlyRecordsBeforeTheWatermark() {
    SAMFileHeader header = new SAMFileHeader();
    header.addSequence(new SAMSequenceRecord("chr1", 1000));
    header.addSequence(new SAMSequenceRecord("chr2", 1000));
    Collecting sink = new Collecting();
    CoordinateOrderedWriter w = new CoordinateOrderedWriter(sink);

    w.addAlignment(record(header, "c", 0, 30));
    w.addAlignment(record(header, "a", 0, 10));
    w.addAlignment(record(header, "b", 0, 20));
    w.releaseBefore(0, 20);
    assertEquals(List.of("a"), sink.written);
    assertEquals(2, w.heldCount());

    w.addAlignment(record(header, "d", 1, 5));
    w.releaseBefore(1, 1);
    assertEquals(List.of("a", "b", "c"), sink.written);

    w.addAlignment(record(header, "unplaced", -1, 0));
    assertEquals(List.of("a", "b", "c", "d", "unplaced"), sink.written);
    assertEquals(0, w.heldCount());
  }
}

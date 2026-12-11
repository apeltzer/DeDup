package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SamReader;
import htsjdk.samtools.SamReaderFactory;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/**
 * Secondary and supplementary alignments are passed through without taking part in
 * deduplication, and are not counted as mapped reads (issue #25).
 */
public class SecondaryAlignmentTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private static String read(String name, int flag, int start, int length, char quality) {
    return String.join("\t", name, String.valueOf(flag), "chr1", String.valueOf(start), "37",
        length + "M", "*", "0", "0", "A".repeat(length), String.valueOf(quality).repeat(length));
  }

  /** Runs DeDup on the reads; returns the output as "name flag start" and the log text. */
  private String[] run(Set<String> kept, String... reads) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n");
    for (String r : reads) {
      sam.append(r).append('\n');
    }
    File input = tmp.newFile("in.sam");
    Files.write(input.toPath(), sam.toString().getBytes(StandardCharsets.US_ASCII));
    File outDir = tmp.newFolder("out");
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", outDir.getPath()});

    try (SamReader r = SamReaderFactory.makeDefault().open(new File(outDir, "in_rmdup.bam").toPath())) {
      for (SAMRecord rec : r) {
        kept.add(rec.getReadName() + " " + rec.getFlags() + " " + rec.getAlignmentStart());
      }
    }
    return new String(Files.readAllBytes(new File(outDir, "in.log").toPath()), StandardCharsets.UTF_8).split("\n");
  }

  private static Set<String> set(String... s) {
    return new HashSet<>(Arrays.asList(s));
  }

  @Test
  public void secondaryIsPassedThroughAndNotCounted() throws IOException {
    Set<String> kept = new HashSet<>();
    String[] log = run(kept,
        read("M_a", 0, 100, 40, 'I'),
        read("M_a", 256, 100, 40, 'I'),
        read("M_b", 0, 100, 40, '?'),
        read("M_c", 0, 500, 40, 'I'));
    assertEquals(set("M_a 0 100", "M_a 256 100", "M_c 0 500"), kept);
    assertTrue(Arrays.asList(log).contains("Mapped reads: 3"));
    assertTrue(Arrays.asList(log).contains("Total removed: 1"));
  }

  @Test
  public void primaryIsKeptWhenItsSecondaryDuplicatesAnotherRead() throws IOException {
    Set<String> kept = new HashSet<>();
    String[] log = run(kept,
        read("M_b", 0, 100, 40, 'I'),
        read("M_a", 0, 100, 21, 'I'),
        read("M_a", 256, 100, 40, '&'),
        read("M_c", 0, 400, 40, 'I'));
    assertEquals(set("M_b 0 100", "M_a 0 100", "M_a 256 100", "M_c 0 400"), kept);
    assertTrue(Arrays.asList(log).contains("Mapped reads: 3"));
    assertTrue(Arrays.asList(log).contains("Total removed: 0"));
  }

  @Test
  public void supplementaryIsPassedThroughAndNotCounted() throws IOException {
    Set<String> kept = new HashSet<>();
    String[] log = run(kept,
        read("M_a", 0, 100, 40, 'I'),
        read("M_b", 2048, 100, 40, 'I'),
        read("M_b", 0, 300, 40, 'I'));
    assertEquals(set("M_a 0 100", "M_b 2048 100", "M_b 0 300"), kept);
    assertTrue(Arrays.asList(log).contains("Mapped reads: 2"));
    assertTrue(Arrays.asList(log).contains("Total removed: 0"));
  }
}

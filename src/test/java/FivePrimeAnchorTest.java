package test.java;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import main.java.RMDupper;

/**
 * Unmerged reads are compared on their 5' end: the alignment start when mapped forward,
 * the alignment end when mapped reverse. Read 2 (R_) is treated like read 1 (F_), because
 * both are mapped as sequenced (issue #24).
 */
public class FivePrimeAnchorTest {

  private static final int FORWARD = 0;
  private static final int REVERSE = 16;

  private static String read(String name, int flag, int start, int length, char quality) {
    return String.join("\t", name, String.valueOf(flag), "chr1", String.valueOf(start), "37",
        length + "M", "*", "0", "0", "A".repeat(length), String.valueOf(quality).repeat(length));
  }

  private static Set<String> dedup(String... reads) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n");
    for (String r : reads) {
      sam.append(r).append('\n');
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    RMDupper rmdup = new RMDupper(new ByteArrayInputStream(sam.toString().getBytes(StandardCharsets.US_ASCII)), out, false, false);
    rmdup.readSAMFile();
    rmdup.finish();
    return new HashSet<>(Utils.getReadNamesFromSAM(new ByteArrayInputStream(out.toByteArray())));
  }

  private static Set<String> names(String... names) {
    return new HashSet<>(Arrays.asList(names));
  }

  @Test
  public void forwardReadTwoWithSameStartIsDuplicate() throws IOException {
    assertEquals(names("R_long"), dedup(
        read("R_long", FORWARD, 100, 50, 'I'),
        read("R_short", FORWARD, 100, 40, 'I')));
  }

  @Test
  public void forwardReadTwoWithOnlySameEndIsNotDuplicate() throws IOException {
    assertEquals(names("R_a", "R_b"), dedup(
        read("R_a", FORWARD, 100, 50, 'I'),
        read("R_b", FORWARD, 110, 40, 'I')));
  }

  @Test
  public void reverseReadTwoWithSameEndIsDuplicate() throws IOException {
    assertEquals(names("R_long"), dedup(
        read("R_long", REVERSE, 100, 50, 'I'),
        read("R_short", REVERSE, 110, 40, 'I')));
  }

  @Test
  public void reverseReadTwoWithOnlySameStartIsNotDuplicate() throws IOException {
    assertEquals(names("R_a", "R_b"), dedup(
        read("R_a", REVERSE, 100, 50, 'I'),
        read("R_b", REVERSE, 100, 40, 'I')));
  }

  @Test
  public void readOneAndReadTwoWithSameForwardFivePrimeEndAreDuplicates() throws IOException {
    assertEquals(names("F_good"), dedup(
        read("F_good", FORWARD, 100, 50, 'I'),
        read("R_poor", FORWARD, 100, 50, '5')));
  }

  @Test
  public void readOneAndReadTwoWithSameReverseFivePrimeEndAreDuplicates() throws IOException {
    assertEquals(names("R_good"), dedup(
        read("F_poor", REVERSE, 100, 50, '5'),
        read("R_good", REVERSE, 110, 40, 'I')));
  }

  @Test
  public void forwardReadTwoSharingStartWithMergedReadIsDuplicate() throws IOException {
    assertEquals(names("M_molecule"), dedup(
        read("M_molecule", FORWARD, 100, 50, '5'),
        read("R_part", FORWARD, 100, 30, 'I')));
  }

  @Test
  public void reverseReadTwoSharingEndWithMergedReadIsDuplicate() throws IOException {
    assertEquals(names("M_molecule"), dedup(
        read("M_molecule", FORWARD, 100, 50, '5'),
        read("R_part", REVERSE, 120, 30, 'I')));
  }

  @Test
  public void readTwoOnOppositeStrandsIsNotDuplicate() throws IOException {
    assertEquals(names("R_fwd", "R_rev"), dedup(
        read("R_fwd", FORWARD, 100, 50, 'I'),
        read("R_rev", REVERSE, 100, 50, 'I')));
  }
}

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
 * An unmerged read that matches merged reads is removed in favour of them, and does not join merged
 * reads with different ends into one group (issue #19).
 */
public class MergedFamiliesTest {

  private static final int FORWARD = 0;
  private static final int REVERSE = 16;

  /** A read with Phred quality q on every base. */
  private static String read(String name, int flag, int start, int length, int q) {
    return String.join("\t", name, String.valueOf(flag), "chr1", String.valueOf(start), "60",
        length + "M", "*", "0", "0", "A".repeat(length), String.valueOf((char) (q + 33)).repeat(length));
  }

  private static Set<String> dedup(String... reads) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:1000\n");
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

  /** The example from issue #19: 0.12.9 and 0.13.0 kept only F_read. */
  @Test
  public void unmergedReadDoesNotJoinMergedReadsWithDifferentEnds() throws IOException {
    assertEquals(names("M_read1", "M_read2"), dedup(
        read("F_read", FORWARD, 100, 40, 40),
        read("M_read1", FORWARD, 100, 50, 20),
        read("M_read2", FORWARD, 100, 60, 10)));
  }

  @Test
  public void reverseUnmergedReadDoesNotJoinMergedReadsWithDifferentStarts() throws IOException {
    // all three end at 159, the 5' end of the reverse unmerged read
    assertEquals(names("M_read1", "M_read2"), dedup(
        read("M_read2", REVERSE, 100, 60, 10),
        read("M_read1", REVERSE, 110, 50, 20),
        read("R_read", REVERSE, 120, 40, 40)));
  }

  @Test
  public void mergedReadIsKeptOverBetterUnmergedRead() throws IOException {
    // F_ has the higher quality sum (45 x 73 > 50 x 53), but only the merged read shows both ends
    assertEquals(names("M_molecule"), dedup(
        read("M_molecule", FORWARD, 100, 50, 20),
        read("F_part", FORWARD, 100, 45, 40)));
  }

  @Test
  public void unmergedReadLongerThanMergedReadIsKept() throws IOException {
    // the unmerged read extends past the merged read, so it is not from that molecule
    assertEquals(names("M_short", "F_long"), dedup(
        read("M_short", FORWARD, 100, 40, 30),
        read("F_long", FORWARD, 100, 50, 30)));
  }

  @Test
  public void coveredUnmergedReadDoesNotRemoveTheOthers() throws IOException {
    // F_covered fits inside M_molecule and is removed; F_long does not and is kept for its own molecule
    assertEquals(names("M_molecule", "F_long"), dedup(
        read("M_molecule", FORWARD, 100, 40, 20),
        read("F_covered", FORWARD, 100, 30, 40),
        read("F_long", FORWARD, 100, 50, 20)));
  }

  @Test
  public void unmergedCopiesAreStillDeduplicated() throws IOException {
    assertEquals(names("F_good", "M_other"), dedup(
        read("F_good", FORWARD, 100, 50, 40),
        read("R_poor", FORWARD, 100, 48, 20),
        read("M_other", FORWARD, 101, 40, 30)));
  }
}

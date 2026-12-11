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
 * Merged reads with the same start and end are only duplicates when they map to the same strand,
 * with and without -m (issue #18).
 */
public class StrandAwareMergedTest {

  private static final int FORWARD = 0;
  private static final int REVERSE = 16;

  private static String read(String name, int flag, int start, int length, char quality) {
    return String.join("\t", name, String.valueOf(flag), "chr1", String.valueOf(start), "60",
        length + "M", "*", "0", "0", "A".repeat(length), String.valueOf(quality).repeat(length));
  }

  private static Set<String> dedup(boolean allReadsAsMerged, String... reads) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:1000\n");
    for (String r : reads) {
      sam.append(r).append('\n');
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    RMDupper rmdup = new RMDupper(new ByteArrayInputStream(sam.toString().getBytes(StandardCharsets.US_ASCII)), out, allReadsAsMerged, false);
    rmdup.readSAMFile();
    rmdup.finish();
    return new HashSet<>(Utils.getReadNamesFromSAM(new ByteArrayInputStream(out.toByteArray())));
  }

  private static Set<String> names(String... names) {
    return new HashSet<>(Arrays.asList(names));
  }

  /** The example from issue #18: two forward copies and one reverse read at the same position. */
  private static final String[] ISSUE_18 = {
      read("M_forward1", FORWARD, 100, 40, 'I'),
      read("M_forward2", FORWARD, 100, 40, 'H'),
      read("M_reverse1", REVERSE, 100, 40, 'G'),
  };

  @Test
  public void oppositeStrandIsKeptWithMergedOption() throws IOException {
    assertEquals(names("M_forward1", "M_reverse1"), dedup(true, ISSUE_18));
  }

  @Test
  public void oppositeStrandIsKeptWithPrefixes() throws IOException {
    assertEquals(names("M_forward1", "M_reverse1"), dedup(false, ISSUE_18));
  }

  @Test
  public void reverseStrandCopiesAreStillDuplicates() throws IOException {
    String[] reads = {
        read("M_rev_poor", REVERSE, 100, 40, '5'),
        read("M_rev_good", REVERSE, 100, 40, 'I'),
        read("M_fwd", FORWARD, 100, 40, '5'),
    };
    assertEquals(names("M_rev_good", "M_fwd"), dedup(true, reads));
    assertEquals(names("M_rev_good", "M_fwd"), dedup(false, reads));
  }

  @Test
  public void bestCopyIsKeptOnEachStrand() throws IOException {
    String[] reads = {
        read("M_f1", FORWARD, 100, 40, '5'),
        read("M_r1", REVERSE, 100, 40, 'I'),
        read("M_f2", FORWARD, 100, 40, 'I'),
        read("M_r2", REVERSE, 100, 40, '5'),
    };
    assertEquals(names("M_f2", "M_r1"), dedup(true, reads));
    assertEquals(names("M_f2", "M_r1"), dedup(false, reads));
  }
}

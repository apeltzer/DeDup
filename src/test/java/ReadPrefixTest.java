package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import main.java.RMDupper;

/** Without -m, a mapped read without an M_/F_/R_ prefix stops DeDup with a clear message (issue #29). */
public class ReadPrefixTest {

  private static String read(String name, int flag, int start) {
    boolean unmapped = (flag & 4) != 0;
    return String.join("\t", name, String.valueOf(flag), unmapped ? "*" : "chr1", String.valueOf(start),
        unmapped ? "0" : "37", unmapped ? "*" : "40M", "*", "0", "0", "A".repeat(40), "I".repeat(40)) + "\n";
  }

  private static Set<String> dedup(boolean merged, String... reads) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n");
    for (String r : reads) {
      sam.append(r);
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    RMDupper rmdup = new RMDupper(new ByteArrayInputStream(sam.toString().getBytes(StandardCharsets.US_ASCII)), out, merged, false);
    rmdup.readSAMFile();
    rmdup.finish();
    return new HashSet<>(Utils.getReadNamesFromSAM(new ByteArrayInputStream(out.toByteArray())));
  }

  @Test
  public void unprefixedCandidateFailsWithClearMessage() throws IOException {
    try {
      dedup(false, read("M_a", 0, 100), read("SRR123.7", 0, 100), read("M_b", 0, 500));
      fail("expected an error for the unprefixed read");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("'SRR123.7'"));
      assertTrue(e.getMessage(), e.getMessage().contains("-m/--merged"));
    }
  }

  @Test
  public void unprefixedFirstReadFailsWithClearMessage() throws IOException {
    try {
      dedup(false, read("SRR123.1", 0, 100), read("M_b", 0, 500));
      fail("expected an error for the unprefixed read");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("'SRR123.1'"));
    }
  }

  @Test
  public void mergedModeAcceptsAnyName() throws IOException {
    assertEquals(Set.of("SRR123.1"), dedup(true, read("SRR123.1", 0, 100), read("SRR123.2", 0, 100)));
  }

  @Test
  public void unmappedReadsNeedNoPrefix() throws IOException {
    assertEquals(Set.of("M_a", "SRR123.9"), dedup(false, read("M_a", 0, 100), read("SRR123.9", 4, 0)));
  }
}

package test.java;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/** The cluster factor is mapped reads before deduplication / after it (issue #20). */
public class ClusterFactorTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private Locale saved;

  @Before
  public void useDecimalPoint() {
    saved = Locale.getDefault();
    Locale.setDefault(Locale.US);
  }

  @After
  public void restoreLocale() {
    Locale.setDefault(saved);
  }

  /** copies[i] identical merged reads of molecule i; returns the JSON metrics. */
  private JsonObject metrics(int... copies) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n");
    int read = 0;
    for (int m = 0; m < copies.length; m++) {
      for (int c = 0; c < copies[m]; c++) {
        sam.append(String.join("\t", "M_read" + read++, "0", "chr1", String.valueOf(100 + 100 * m), "60",
            "40M", "*", "0", "0", "ACGT".repeat(10), "I".repeat(40))).append('\n');
      }
    }
    File input = tmp.newFile("cluster.sam");
    Files.write(input.toPath(), sam.toString().getBytes(StandardCharsets.US_ASCII));
    File out = tmp.newFolder("out");
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", out.getPath(), "-m"});
    try (Reader r = Files.newBufferedReader(new File(out, "cluster.dedup.json").toPath(), StandardCharsets.UTF_8)) {
      return new JsonParser().parse(r).getAsJsonObject().getAsJsonObject("metrics");
    }
  }

  @Test
  public void hundredCopiesOfOneMolecule() throws IOException {
    JsonObject m = metrics(100);
    assertEquals(99, m.get("total_removed").getAsInt());
    assertEquals("0.99", m.get("dup_rate").getAsString());
    assertEquals("100", m.get("clusterfactor").getAsString());
  }

  @Test
  public void mixedDuplication() throws IOException {
    JsonObject m = metrics(1, 2, 3, 6); // 12 reads, 4 molecules
    assertEquals(8, m.get("total_removed").getAsInt());
    assertEquals("3", m.get("clusterfactor").getAsString());
  }

  @Test
  public void noDuplicates() throws IOException {
    JsonObject m = metrics(1, 1, 1);
    assertEquals("1", m.get("clusterfactor").getAsString());
  }
}

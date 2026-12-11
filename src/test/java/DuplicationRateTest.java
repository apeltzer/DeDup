package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/**
 * The duplication rate is removed reads / mapped reads: unmapped reads, which cannot be deduplicated,
 * do not dilute it (issue #10).
 */
public class DuplicationRateTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  @Test
  public void unmappedReadsDoNotCountInTheRate() throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:100000\n");
    // four copies of one molecule: three are removed
    for (int i = 0; i < 4; i++) {
      sam.append(String.join("\t", "M_copy" + i, "0", "chr1", "100", "60", "40M", "*", "0", "0",
          "ACGT".repeat(10), "I".repeat(40))).append('\n');
    }
    // six unmapped reads
    for (int i = 0; i < 6; i++) {
      sam.append(String.join("\t", "M_unmapped" + i, "4", "*", "0", "0", "*", "*", "0", "0",
          "ACGT".repeat(10), "I".repeat(40))).append('\n');
    }
    File input = tmp.newFile("rate.sam");
    Files.write(input.toPath(), sam.toString().getBytes(StandardCharsets.US_ASCII));
    File out = tmp.newFolder("out");
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", out.getPath()});

    List<String> log = Files.readAllLines(new File(out, "rate.log").toPath(), StandardCharsets.UTF_8);
    assertTrue(log.toString(), log.contains("Total reads: 10"));
    assertTrue(log.toString(), log.contains("Mapped reads: 4"));
    assertTrue(log.toString(), log.contains("Total removed: 3"));
    // 3 / 4, not 3 / 10
    assertTrue(log.toString(), log.contains("Duplication Rate: 0.75"));

    try (Reader r = Files.newBufferedReader(new File(out, "rate.dedup.json").toPath(), StandardCharsets.UTF_8)) {
      JsonObject metrics = new JsonParser().parse(r).getAsJsonObject().getAsJsonObject("metrics");
      assertEquals(10, metrics.get("total_reads").getAsInt());
      assertEquals(4, metrics.get("mapped_reads").getAsInt());
      assertEquals("0.75", metrics.get("dup_rate").getAsString());
    }
  }
}

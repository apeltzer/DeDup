package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/** Inputs without mapped reads, such as blanks, report a duplication rate of 0, not NaN (issue #28). */
public class NoMappedReadsTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private static final String HEADER = "@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:chr1\tLN:1000\n";

  private List<String> logOf(String name, String sam) throws IOException {
    File input = tmp.newFile(name + ".sam");
    Files.write(input.toPath(), sam.getBytes(StandardCharsets.US_ASCII));
    File out = tmp.newFolder(name);
    RMDupper.main(new String[] {"-i", input.getPath(), "-o", out.getPath()});
    return Files.readAllLines(new File(out, name + ".log").toPath(), StandardCharsets.UTF_8);
  }

  @Test
  public void onlyUnmappedReads() throws IOException {
    List<String> log = logOf("unmapped", HEADER
        + "M_u1\t4\t*\t0\t0\t*\t*\t0\t0\tACGTACGTAC\tIIIIIIIIII\n"
        + "M_u2\t4\t*\t0\t0\t*\t*\t0\t0\tACGTACGTAC\tIIIIIIIIII\n");
    assertTrue(log.toString(), log.contains("Mapped reads: 0"));
    assertEquals("Duplication Rate: 0", log.get(log.size() - 1));
  }

  @Test
  public void noReadsAtAll() throws IOException {
    List<String> log = logOf("empty", HEADER);
    assertEquals("Duplication Rate: 0", log.get(log.size() - 1));
  }
}

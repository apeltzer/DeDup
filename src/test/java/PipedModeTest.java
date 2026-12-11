package test.java;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/**
 * Piped mode (no -i) reads from stdin and writes SAM to stdout. It runs in a separate JVM,
 * as a user would run it, so that the end of the output is only seen if it is flushed (issue #41).
 */
public class PipedModeTest {

  private static byte[] runPiped(InputStream stdin) throws IOException, InterruptedException {
    String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
    ProcessBuilder pb = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "main.java.RMDupper");
    pb.redirectError(ProcessBuilder.Redirect.DISCARD);
    Process p = pb.start();
    try (OutputStream in = p.getOutputStream()) {
      stdin.transferTo(in);
    }
    byte[] stdout = p.getInputStream().readAllBytes();
    assertEquals("exit status", 0, p.waitFor());
    return stdout;
  }

  @Test
  public void pipedOutputContainsAllKeptReads() throws Exception {
    byte[] sam = runPiped(getClass().getResourceAsStream("/stack_test.bam"));
    Set<String> observed = new HashSet<>(Utils.getReadNamesFromSAM(new ByteArrayInputStream(sam)));
    assertEquals(Data.RMDupperTest__stack_expectedReadNames, observed);
  }
}

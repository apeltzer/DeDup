package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Errors end with a one-line message and a non-zero exit status (issue #27). */
public class ExitStatusTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private int status;
  private String stderr;

  /** Runs DeDup in a child JVM, as a user or pipeline would. */
  private void dedup(String... args) throws IOException, InterruptedException {
    String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
    List<String> cmd = new ArrayList<>(Arrays.asList(java, "-cp", System.getProperty("java.class.path"), "main.java.RMDupper"));
    cmd.addAll(Arrays.asList(args));
    ProcessBuilder pb = new ProcessBuilder(cmd);
    pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
    pb.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));
    Process p = pb.start();
    stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    status = p.waitFor();
  }

  private File bam() throws IOException {
    File f = tmp.newFile("stack_test.bam");
    try (InputStream in = getClass().getResourceAsStream("/stack_test.bam")) {
      Files.copy(in, f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    return f;
  }

  @Test
  public void unknownOptionFails() throws Exception {
    dedup("--bogus");
    assertEquals(stderr, 1, status);
    assertTrue(stderr, stderr.contains("Unrecognized option: --bogus"));
  }

  @Test
  public void inputWithoutOutputFolderFails() throws Exception {
    dedup("-i", bam().getPath());
    assertEquals(stderr, 1, status);
    assertTrue(stderr, stderr.contains("The output folder has to be specified"));
  }

  @Test
  public void missingInputFailsWithOneLineMessage() throws Exception {
    dedup("-i", new File(tmp.getRoot(), "missing.bam").getPath(), "-o", tmp.newFolder("out").getPath());
    assertEquals(stderr, 1, status);
    assertTrue(stderr, stderr.contains("DeDup: error: "));
    assertFalse("no stack trace: " + stderr, stderr.contains("\tat "));
  }

  @Test
  public void successAndInformationalOptionsExitZero() throws Exception {
    dedup("-i", bam().getPath(), "-o", tmp.newFolder("ok").getPath());
    assertEquals(stderr, 0, status);
    dedup("-v");
    assertEquals(stderr, 0, status);
    dedup("-h");
    assertEquals(stderr, 0, status);
  }
}

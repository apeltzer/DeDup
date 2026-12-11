package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/** A missing output folder is created; an output path that is a file is an error (issue #12). */
public class OutputFolderTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private File bam() throws IOException {
    File f = tmp.newFile("stack_test.bam");
    try (InputStream in = getClass().getResourceAsStream("/stack_test.bam")) {
      Files.copy(in, f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    return f;
  }

  @Test
  public void missingOutputFolderIsCreated() throws IOException {
    File out = new File(tmp.getRoot(), "results/dedup");
    RMDupper.main(new String[] {"-i", bam().getPath(), "-o", out.getPath()});
    for (String name : new String[] {"stack_test_rmdup.bam", "stack_test.log", "stack_test.hist", "stack_test.dedup.json"}) {
      assertTrue(name, new File(out, name).isFile());
    }
  }

  @Test
  public void outputPathThatIsAFileFails() throws Exception {
    File notAFolder = tmp.newFile("not-a-folder");
    String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
    ProcessBuilder pb = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "main.java.RMDupper",
        "-i", bam().getPath(), "-o", notAFolder.getPath());
    pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
    Process p = pb.start();
    String stderr = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(stderr, 1, p.waitFor());
    assertTrue(stderr, stderr.contains("exists and is not a folder"));
  }
}

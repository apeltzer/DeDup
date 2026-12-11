package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.util.HashSet;
import java.util.Set;

import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SamReader;
import htsjdk.samtools.SamReaderFactory;
import htsjdk.samtools.ValidationStringency;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/** CRAM input with a reference FASTA, and CRAM output for CRAM input (issue #8). */
public class CramTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private File resource(String name) throws URISyntaxException {
    return new File(getClass().getResource(name).toURI());
  }

  private static Set<String> names(File alignments, File reference) throws IOException {
    Set<String> result = new HashSet<>();
    SamReaderFactory factory = SamReaderFactory.make().validationStringency(ValidationStringency.LENIENT);
    try (SamReader reader = (reference == null ? factory : factory.referenceSequence(reference.toPath())).open(alignments)) {
      for (SAMRecord r : reader) {
        result.add(r.getReadName());
      }
    }
    return result;
  }

  @Test
  public void cramInputGivesTheSameReadsAsCramOutput() throws Exception {
    File reference = resource("/ParatyphiC.fasta");
    File cramOut = tmp.newFolder("cram");
    RMDupper.main(new String[] {"-i", resource("/stack_test.cram").getPath(), "-o", cramOut.getPath(), "-r", reference.getPath()});
    File bamOut = tmp.newFolder("bam");
    RMDupper.main(new String[] {"-i", resource("/stack_test.bam").getPath(), "-o", bamOut.getPath()});

    File cram = new File(cramOut, "stack_test_rmdup.cram");
    assertTrue("CRAM output written", cram.isFile());
    assertFalse("no BAM output for CRAM input", new File(cramOut, "stack_test_rmdup.bam").exists());
    Set<String> fromCram = names(cram, reference);
    assertEquals(names(new File(bamOut, "stack_test_rmdup.bam"), null), fromCram);
    assertEquals(Data.RMDupperTest__stack_expectedReadNames, fromCram);
    assertTrue("log written", new File(cramOut, "stack_test.log").isFile());
  }

  @Test
  public void cramInputWithoutReferenceIsRefused() throws Exception {
    File out = new File(tmp.newFolder("out"), "x_rmdup.cram");
    try {
      new RMDupper(resource("/stack_test.cram"), out, false, false, null);
      fail("expected an error without a reference");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("--reference"));
    }
  }

  @Test
  public void cramThreeOneExplainsHowToConvert() {
    // only the CRAM file definition is looked at: "CRAM", major 3, minor 1
    byte[] cram31 = {'C', 'R', 'A', 'M', 3, 1, 0, 0, 0, 0};
    try {
      new RMDupper(new ByteArrayInputStream(cram31), new ByteArrayOutputStream(), false, false, null);
      fail("expected CRAM 3.1 to be refused");
    } catch (IllegalArgumentException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("CRAM 3.1 is not supported"));
      assertTrue(e.getMessage(), e.getMessage().contains("version=3.0"));
    }
  }

  @Test
  public void pipedCramInput() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (InputStream in = new FileInputStream(resource("/stack_test.cram"))) {
      RMDupper rmdup = new RMDupper(in, out, false, false, resource("/ParatyphiC.fasta"));
      rmdup.readSAMFile();
      rmdup.finish();
    }
    Set<String> observed = new HashSet<>(Utils.getReadNamesFromSAM(new ByteArrayInputStream(out.toByteArray())));
    assertEquals(Data.RMDupperTest__stack_expectedReadNames, observed);
  }
}

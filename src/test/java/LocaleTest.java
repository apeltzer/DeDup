package test.java;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import main.java.RMDupper;

/** Rates in the log and JSON use a decimal point whatever the default locale is (issue #46). */
public class LocaleTest {

  private static final String NUMBER = "[0-9]+(\\.[0-9]+)?";

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  private Locale saved;

  @Before
  public void useGermanLocale() {
    saved = Locale.getDefault();
    Locale.setDefault(Locale.GERMANY);
  }

  @After
  public void restoreLocale() {
    Locale.setDefault(saved);
  }

  @Test
  public void ratesUseADecimalPoint() throws IOException {
    File bam = tmp.newFile("stack_test.bam");
    try (InputStream in = getClass().getResourceAsStream("/stack_test.bam")) {
      Files.copy(in, bam.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    File out = tmp.newFolder("out");
    RMDupper.main(new String[] {"-i", bam.getPath(), "-o", out.getPath()});

    List<String> log = Files.readAllLines(new File(out, "stack_test.log").toPath(), StandardCharsets.UTF_8);
    String rate = log.stream().filter(l -> l.startsWith("Duplication Rate: ")).findFirst().get().substring(18);
    assertTrue(rate, rate.matches(NUMBER) && rate.contains("."));

    try (Reader r = Files.newBufferedReader(new File(out, "stack_test.dedup.json").toPath(), StandardCharsets.UTF_8)) {
      JsonObject metrics = new JsonParser().parse(r).getAsJsonObject().getAsJsonObject("metrics");
      String dupRate = metrics.get("dup_rate").getAsString();
      String clusterFactor = metrics.get("clusterfactor").getAsString();
      assertTrue(dupRate, dupRate.matches(NUMBER) && dupRate.contains("."));
      assertTrue(clusterFactor, clusterFactor.matches(NUMBER));
    }
  }
}

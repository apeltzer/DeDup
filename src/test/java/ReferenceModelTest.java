package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import htsjdk.samtools.SAMRecord;
import htsjdk.samtools.SamInputResource;
import htsjdk.samtools.SamReader;
import htsjdk.samtools.SamReaderFactory;
import htsjdk.samtools.ValidationStringency;
import org.junit.Test;

import main.java.RMDupper;

/**
 * Compares DeDup with a brute-force model of its rules on many small random inputs with dense
 * collisions (few positions, lengths and qualities), so that every rule and tie is exercised:
 *
 * - merged reads (all reads with -m) with the same start, end and strand: the best is kept;
 * - an unmerged read is removed if a merged read has the same end on its 5' side and is at least as long;
 * - other unmerged reads with the same 5' end and strand: the best is kept;
 * - best means the highest sum of base qualities, then the smallest read name;
 * - unmapped reads, and secondary and supplementary alignments, are kept as they are.
 */
public class ReferenceModelTest {

  private static final class Read {
    String name;
    int contig;          // -1: unmapped
    int start;
    int length;
    int flag;
    int quality;         // the same Phred quality on every base

    int end() { return start + length - 1; }
    boolean reverse() { return (flag & 16) != 0; }
    boolean merged(boolean allMerged) { return allMerged || name.startsWith("M_"); }
    boolean deduplicated() { return contig >= 0 && (flag & (4 | 256 | 2048)) == 0; }
    int score() { return (quality + 33) * length; }

    String sam() {
      if (contig < 0) {
        return String.join("\t", name, "4", "*", "0", "0", "*", "*", "0", "0", "ACGT", "IIII");
      }
      return String.join("\t", name, String.valueOf(flag), "c" + contig, String.valueOf(start), "37",
          length + "M", "*", "0", "0", "A".repeat(length), String.valueOf((char) (quality + 33)).repeat(length));
    }
  }

  private static final Comparator<Read> BEST_FIRST =
      Comparator.comparingInt(Read::score).reversed().thenComparing(r -> r.name);

  private static void keepBest(Map<List<Integer>, List<Read>> groups, Set<String> kept) {
    for (List<Read> group : groups.values()) {
      group.sort(BEST_FIRST);
      kept.add(group.get(0).name);
    }
  }

  /** The names DeDup should keep, by brute force. */
  static Set<String> model(List<Read> reads, boolean allMerged) {
    Set<String> kept = new HashSet<>();
    List<Read> merged = new ArrayList<>();
    List<Read> unmerged = new ArrayList<>();
    for (Read r : reads) {
      if (!r.deduplicated()) {
        kept.add(r.name);
      } else if (r.merged(allMerged)) {
        merged.add(r);
      } else {
        unmerged.add(r);
      }
    }
    Map<List<Integer>, List<Read>> mergedGroups = new HashMap<>();
    for (Read m : merged) {
      mergedGroups.computeIfAbsent(List.of(m.contig, m.start, m.end(), m.reverse() ? 1 : 0), k -> new ArrayList<>()).add(m);
    }
    keepBest(mergedGroups, kept);
    Map<List<Integer>, List<Read>> unmergedGroups = new HashMap<>();
    for (Read u : unmerged) {
      boolean covered = false;
      for (Read m : merged) {
        covered |= m.contig == u.contig && (u.reverse()
            ? m.end() == u.end() && m.start <= u.start
            : m.start == u.start && m.end() >= u.end());
      }
      if (!covered) {
        int fivePrime = u.reverse() ? u.end() : u.start;
        unmergedGroups.computeIfAbsent(List.of(u.contig, fivePrime, u.reverse() ? 1 : 0), k -> new ArrayList<>()).add(u);
      }
    }
    keepBest(unmergedGroups, kept);
    return kept;
  }

  private static List<Read> randomCase(Random random, boolean allMerged) {
    List<Read> reads = new ArrayList<>();
    int id = 0;
    int contigs = 1 + random.nextInt(2);
    for (int contig = 0; contig < contigs; contig++) {
      List<Read> onContig = new ArrayList<>();
      int n = 1 + random.nextInt(40);
      for (int i = 0; i < n; i++) {
        Read r = new Read();
        r.contig = contig;
        r.start = 100 + random.nextInt(13);
        r.length = new int[] {4, 5, 6, 8, 10}[random.nextInt(5)];
        r.flag = random.nextBoolean() ? 16 : 0;
        if (random.nextInt(20) == 0) {
          r.flag |= new int[] {256, 512, 2048}[random.nextInt(3)];
        }
        r.quality = new int[] {30, 31, 35, 40}[random.nextInt(4)];
        r.name = (allMerged ? "read" : "MMMFR".charAt(random.nextInt(5)) + "_") + (id++);
        onContig.add(r);
      }
      onContig.sort(Comparator.comparingInt(r -> r.start));
      reads.addAll(onContig);
    }
    if (random.nextInt(5) == 0) {
      Read u = new Read();
      u.name = (allMerged ? "read" : "M_") + "unmapped" + (id++);
      u.contig = -1;
      u.flag = 4;
      reads.add(u);
    }
    return reads;
  }

  /** Runs DeDup; returns the kept names and checks that the mapped reads come out coordinate-sorted. */
  private static Set<String> dedup(List<Read> reads, boolean allMerged) throws IOException {
    StringBuilder sam = new StringBuilder("@HD\tVN:1.6\tSO:coordinate\n@SQ\tSN:c0\tLN:1000\n@SQ\tSN:c1\tLN:1000\n");
    for (Read r : reads) {
      sam.append(r.sam()).append('\n');
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    RMDupper rmdup = new RMDupper(new ByteArrayInputStream(sam.toString().getBytes(StandardCharsets.US_ASCII)), out, allMerged, false);
    rmdup.readSAMFile();
    rmdup.finish();

    Set<String> kept = new HashSet<>();
    SamReader reader = SamReaderFactory.make().validationStringency(ValidationStringency.LENIENT)
        .open(SamInputResource.of(new ByteArrayInputStream(out.toByteArray())));
    int lastContig = -1;
    int lastStart = 0;
    for (SAMRecord r : reader) {
      assertTrue("read " + r.getReadName() + " is kept twice", kept.add(r.getReadName()));
      if (r.getReferenceIndex() >= 0) {
        boolean ordered = r.getReferenceIndex() > lastContig
            || (r.getReferenceIndex() == lastContig && r.getAlignmentStart() >= lastStart);
        assertTrue("output is not sorted at " + r.getReadName(), ordered);
        lastContig = r.getReferenceIndex();
        lastStart = r.getAlignmentStart();
      }
    }
    reader.close();
    return kept;
  }

  private static void compareWithModel(boolean allMerged, long seed) throws IOException {
    Random random = new Random(seed);
    for (int i = 0; i < 3000; i++) {
      List<Read> reads = randomCase(random, allMerged);
      Set<String> expected = model(reads, allMerged);
      Set<String> actual = dedup(reads, allMerged);
      if (!expected.equals(actual)) {
        StringBuilder input = new StringBuilder();
        for (Read r : reads) {
          input.append("\n  ").append(r.sam());
        }
        assertEquals("case " + i + " (-m: " + allMerged + "), input:" + input, expected, actual);
      }
    }
  }

  @Test
  public void prefixedReadsMatchTheModel() throws IOException {
    compareWithModel(false, 19);
  }

  @Test
  public void allReadsAsMergedMatchTheModel() throws IOException {
    compareWithModel(true, 18);
  }
}

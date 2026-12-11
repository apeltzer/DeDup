package main.java;

import org.apache.commons.lang3.tuple.ImmutableTriple;
import htsjdk.samtools.SAMRecord;
import java.util.Comparator;

public class SAMRecordPositionAndQualityComparator implements Comparator<SAMRecord> {
       @Override
       public int compare(SAMRecord a, SAMRecord b) {
           // alignment start ascending, then quality descending, then read name (deterministic tie-break)
           int c = Integer.compare(a.getAlignmentStart(), b.getAlignmentStart());
           if (c != 0) return c;
           c = Integer.compare(QualityScore.of(b), QualityScore.of(a));
           if (c != 0) return c;
           return a.getReadName().compareTo(b.getReadName());
       }
       /**
        * Sums up the quality score of a given quality string in FastQ/SAM format
        *
        * @param s
        * @return the quality score of a string S
        */
       public static int getQualityScore(String s) {
           int result = 0;
           for (Character c : s.toCharArray()) {
               result += (int) c;
           }
           return result;
       }
}

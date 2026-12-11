package main.java;

import org.apache.commons.lang3.tuple.ImmutableTriple;
import htsjdk.samtools.SAMRecord;
import java.util.Comparator;

public class SAMRecordQualityComparatorPreferMerged implements Comparator<SAMRecord> {
       @Override
       public int compare(SAMRecord a, SAMRecord b) {
           // used reversed(): the "largest" record is kept. Quality first, then merged reads, then smallest name.
           int c = Integer.compare(QualityScore.of(a), QualityScore.of(b));
           if (c != 0) return c;
           c = Boolean.compare(a.getReadName().startsWith("M_"), b.getReadName().startsWith("M_"));
           if (c != 0) return c;
           return b.getReadName().compareTo(a.getReadName());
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

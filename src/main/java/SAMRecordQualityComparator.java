package main.java;

import org.apache.commons.lang3.tuple.ImmutableTriple;
import htsjdk.samtools.SAMRecord;
import java.util.Comparator;

public class SAMRecordQualityComparator implements Comparator<SAMRecord> {
       @Override
       public int compare(SAMRecord a, SAMRecord b) {
           // used reversed(): the "largest" record is kept. Ties -> lexicographically smallest name wins.
           int c = Integer.compare(QualityScore.of(a), QualityScore.of(b));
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

package test.java;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

import htsjdk.samtools.SAMRecord;

import java.util.HashSet;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;
import java.util.stream.Collectors;

import main.java.RMDupper;
import main.java.datastructure.DupStats;
import main.java.datastructure.OccurenceCounterMerged;

public class RMDupperTest extends AbstractTest {

  public void setUp () throws IOException {
        in = getClass().getResourceAsStream("/queueOrOutput_test_trigger_checkForDuplication_only_f.bam");
        allReadsAsMerged = Boolean.FALSE;
        unsorted = Boolean.FALSE;
        universalSetup();
        inputSAMoutputSAMrecordBufferSetup();
  }

  @Test
  public void   queueOrOutput_nextAlignmentStartBeyondFirstEndTriggersCheckForDuplication_pre () throws IOException {
      DupStats dupStats = new DupStats();
      OccurenceCounterMerged occurenceCounterMerged = new OccurenceCounterMerged();
      Iterator it = inputSam.iterator();
      for (int i = 0; i < 3; i++) {
          SAMRecord curr = (SAMRecord) it.next();
          RMDupper.queueOrOutput (dupStats, occurenceCounterMerged, outputSam, allReadsAsMerged, recordBuffer, curr);
      }
      while (recordBuffer.size() > 0) {
        outputSam.addAlignment(recordBuffer.poll().record);
      }
      inputSam.close();
      outputSam.close();
      copier.start();
      Set<String> observedReadNames = Utils.getReadNamesFromSAM(inFromResult).stream().collect(Collectors.toSet());
      assertEquals(Data.RMDupperTest__queueOrOutput_nextAlignmentStartBeyondFirstEndTriggersCheckForDuplication_pre_expectedReadNames, observedReadNames);
  }

  @Test
  public void   queueOrOutput_nextAlignmentStartBeyondFirstEndTriggersCheckForDuplication_post () throws IOException {
      DupStats dupStats = new DupStats();
      OccurenceCounterMerged occurenceCounterMerged = new OccurenceCounterMerged();
      Iterator it = inputSam.iterator();
      while (it.hasNext()) {
          SAMRecord curr = (SAMRecord) it.next();
          RMDupper.queueOrOutput (dupStats, occurenceCounterMerged, outputSam, allReadsAsMerged, recordBuffer, curr);
      }
      while (recordBuffer.size() > 0) {
        outputSam.addAlignment(recordBuffer.poll().record);
      }
      inputSam.close();
      outputSam.close();
      copier.start();
      Set<String> observedReadNames = Utils.getReadNamesFromSAM(inFromResult).stream().collect(Collectors.toSet());
      assertEquals(Data.RMDupperTest__queueOrOutput_nextAlignmentStartBeyondFirstEndTriggersCheckForDuplication_post_expectedReadNames, observedReadNames);
  }
}

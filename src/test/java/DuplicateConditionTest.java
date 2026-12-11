package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.EnumSet;

import org.junit.Test;

import main.java.DL;
import main.java.RMDupper;

/** The bit-mask condition tests must agree with the EnumSet logic tables for every input (issue #23). */
public class DuplicateConditionTest {

  @Test
  public void bitMasksMatchTheLogicTableForAllFlagCombinations () {
    DL[] all = DL.values();
    assertTrue("flags must fit into an int", all.length < 31);
    int matches = 0;
    for (int bits = 0; bits < (1 << all.length); bits++) {
      EnumSet<DL> flags = EnumSet.noneOf(DL.class);
      for (DL d : all) {
        if ((bits & (1 << d.ordinal())) != 0) { flags.add(d); }
      }
      assertEquals(bits, RMDupper.toFlags(flags));
      boolean sameMolecule = RMDupper.isSameMoleculeCondition(flags);
      assertEquals("flags " + flags, sameMolecule, RMDupper.isSameMoleculeCondition(bits));
      boolean covers = RMDupper.isCoverCondition(flags);
      assertEquals("flags " + flags, covers, RMDupper.isCoverCondition(bits));
      if (sameMolecule) { matches++; }
      if (covers) { matches++; }
    }
    assertTrue("some combinations must be duplicates", matches > 0);
  }
}

package test.java;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.EnumSet;

import org.junit.Test;

import main.java.DL;
import main.java.RMDupper;

/** The bit-mask duplicate test must agree with the EnumSet logic table for every input (issue #23). */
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
      boolean expected = RMDupper.isDuplicateCondition(flags);
      assertEquals("flags " + flags, expected, RMDupper.isDuplicateCondition(bits));
      if (expected) { matches++; }
    }
    assertTrue("some combinations must be duplicates", matches > 0);
  }
}

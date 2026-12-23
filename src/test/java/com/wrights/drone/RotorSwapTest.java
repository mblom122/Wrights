package com.wrights.drone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RotorSwapTest {
    @Test
    void fittingAccountsForEveryRotorAcrossAllPartialSets() {
        for (int current = 1; current <= WrightTier.APEX; current++) {
            for (int target = 1; target <= WrightTier.APEX; target++) {
                for (int count = 0; count <= Loadout.ROTORS; count++) {
                    var before = new Loadout(1, 1, 1, WrightTier.APEX).withRotors(current, count);
                    if (before.full(PartSlot.ROTOR, target)) {
                        assertEquals(Loadout.ROTORS, count);
                        assertEquals(current, target);
                        continue;
                    }
                    int supplied = before.needFor(PartSlot.ROTOR, target);
                    int returned = before.backFor(PartSlot.ROTOR, target);
                    var after = before.fit(PartSlot.ROTOR, target);
                    assertEquals(target, after.rotor());
                    assertEquals(count + supplied, after.rotors() + returned);
                    assertEquals(target == current ? 0 : count, returned);
                    assertEquals(after.rotors() == Loadout.ROTORS, after.complete());
                }
            }
        }
    }
}

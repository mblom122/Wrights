package com.wrights.drone;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AssemblyTextTest {
    private static final int[] ALL = {4, 1, 1, 1};

    private static AssemblyText.Reason reason(int target, int[] have, boolean researched, String full) {
        return AssemblyText.reason(target, true, have, ALL, researched, full);
    }

    @Test
    void missingTextNamesPartAndCount() {
        assertEquals(new AssemblyText.Reason(AssemblyText.NEED_MORE, 2, PartSlot.ROTOR), reason(2, new int[] {2, 1, 1, 1}, true, null));
        assertEquals(new AssemblyText.Reason(AssemblyText.NEED, 4, PartSlot.ROTOR), reason(2, new int[] {0, 1, 1, 1}, true, null));
        assertEquals(new AssemblyText.Reason(AssemblyText.NEED, 1, PartSlot.CORE), reason(2, new int[] {4, 1, 0, 1}, true, null));
    }

    @Test
    void otherReasons() {
        assertNull(reason(2, ALL, true, null));
        assertNull(reason(3, new int[] {64, 1, 1, 1}, true, null));
        assertEquals(AssemblyText.EMPTY, AssemblyText.reason(0, false, new int[4], new int[4], true, null).key());
        assertEquals(AssemblyText.BEST, AssemblyText.reason(0, true, new int[4], new int[4], true, null).key());
        assertEquals(AssemblyText.ADVANCED, reason(4, ALL, true, null).key());
        assertEquals(AssemblyText.RESEARCH, reason(2, ALL, false, null).key());
        assertEquals(AssemblyText.ROOM_PARTS, reason(2, ALL, true, AssemblyText.ROOM_PARTS).key());
    }
}

package com.wrights.logistics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaitReasonTest {
    private static final long SOON = WaitReason.SHORT_WAIT;
    private static final long LATE = WaitReason.LONG_WAIT;

    @Test
    void nothingIsSaidBeforeTheWorkHasWaitedAShortWhile() {
        assertNull(WaitReason.pick(false, false, 0, true, false, false, false, false, false, 0L));
        assertNull(WaitReason.pick(false, false, 0, true, false, false, false, false, false, SOON - 1L));
        assertEquals(WaitReason.NO_PORT, WaitReason.pick(false, false, 0, true, false, false, false, false, false, SOON));
    }

    @Test
    void theMostBasicCauseIsNamedFirst() {
        // Everything is wrong at once: one thing after the other is put right.
        assertEquals(WaitReason.NO_PORT, WaitReason.pick(false, false, 0, true, false, false, false, false, false, LATE));
        assertEquals(WaitReason.NOT_JOINED, WaitReason.pick(false, true, 0, false, false, false, false, false, false, LATE));
        assertEquals(WaitReason.NO_WRIGHTS, WaitReason.pick(true, false, 0, true, false, false, false, false, false, LATE));
        assertEquals(WaitReason.NOT_ALLOWED, WaitReason.pick(true, true, 2, false, false, false, false, false, false, LATE));
        assertEquals(WaitReason.NO_POWER, WaitReason.pick(true, false, 2, true, false, false, false, false, false, LATE));
        assertEquals(WaitReason.BLOCKED, WaitReason.pick(true, false, 2, true, true, false, false, false, false, LATE));
        assertEquals(WaitReason.NO_ROOM, WaitReason.pick(true, false, 2, true, true, true, false, false, false, LATE));
        assertEquals(WaitReason.NO_STOCK, WaitReason.pick(true, false, 2, true, true, true, false, true, false, LATE));
        assertEquals(WaitReason.BUSY, WaitReason.pick(true, false, 2, true, true, true, true, false, false, LATE));
        assertNull(WaitReason.pick(true, false, 2, true, true, true, true, false, true, LATE));
    }

    @Test
    void aBusyCrewIsToldOfOnlyAfterALongWaitAndIsNoWarning() {
        assertNull(WaitReason.pick(true, false, 1, true, true, true, true, false, false, SOON));
        assertNull(WaitReason.pick(true, false, 1, true, true, true, true, true, false, LATE - 1L));
        assertEquals(WaitReason.BUSY, WaitReason.pick(true, false, 1, true, true, true, true, true, false, LATE));
        assertTrue(!WaitReason.BUSY.warns());
        for (WaitReason reason : WaitReason.values()) {
            assertEquals(reason != WaitReason.BUSY && reason != WaitReason.PAUSED, reason.warns(), reason.toString());
            assertEquals(reason == WaitReason.NO_ROOM || reason == WaitReason.NO_STOCK || reason == WaitReason.NOT_LOADED || reason == WaitReason.SAME_BLOCK
                    || reason == WaitReason.NO_SIDE, reason.namesItem(), reason.toString());
            assertEquals(reason == WaitReason.COMES_BACK || reason == WaitReason.REFUSED, reason.namesTime(), reason.toString());
            assertEquals(reason, WaitReason.byOrdinal(reason.ordinal()));
            assertEquals("menu.wrights.wait_" + reason.id(), reason.key());
        }
        assertNull(WaitReason.byOrdinal(-1));
        assertNull(WaitReason.byOrdinal(WaitReason.values().length));
    }
}

package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class NameLinesTest {
    @Test
    void aLongNameIsSplitBetweenWordsNearItsMiddle() {
        assertArrayEquals(new String[] {"The fastest", "wright here"}, HoloDraw.halves("The fastest wright here"));
        assertArrayEquals(new String[] {"Annabelle", "the Great"}, HoloDraw.halves("Annabelle the Great"));
    }

    @Test
    void aNameWithoutAGoodSpaceIsSplitInTheMiddle() {
        assertArrayEquals(new String[] {"ABCDEFGHIJKL", "MNOPQRSTUVWX"}, HoloDraw.halves("ABCDEFGHIJKLMNOPQRSTUVWX"));
        assertArrayEquals(new String[] {"A BCDEFGHIJK", "LMNOPQRSTUVW"}, HoloDraw.halves("A BCDEFGHIJKLMNOPQRSTUVW"));
    }
}

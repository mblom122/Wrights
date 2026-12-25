package com.wrights.power;

import java.util.Locale;

/** How the large numbers of a Crystal Generator are written so that they fit its window: 400,000 in full, 20,000,000 as 20M. */
public final class CrystalText {
    private CrystalText() {
    }

    /** In full below a million; from there in millions (M) or thousands of millions (G), with no more than two decimals. */
    public static String compact(long value) {
        if (value < 1_000_000L) {
            return String.format(Locale.ROOT, "%,d", Math.max(0L, value));
        }
        boolean giga = value >= 1_000_000_000L;
        // Rounded down, so a buffer that is not full never reads as full.
        long hundredths = value / (giga ? 10_000_000L : 10_000L);
        String number = hundredths % 100 == 0 ? Long.toString(hundredths / 100)
                : hundredths % 10 == 0 ? String.format(Locale.ROOT, "%d.%d", hundredths / 100, hundredths % 100 / 10)
                : String.format(Locale.ROOT, "%d.%02d", hundredths / 100, hundredths % 100);
        return number + (giga ? "G" : "M");
    }

    /** Minutes and seconds, as 1:45. */
    public static String time(int seconds) {
        seconds = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}

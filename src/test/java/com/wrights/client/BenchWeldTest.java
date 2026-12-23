package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class BenchWeldTest {
    private static final float LASTS = 0.5F;

    private static int alive(float time) {
        int n = 0;
        for (int i = 0; i < BenchWeld.SPARKS; i++) {
            n += BenchWeld.spark(i, BenchWeld.SPARKS, time, LASTS) == null ? 0 : 1;
        }
        return n;
    }

    @Test
    void sparksComeOnlyFromTheSoldering() {
        assertEquals(0, alive(-0.1F));
        assertEquals(BenchWeld.SPARKS, alive(BenchWeld.LIFE + 0.05F));
        assertTrue(alive(LASTS + 0.1F) > 0, "The last ones fall on");
        assertEquals(0, alive(LASTS + BenchWeld.LIFE + 0.01F));
    }

    @Test
    void sparksAreSmallWarmAndStayNear() {
        for (int t = 0; t < 200; t++) {
            for (int i = 0; i < BenchWeld.SPARKS; i++) {
                var spark = BenchWeld.spark(i, BenchWeld.SPARKS, t / 200F, 1F);
                if (spark == null) {
                    continue;
                }
                int red = spark.color() >> 16 & 255;
                int green = spark.color() >> 8 & 255;
                int blue = spark.color() & 255;
                assertTrue(red >= green && green > blue, "Not warm");
                assertTrue(spark.size() <= 0.012F * 16F && spark.offset().length() < 8F);
            }
        }
    }

    @Test
    void glowFlickersBetweenHalfAndFull() {
        float min = 1F;
        float max = 0F;
        for (int i = 0; i < 500; i++) {
            float now = BenchWeld.flicker(i / 50F);
            min = Math.min(min, now);
            max = Math.max(max, now);
        }
        assertTrue(min >= 0.5F && min < 0.6F && max <= 1F && max > 0.9F);
    }
}

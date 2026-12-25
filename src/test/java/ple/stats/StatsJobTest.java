package ple.stats;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StatsJobTest {
    private static final double EPSILON = 1e-3;

    @Test
    public void expectedCountMatchesUniformUndirectedModelForSizeOne() {
        // G = 1000 parties, k = 1 (m = 8), N_all = 16000, N(A) = N(B) = 1000
        assertEquals(500.0, StatsJob.expectedCount(1000L, 1000L, 16000L, 8L, false), EPSILON);
        assertEquals(250.0, StatsJob.expectedCount(1000L, 1000L, 16000L, 8L, true), EPSILON);
    }

    @Test
    public void expectedCountMatchesUniformUndirectedModelForFullDeck() {
        // G = 1000 parties, k = 8 (m = 1), N_all = 2000, N(A) = N(B) = 1000
        assertEquals(500.0, StatsJob.expectedCount(1000L, 1000L, 2000L, 1L, false), EPSILON);
        assertEquals(250.0, StatsJob.expectedCount(1000L, 1000L, 2000L, 1L, true), EPSILON);
    }

    @Test
    public void expectedCountMatchesUniformUndirectedModelForSizeTwo() {
        // G = 1000 parties, k = 2 (m = 28), N_all = 56000, N(A) = N(B) = 1000
        assertEquals(500.0, StatsJob.expectedCount(1000L, 1000L, 56000L, 28L, false), EPSILON);
        assertEquals(250.0, StatsJob.expectedCount(1000L, 1000L, 56000L, 28L, true), EPSILON);
    }

    @Test
    public void expectedCountMatchesOneMillionSampleRows() {
        long nAll = 15_753_984L;
        // 00;00 (countU=countV=233624)
        assertEquals(13858.126, StatsJob.expectedCount(233_624L, 233_624L, nAll, 8L, true), EPSILON);
        // 00;01 (countU=233624, countV=94010)
        assertEquals(11152.984, StatsJob.expectedCount(233_624L, 94_010L, nAll, 8L, false), EPSILON);
    }
}

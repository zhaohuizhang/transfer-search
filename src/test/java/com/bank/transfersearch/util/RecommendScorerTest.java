package com.bank.transfersearch.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecommendScorerTest {

    private static final long DAY_MILLIS = 86_400_000L;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    void scoreDecaysWithTime() {
        double recent = RecommendScorer.score(NOW, 0, NOW, 1.0, 0.35, 7.0);
        double old = RecommendScorer.score(NOW - 30 * DAY_MILLIS, 0, NOW, 1.0, 0.35, 7.0);

        assertEquals(1.0, recent, 1e-9);
        assertTrue(old < recent);
        assertTrue(old < 0.05);
    }

    @Test
    void scoreGrowsWithFrequency() {
        double low = RecommendScorer.score(null, 1, NOW, 1.0, 0.35, 7.0);
        double high = RecommendScorer.score(null, 10, NOW, 1.0, 0.35, 7.0);

        assertTrue(high > low);
        assertTrue(low > 0);
    }

    @Test
    void scoreIsZeroWithoutSignals() {
        assertEquals(0.0, RecommendScorer.score(null, 0, NOW, 1.0, 0.35, 7.0), 1e-9);
    }

    @Test
    void reasonPrefersRecentTransfer() {
        assertEquals(RecommendScorer.REASON_RECENT,
                RecommendScorer.reason(NOW - 2 * DAY_MILLIS, 10, NOW));
    }

    @Test
    void reasonFallsBackToFrequency() {
        assertEquals("近30天转账5次",
                RecommendScorer.reason(NOW - 20 * DAY_MILLIS, 5, NOW));
    }

    @Test
    void reasonFallsBackToKnownContact() {
        assertEquals(RecommendScorer.REASON_KNOWN,
                RecommendScorer.reason(NOW - 20 * DAY_MILLIS, 1, NOW));
    }

    @Test
    void reasonFallsBackToNewContact() {
        assertEquals(RecommendScorer.REASON_NEW, RecommendScorer.reason(null, 0, NOW));
    }
}

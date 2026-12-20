package com.kongye.floatball;

import java.util.Map;

/** UsageStats is a fallback for per-app ball visibility, never a source for ad clicks. */
final class AppModeUsage {
    private static final long LOOKBACK_MS = 10_000;
    private static final long OVERLAP_MS = 750;
    private boolean configured;
    private long lastQuery;

    void configure(Map<String, ?> preferences) {
        reset();
        configured = false;
        for (var entry : preferences.entrySet()) {
            if (entry.getKey().startsWith("app_mode_")
                    && ("disabled".equals(entry.getValue()) || "hidden".equals(entry.getValue()))) {
                configured = true;
                break;
            }
        }
    }

    void reset() { lastQuery = 0; }

    boolean needsFallback(boolean interactive, boolean locked, boolean accessibilityReady) {
        boolean needed = configured && interactive && !locked && !accessibilityReady;
        if (!needed) reset();
        return needed;
    }

    long queryStart(long now) {
        // Retain a short overlap for delayed events. Account for wall-clock changes and long gaps.
        long start = Math.max(0, now - LOOKBACK_MS);
        if (lastQuery > 0 && lastQuery <= now) start = Math.max(start, lastQuery - OVERLAP_MS);
        lastQuery = now;
        return start;
    }
}

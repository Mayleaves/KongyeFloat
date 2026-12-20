package com.kongye.floatball;

/** Allows an initial system bind, but does not describe a lost connection as pending forever. */
final class AccessibilityConnectionWait {
    private static final long BIND_GRACE_MS = 8_000;
    private long waitingSince = -1;
    private boolean wasConnected;

    boolean disconnected(boolean connected, long now) {
        if (connected) {
            wasConnected = true;
            waitingSince = -1;
            return false;
        }
        if (wasConnected) return true;
        if (waitingSince < 0) waitingSince = now;
        return remaining(now) == 0;
    }

    long remaining(long now) {
        if (waitingSince < 0 || wasConnected) return 0;
        return Math.max(0, BIND_GRACE_MS - (now - waitingSince));
    }

    void reset() {
        waitingSince = -1;
        wasConnected = false;
    }
}

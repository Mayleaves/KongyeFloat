package com.kongye.floatball;

/** Allows an initial system bind, but does not describe a lost connection as pending forever. */
final class AccessibilityConnectionWait {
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
        return now - waitingSince >= 8000;
    }

    void reset() {
        waitingSince = -1;
        wasConnected = false;
    }
}

package com.kongye.floatball;

/** A delivered accessibility click need not mean the app has consumed it yet. */
final class AdSkipAttempts {
    private String target;
    private int count;
    private long last;

    boolean attempted() { return count > 0; }

    boolean allows(String identity, long now) {
        return count < 2 && (count == 0 || target.equals(identity) && now - last >= 900);
    }

    boolean matches(String identity) { return count == 0 || target.equals(identity); }

    boolean exhausted() { return count >= 2; }

    void record(String identity, long now) {
        target = identity;
        last = now;
        count++;
    }

    void reset() { target = null; count = 0; last = 0; }
}

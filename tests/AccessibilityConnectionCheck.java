package com.kongye.floatball;

public class AccessibilityConnectionCheck {
    public static void main(String[] args) {
        AccessibilityConnectionWait wait = new AccessibilityConnectionWait();
        check(!wait.disconnected(false, 0), "new authorization has time to bind");
        check(wait.remaining(0)==8000, "single grace deadline");
        check(!wait.disconnected(false, 7999), "no premature disconnected state");
        check(wait.remaining(7999)==1, "new events must not reset the deadline");
        check(wait.disconnected(false, 8000), "stalled connection stops waiting");
        check(!wait.disconnected(true, 8100), "late connection recovers");
        check(wait.remaining(8100)==0, "no timer while connected");
        check(wait.disconnected(false, 8200), "loss after connection is immediate");
        check(!wait.disconnected(true, 8300), "reconnection clears interruption");
        wait.reset();
        check(wait.remaining(8301)==0, "no timer when disabled");
        check(!wait.disconnected(false, 9000), "turning off then on starts a fresh wait");
        check(!wait.disconnected(false, 16999), "fresh wait retains its full grace period");
        check(wait.disconnected(false, 17000), "fresh wait also expires");
        System.out.println("Accessibility connection transitions passed");
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }
}

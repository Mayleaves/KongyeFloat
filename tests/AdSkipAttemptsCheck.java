package com.kongye.floatball;

public class AdSkipAttemptsCheck {
    public static void main(String[] args) {
        AdSkipAttempts attempts = new AdSkipAttempts();
        String skip = AdSkipPolicy.identity("跳过 5 秒", null, "ad_skip");
        check(attempts.allows(skip, 0), "first click");
        attempts.record(skip, 0);
        check(attempts.attempted(), "accepted clicks still need disappearance verification");
        check(!attempts.allows(skip, 899), "no rapid double click");
        check(attempts.allows(AdSkipPolicy.identity("跳过 4 秒", null, "ad_skip"), 900), "retry countdown on same control");
        check(!attempts.matches("different") && !attempts.allows("different", 600), "never follow another button");
        attempts.record(skip, 900);
        check(attempts.exhausted() && !attempts.allows(skip, 10000), "only one retry");
        attempts.reset();
        check(!attempts.attempted() && attempts.matches("new") && attempts.allows("new", 10001), "new launch is independent");
        System.out.println("Ad skip retry cooldown, target identity and limit checks passed");
    }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}

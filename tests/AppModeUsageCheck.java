package com.kongye.floatball;

import java.util.Map;

public class AppModeUsageCheck {
    public static void main(String[] args) {
        AppModeUsage policy = new AppModeUsage();
        policy.configure(Map.of("app_skip_example", true, "app_mode_other", "normal"));
        check(!policy.needsFallback(true,false,false), "ad skips and normal mode need no usage query");
        for (String mode : new String[]{"hidden", "disabled"}) {
            policy.configure(Map.of("app_mode_example",mode));
            check(!policy.needsFallback(false,false,false), "screen off");
            check(!policy.needsFallback(true,true,false), "keyguard");
            check(!policy.needsFallback(true,false,true), "accessibility takes precedence");
            check(policy.needsFallback(true,false,false), "fallback while disconnected");
            check(policy.queryStart(50000) == 40000, "initial window");
            check(policy.queryStart(51500) == 49250, "subsequent queries are incremental");
            check(!policy.needsFallback(true,false,true), "reconnection stops fallback");
            check(policy.needsFallback(true,false,false) && policy.queryStart(52000) == 42000, "fresh window on disconnect");
            check(policy.queryStart(20000) == 10000, "backward clock adjustment");
            check(policy.queryStart(90000) == 80000, "bounded after long pause");
        }
        policy.configure(Map.of());
        check(!policy.needsFallback(true,false,false), "removing the last rule disables fallback");
        System.out.println("Ball foreground usage fallback checks passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

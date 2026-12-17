package com.kongye.floatball;

import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

final class AdSkipController {
    private final AssistService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable scan = this::scan;
    private final Runnable resolve = this::resolve;
    private final AdSkipAttempts attempts = new AdSkipAttempts();
    private String foreground = "", hint = "";
    private int probes;
    private int contentWindow = -1;
    private long started;
    private boolean scanning;
    private AccessibilityNodeInfo previous;
    private Rect previousBounds;
    private String previousTarget;
    private int previousSeconds;

    // Debug-only diagnostics, without screen contents, credentials or raw view labels.
    static int debugClicks;
    static String debugPackage = "", debugLabel = "", debugCandidate = "";

    AdSkipController(AssistService service) { this.service = service; }

    private boolean debug() {
        return (service.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private void trace(String reason) {
        if (debug()) Log.d("KongyeAdSkip", foreground + " " + reason);
    }

    void settingsChanged() {
        // A switch change is not an app launch.
        stop();
    }

    void contentChanged(CharSequence source, int windowId) {
        // Some launchers coalesce state changes. Sample once per window, not per animation frame.
        if (source == null || windowId < 0 || windowId == contentWindow
                || service.getPackageName().contentEquals(source) || "com.android.systemui".contentEquals(source)) return;
        contentWindow = windowId;
        foreground(source.toString());
    }

    void scrolled(CharSequence source) {
        if (scanning && source != null && foreground.contentEquals(source)) finish("scroll");
    }

    void foreground(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(foreground) || pkg.equals(hint)
                || !Prefs.of(service).getBoolean("ad_skip_enabled", false)) return;
        // Event metadata can precede the focused application by several frames.
        main.removeCallbacks(resolve);
        hint = pkg;
        probes = 0;
        main.postDelayed(resolve, 100);
    }

    private void resolve() {
        if (!ready()) { screenOff(); return; }
        AccessibilityNodeInfo root = applicationRoot();
        if (root != null) {
            try {
                if (root.getPackageName() != null && hint.contentEquals(root.getPackageName())) {
                    String pkg = hint;
                    stop();
                    foreground = pkg;
                    if (allowed(pkg)) {
                        started = SystemClock.uptimeMillis();
                        scanning = true;
                        trace("start");
                        main.postDelayed(scan, 80);
                    }
                    return;
                }
            } finally { root.recycle(); }
        }
        if (++probes < 6) main.postDelayed(resolve, 200);
        else { trace("unconfirmed-foreground"); hint = ""; }
    }

    void screenOff() { stop(); foreground = ""; contentWindow = -1; }

    private boolean ready() {
        KeyguardManager lock = service.getSystemService(KeyguardManager.class);
        PowerManager power = service.getSystemService(PowerManager.class);
        return AssistService.instance == service && power != null && power.isInteractive()
                && lock != null && !lock.isKeyguardLocked();
    }

    private boolean enabled(String pkg) {
        return Prefs.of(service).getBoolean("ad_skip_enabled", false)
                && Prefs.of(service).getBoolean("app_skip_" + pkg, true);
    }

    private boolean allowed(String pkg) {
        if (!enabled(pkg) || pkg.equals(service.getPackageName()) || pkg.equals("android")
                || pkg.equals("com.android.systemui") || pkg.equals("com.android.settings")
                || pkg.endsWith(".permissioncontroller") || pkg.endsWith(".packageinstaller")
                || pkg.equals("com.miui.securitycenter")) return false;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        var resolved = service.getPackageManager().resolveActivity(home, 0);
        return resolved == null || !pkg.equals(resolved.activityInfo.packageName);
    }

    private boolean inTime() {
        return AdSkipPolicy.within(SystemClock.uptimeMillis(), started);
    }

    private void scan() {
        if (!ready() || !enabled(foreground) || !inTime()) { finish("end"); return; }
        AccessibilityNodeInfo root = applicationRoot();
        try {
            if (!matches(root)) {
                if (previous != null) { finish("lost-window"); return; }
            } else {
                try (AdSkipTree tree = new AdSkipTree(foreground, root)) {
                    tree.inspect(root);
                    if (debug() && tree.target != null) {
                        debugCandidate = foreground + "|" + tree.target.getWindowId() + "|" + tree.bounds().toShortString();
                        trace("candidate " + debugCandidate);
                    }
                    if (tree.rejection != null) {
                        trace(tree.rejection);
                        if (previous != null || tree.target != null || tree.rejection.equals("protected-page")
                                || tree.rejection.equals("input") || tree.rejection.equals("large-tree")
                                || tree.rejection.equals("scroll-or-web")) {
                            finish("unsafe");
                            return;
                        }
                    } else if (tree.target == null) {
                        if (previous != null) { finish("disappeared"); return; }
                    } else if (!observe(tree, root)) return;
                }
            }
        } finally { if (root != null) root.recycle(); }
        long age = SystemClock.uptimeMillis() - started;
        main.postDelayed(scan, previous != null ? 220 : age < 2000 ? 300 : 650);
    }

    private boolean sameNode(AdSkipTree tree) {
        return previous.equals(tree.target) && previous.getWindowId() == tree.target.getWindowId()
                && previousTarget.equals(tree.identity())
                && tree.seconds() <= previousSeconds;
    }

    private boolean observe(AdSkipTree tree, AccessibilityNodeInfo root) {
        // Cached bounds can lag behind the system bar animation. Each observation must be fresh.
        String cached = tree.identity();
        if (!tree.target.refresh() || tree.rejectTarget() != null || !cached.equals(tree.identity())) {
            finish("stale-candidate");
            return false;
        }
        if (previous == null) {
            previous = AccessibilityNodeInfo.obtain(tree.target);
            previousBounds = tree.bounds();
            previousTarget = tree.identity();
            previousSeconds = tree.seconds();
            return true;
        }
        if (!sameNode(tree)) { finish("changed-target"); return false; }
        previousSeconds = tree.seconds();
        if (!previousBounds.equals(tree.bounds())) {
            if (attempts.attempted()) { finish("moved-after-click"); return false; }
            previousBounds = tree.bounds();
            trace("settling");
            return true;
        }
        if (!attempts.allows(previousTarget, SystemClock.uptimeMillis())) return true;

        AccessibilityNodeInfo live = applicationRoot();
        try {
            if (!matches(live) || !root.equals(live) || !tree.target.refresh()
                    || tree.rejectTarget() != null || !sameNode(tree)
                    || !enabled(foreground)
                    || !ready() || !inTime()) {
                finish("failed-recheck");
                return false;
            }
            previousSeconds = tree.seconds();
            if (!previousBounds.equals(tree.bounds())) {
                if (attempts.attempted()) { finish("moved-after-click"); return false; }
                previousBounds = tree.bounds();
                trace("settling-at-recheck");
                return true;
            }
            if (attempts.attempted() && previousSeconds <= 1) { finish("near-expiry"); return false; }
            attempts.record(previousTarget, SystemClock.uptimeMillis());
            boolean sent = tree.target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (debug()) {
                trace("ACTION_CLICK accepted=" + sent);
                if (sent) { debugClicks++; debugPackage = foreground; debugLabel = "skip"; }
            }
            if (attempts.exhausted() || previousSeconds <= 1) { finish("attempt-limit"); return false; }
            return true;
        } finally { if (live != null) live.recycle(); }
    }

    private boolean matches(AccessibilityNodeInfo root) {
        return root != null && root.getPackageName() != null && foreground.contentEquals(root.getPackageName());
    }

    private AccessibilityNodeInfo applicationRoot() {
        var windows = service.getWindows();
        try {
            AccessibilityWindowInfo focused = null;
            for (var window : windows) {
                if (!window.isFocused() && !window.isActive()) continue;
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || !window.isFocused() || !window.isActive() || focused != null) return null;
                focused = window;
            }
            if (focused == null) return null;
            AccessibilityNodeInfo root = focused.getRoot();
            if (root == null) return null;
            Rect box = new Rect();
            root.getBoundsInScreen(box);
            var display = service.getResources().getDisplayMetrics();
            if (root.getWindowId() == focused.getId() && root.isVisibleToUser()
                    && box.width() >= display.widthPixels * .9f && box.height() >= display.heightPixels * .8f) return root;
            root.recycle();
            return null;
        } finally { for (var window : windows) window.recycle(); }
    }

    private void finish(String reason) {
        scanning = false;
        trace(reason);
        main.removeCallbacks(scan);
        if (previous != null) previous.recycle();
        previous = null;
        attempts.reset();
    }

    void stop() {
        main.removeCallbacks(resolve);
        hint = "";
        finish("stop");
    }
}

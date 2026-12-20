package com.kongye.floatball;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;

/** One bounded snapshot. A partial tree cannot establish that a candidate is unique. */
final class AdSkipTree implements AutoCloseable {
    private static final int MAX_NODES = 320;
    private final String pkg;
    private final int windowId;
    private final Rect screen = new Rect();
    private boolean marker;
    private boolean scrollContainer;
    private int labels;
    AccessibilityNodeInfo target;
    String rejection;
    static final String PENDING_EVIDENCE = "pending-evidence";

    AdSkipTree(String pkg, AccessibilityNodeInfo root) {
        this.pkg = pkg;
        windowId = root.getWindowId();
        root.getBoundsInScreen(screen);
    }

    void inspect(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(root));
        int requested = 1;
        long deadline = SystemClock.uptimeMillis() + 55;
        try {
            while (!queue.isEmpty() && rejection == null) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (SystemClock.uptimeMillis() > deadline) { rejection = "slow-tree"; break; }
                    if (!node.isVisibleToUser()) continue;
                    if (node.isPassword() || node.isEditable()) { rejection = "input"; break; }
                    CharSequence text = node.getText(), desc = node.getContentDescription();
                    if (AdSkipPolicy.blocked(text) || AdSkipPolicy.blocked(desc)) {
                        rejection = "protected-page";
                        break;
                    }
                    boolean web = node.getClassName() != null
                            && node.getClassName().toString().endsWith("WebView");
                    if (web || node.isScrollable()) {
                        scrollContainer = !web;
                        rejection = "scroll-or-web";
                        break;
                    }
                    if (belongs(node)) {
                        marker |= !node.isClickable() && node.getChildCount() == 0
                                && (AdSkipPolicy.marker(text) || AdSkipPolicy.marker(desc));
                        if (AdSkipPolicy.seconds(text) != -2 || AdSkipPolicy.seconds(desc) != -2) {
                            if (++labels > 1) { rejection = "multiple-labels"; break; }
                            target = AccessibilityNodeInfo.obtain(node);
                        }
                    }
                    int children = node.getChildCount();
                    if (children > MAX_NODES - requested) { rejection = "large-tree"; break; }
                    requested += children;
                    for (int i = 0; i < children; i++) {
                        if (SystemClock.uptimeMillis() > deadline) { rejection = "slow-tree"; break; }
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child == null) { rejection = "incomplete"; break; }
                        queue.add(child);
                    }
                } finally { node.recycle(); }
            }
        } finally {
            while (!queue.isEmpty()) queue.removeFirst().recycle();
        }
        if (rejection == null && target != null) rejection = rejectTarget();
    }

    boolean rejectedFeed() { return scrollContainer; }

    // inspect() stops at a scroll container. Veto an existing skip label anywhere
    // else in that tree, even if its action or description conflicts. Never click
    // search results: only a later complete inspection can supply a target.
    static boolean noSkipOnFeed(AccessibilityNodeInfo root) {
        long deadline = SystemClock.uptimeMillis() + 55;
        try {
            for (String label : new String[]{"跳过", "skip"}) {
                var matches = root.findAccessibilityNodeInfosByText(label);
                if (matches == null) return false;
                for (var match : matches) match.recycle();
                if (!matches.isEmpty() || SystemClock.uptimeMillis() > deadline) return false;
            }
            return true;
        } catch (IllegalStateException | SecurityException unavailable) {
            return false;
        }
    }

    boolean hasAdMarker() { return marker; }

    private boolean belongs(AccessibilityNodeInfo node) {
        return node.getWindowId() == windowId && node.getPackageName() != null
                && pkg.contentEquals(node.getPackageName());
    }

    String rejectTarget() {
        if (!belongs(target) || !target.isVisibleToUser() || !target.isEnabled()
                || target.isPassword() || target.isEditable()) return "inactive";
        if (!target.isClickable() || target.getChildCount() != 0 || target.isScrollable()
                || target.isCheckable() || target.isLongClickable()) return "not-independent";
        boolean click = false;
        for (var action : target.getActionList()) {
            if (action.getId() != AccessibilityNodeInfo.ACTION_CLICK) continue;
            CharSequence label = action.getLabel();
            if (label != null && label.length() > 0 && AdSkipPolicy.seconds(label) == -2) return "action-conflict";
            click = true;
        }
        if (!click) return "no-click-action";
        Rect box = bounds();
        if (!AdSkipPolicy.corner(box.left - screen.left, box.top - screen.top,
                box.right - screen.left, box.bottom - screen.top, screen.width(), screen.height())) return "geometry";
        var evidence = AdSkipPolicy.evidence(target.getText(), target.getContentDescription(),
                target.getViewIdResourceName(), marker);
        if (evidence == AdSkipPolicy.Evidence.CONFLICT) return "conflicting-label";
        return evidence == AdSkipPolicy.Evidence.PENDING ? PENDING_EVIDENCE : null;
    }

    Rect bounds() {
        Rect box = new Rect();
        target.getBoundsInScreen(box);
        return box;
    }

    String identity() {
        return target.getClassName() + "|" + AdSkipPolicy.identity(target.getText(),
                target.getContentDescription(), target.getViewIdResourceName());
    }

    int seconds() {
        return Math.max(AdSkipPolicy.seconds(target.getText()), AdSkipPolicy.seconds(target.getContentDescription()));
    }

    @Override public void close() {
        if (target != null) target.recycle();
    }
}

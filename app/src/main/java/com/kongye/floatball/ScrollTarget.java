package com.kongye.floatball;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;

/** Locate the initial gesture area. A browser can rebuild its nodes as its toolbars move. */
final class ScrollTarget {
    private ScrollTarget() {}

    static int windowId(AssistService service) {
        if (service == null) return -1;
        try {
            int id = -1;
            for (AccessibilityWindowInfo window : service.getWindows()) {
                try {
                    if (window.isFocused() && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION)
                        id = window.getId();
                } finally {
                    window.recycle();
                }
            }
            return id;
        } catch (RuntimeException unavailable) {
            return -1;
        }
    }

    static Rect find(AssistService service, int windowId, CaptureBounds display) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return null;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        Rect best = null;
        Rect webView = null;
        long bestArea = 0;
        try {
            if (root.getWindowId() != windowId) return null;
            int remaining = 256;
            while (!queue.isEmpty() && remaining-- > 0) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    // WebView can expose just its visible host with scrollable=false,
                    // even while its renderer has several screens of content.
                    boolean web = "android.webkit.WebView".equals(String.valueOf(node.getClassName()));
                    if ((node.isScrollable() || web) && node.isVisibleToUser()) {
                        Rect rect = new Rect();
                        node.getBoundsInScreen(rect);
                        if (rect.intersect(0, 0, display.width(), display.height())
                                && rect.width() >= display.width() / 2 && rect.height() >= display.height() / 3) {
                            var actions = node.getActionList();
                            boolean down = actions.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
                            boolean up = actions.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
                            boolean horizontal = actions.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT)
                                    || actions.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT);
                            long area = (long) rect.width() * rect.height();
                            if (web && (webView == null || area > (long) webView.width() * webView.height()))
                                webView = rect;
                            if (node.isScrollable() && (up || down || !horizontal) && area > bestArea) {
                                bestArea = area;
                                best = rect;
                            }
                            if (bestArea >= (long) display.width() * display.height() / 2) break;
                        }
                    }
                    int children = Math.min(node.getChildCount(), remaining - queue.size());
                    for (int i = 0; i < children; i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) queue.add(child);
                    }
                } finally {
                    node.recycle();
                }
            }
        } finally {
            while (!queue.isEmpty()) queue.removeFirst().recycle();
        }
        return best != null ? best : webView;
    }
}

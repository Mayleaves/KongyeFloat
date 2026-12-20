package com.kongye.floatball;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import java.io.File;

/** Main thread, detached controls only. No file access, actual recording or injected device gestures. */
final class TouchAccessibilityChecks {
    private int passed;

    static int run(Context c) throws Exception {
        TouchAccessibilityChecks checks = new TouchAccessibilityChecks();
        checks.handle(c);
        checks.playback(c);
        return checks.passed;
    }

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }

    private static void send(View view, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        try { view.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }

    private void handle(Context c) {
        float[] result = new float[2];
        OverlayDragHandle handle = new OverlayDragHandle(c, CropGeometry.TOP, 8) {
            @Override boolean begin() { return true; }
            @Override void move(float dx, float dy) { result[0] = dy; }
            @Override void end(boolean cancelled) { result[1] = cancelled ? -1 : 1; }
        };
        check(!handle.isClickable(), "drag target should not advertise a tap");
        check(!handle.performAccessibilityAction(AccessibilityAction.ACTION_SCROLL_LEFT.getId(), null), "wrong axis");
        check(handle.performAccessibilityAction(AccessibilityAction.ACTION_SCROLL_UP.getId(), null), "up action");
        check(result[0] == -Ui.dp(c,8) && result[1] == 1, "keyboard step");
        send(handle, MotionEvent.ACTION_DOWN, 0, 15);
        send(handle, MotionEvent.ACTION_MOVE, 0, 44);
        check(!handle.performAccessibilityAction(AccessibilityAction.ACTION_SCROLL_DOWN.getId(), null), "active drag");
        send(handle, MotionEvent.ACTION_CANCEL, 0, 45);
        check(result[1] == -1, "cancelled drag");
        send(handle, MotionEvent.ACTION_DOWN, 0, 12);
        send(handle, MotionEvent.ACTION_UP, 0, 35);
        check(result[0] == 23 && result[1] == 1, "drag distance");
    }

    private void playback(Context c) throws Exception {
        int[] clicks = {0};
        File unused = new File(c.getCacheDir(), "touch-check.mp4");
        RecordingPlayer small = new RecordingPlayer(c, unused, false, 0, false, () -> clicks[0]++);
        try {
            View surface = (View)V126Checks.get(small, "texture");
            check(surface.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) && clicks[0] == 1,
                    "open via accessibility");
            send(surface, MotionEvent.ACTION_DOWN, 10, 10);
            check(clicks[0] == 1, "do not open on down");
            send(surface, MotionEvent.ACTION_CANCEL, 10, 10);
            check(clicks[0] == 1, "cancel should not open");
            send(surface, MotionEvent.ACTION_DOWN, 10, 10);
            send(surface, MotionEvent.ACTION_MOVE, 250, 10);
            send(surface, MotionEvent.ACTION_UP, 250, 10);
            check(clicks[0] == 1, "pan should not open");
            send(surface, MotionEvent.ACTION_DOWN, 10, 10);
            send(surface, MotionEvent.ACTION_UP, 10, 10);
            check(clicks[0] == 2, "one physical tap");
        } finally { small.release(); }
        RecordingPlayer large = new RecordingPlayer(c, unused, true, 0, false, () -> {});
        try {
            View surface = (View)V126Checks.get(large, "texture");
            check(surface.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) && large.playing(),
                    "accessible play");
            check(surface.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) && !large.playing(),
                    "accessible pause");
            check(surface.performLongClick() && (float)V126Checks.get(large,"zoom") == 2f, "accessible zoom");
            check(surface.performLongClick() && (float)V126Checks.get(large,"zoom") == 1f, "reset zoom");
        } finally { large.release(); }
    }
}

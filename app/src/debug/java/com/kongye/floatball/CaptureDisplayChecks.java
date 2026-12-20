package com.kongye.floatball;

import android.content.Context;
import android.view.Display;
import android.view.WindowManager;

/** Main-thread guard tests. No recording, settings changes or display rotation required. */
final class CaptureDisplayChecks {
    private int count;

    static int run(Context context) {
        CaptureDisplayChecks checks = new CaptureDisplayChecks();
        checks.verify(context);
        return checks.count;
    }

    private void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        count++;
    }

    private void verify(Context context) {
        CaptureBounds bounds = CaptureBounds.current(context.getSystemService(WindowManager.class));
        int w = bounds.width(), h = bounds.height(), rotation = bounds.rotation();
        int[] calls = {0};
        Runnable invalid = () -> calls[0]++;
        for (CaptureBounds stale : new CaptureBounds[]{
                new CaptureBounds(w, h, (rotation + 2) % 4),
                new CaptureBounds(h, w, (rotation + 1) % 4),
                new CaptureBounds(w - 1, h, rotation),
                new CaptureBounds(w, h - 1, rotation)}) {
            try (CaptureDisplayWatch watch = CaptureDisplayWatch.start(context, stale, invalid)) {
                check(watch == null, "stale selection accepted " + stale);
            }
        }
        check(calls[0] == 0, "start failure must not call a partly initialized owner");
        try (CaptureDisplayWatch watch = CaptureDisplayWatch.start(context, bounds, invalid)) {
            check(watch != null && watch.valid(), "current display rejected");
            watch.onDisplayAdded(Display.INVALID_DISPLAY);
            watch.onDisplayChanged(Display.INVALID_DISPLAY);
            watch.onDisplayRemoved(Display.INVALID_DISPLAY);
            check(watch.valid() && calls[0] == 0, "unrelated display invalidated selection");
            watch.onDisplayChanged(Display.DEFAULT_DISPLAY);
            check(watch.valid() && calls[0] == 0, "fresh metrics invalidated selection");
            watch.onDisplayRemoved(Display.DEFAULT_DISPLAY);
            check(!watch.valid() && calls[0] == 1, "display removal must stop capture");
            watch.onDisplayRemoved(Display.DEFAULT_DISPLAY);
            watch.onDisplayChanged(Display.DEFAULT_DISPLAY);
            check(calls[0] == 1, "duplicate callback");
        }
        CaptureDisplayWatch closed = CaptureDisplayWatch.start(context, bounds, invalid);
        check(closed != null, "cannot start next selection");
        closed.close();
        closed.onDisplayRemoved(Display.DEFAULT_DISPLAY);
        check(!closed.valid() && calls[0] == 1, "event delivered after owner closed");
    }
}

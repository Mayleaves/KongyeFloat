package com.kongye.floatball;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;

/**
 * Main-thread, one-shot guard for a selection on the default display. A half turn
 * can leave both the activity configuration and the projection's dimensions intact.
 */
final class CaptureDisplayWatch implements DisplayManager.DisplayListener, AutoCloseable {
    private final DisplayManager manager;
    private final CaptureBounds expected;
    private Runnable onInvalid;

    private CaptureDisplayWatch(DisplayManager manager, CaptureBounds expected, Runnable onInvalid) {
        this.manager = manager;
        this.expected = expected;
        this.onInvalid = onInvalid;
    }

    CaptureBounds bounds() { return expected; }

    /** Subscribe before checking to cover changes racing with window creation. */
    static CaptureDisplayWatch start(Context context, CaptureBounds expected, Runnable onInvalid) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        if (manager == null) return null;
        CaptureDisplayWatch watch = new CaptureDisplayWatch(manager, expected, onInvalid);
        try {
            manager.registerDisplayListener(watch, new Handler(Looper.getMainLooper()));
        } catch (RuntimeException unavailable) {
            watch.close();
            return null;
        }
        if (watch.valid()) return watch;
        watch.close();
        return null;
    }

    boolean valid() {
        if (onInvalid == null) return false;
        try {
            Display display = manager.getDisplay(Display.DEFAULT_DISPLAY);
            return display != null && display.isValid() && expected.equals(CaptureBounds.current(display));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @Override public void onDisplayAdded(int id) {}

    @Override public void onDisplayChanged(int id) {
        if (id == Display.DEFAULT_DISPLAY && !valid()) invalidate();
    }

    @Override public void onDisplayRemoved(int id) {
        if (id == Display.DEFAULT_DISPLAY) invalidate();
    }

    private void invalidate() {
        Runnable callback = onInvalid;
        if (callback == null) return;
        close();
        callback.run();
    }

    @Override public void close() {
        if (onInvalid == null) return;
        onInvalid = null;
        manager.unregisterDisplayListener(this);
    }
}

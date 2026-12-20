package com.kongye.floatball;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityWindowInfo;

import java.lang.ref.WeakReference;
import java.util.concurrent.ForkJoinPool;

/** Supplements input-method layers omitted by some devices' full-display projection. */
final class RecordingKeyboard implements AutoCloseable {
    // The texture covers only the part of the keyboard inside the recording.
    // x and y give its lower-left corner in the encoder's OpenGL viewport.
    record Frame(Bitmap bitmap, long generation, int x, int y) {}
    private record Window(int id, Rect bounds) {}

    private static final long IDLE_MS = 500, VISIBLE_MS = 200, DISCONNECTED_MS = 1500;
    private static final long CAPTURE_MS = 400, TIMEOUT_MS = 2000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::poll;
    private final Rect crop;
    private final int width, height;
    private boolean paused, closed, pending;
    private long generation, nextRequest, deadline;
    private Window window;
    private WeakReference<AssistService> source;
    private Frame latest;
    // Per-session counts for debug checks. No text, pixel data or package names are logged.
    private int polls, requests, published;

    RecordingKeyboard(RecordingSpec spec) { this(spec, false); }

    RecordingKeyboard(RecordingSpec spec, boolean paused) {
        this.crop = new Rect(spec.crop);
        this.width = spec.width;
        this.height = spec.height;
        this.paused = paused;
        if (!paused && Build.VERSION.SDK_INT >= 34) main.post(poll);
    }

    synchronized void setPaused(boolean value) {
        if (closed || paused == value) return;
        paused = value;
        main.removeCallbacks(poll);
        invalidateWindow();
        if (!paused && Build.VERSION.SDK_INT >= 34) {
            nextRequest = 0;
            main.post(poll);
        }
    }

    private synchronized boolean current(long ticket) {
        return !closed && !paused && generation == ticket;
    }

    // A new window may reuse an older ID, even if the service instance is unchanged.
    private void invalidateWindow() {
        generation++;
        source = null;
        window = null;
        pending = false;
        if (latest != null) latest.bitmap().recycle();
        latest = null;
    }

    private Window findWindow(AssistService service) {
        if (service == null || Build.VERSION.SDK_INT < 34) return null;
        try {
            for (AccessibilityWindowInfo info : service.getWindows()) {
                if (info.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD
                        || info.getDisplayId() != Display.DEFAULT_DISPLAY || info.getId() < 0) continue;
                Rect bounds = new Rect();
                info.getBoundsInScreen(bounds);
                if (!bounds.isEmpty() && Rect.intersects(crop, bounds)) return new Window(info.getId(), bounds);
            }
        } catch (RuntimeException disconnected) {
            // The service can go away between the connection check and the binder call.
        }
        return null;
    }

    private void poll() {
        if (Build.VERSION.SDK_INT < 34) return;
        long before;
        synchronized (this) {
            if (closed || paused) return;
            before = generation;
            polls++;
        }
        AssistService service = AssistService.instance;
        Window found = findWindow(service);
        synchronized (this) {
            if (!current(before)) return;
            if (found == null) {
                if (window != null) invalidateWindow();
                main.postDelayed(poll, service == null ? DISCONNECTED_MS : IDLE_MS);
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (source == null || source.get() != service || !found.equals(window) || (pending && now >= deadline)) {
                invalidateWindow();
                window = found;
                source = new WeakReference<>(service);
            }
            if (!pending && now >= nextRequest) {
                pending = true;
                nextRequest = now + CAPTURE_MS;
                deadline = now + TIMEOUT_MS;
                requests++;
                long ticket = generation;
                try {
                    // Bitmap readback and scaling should not block the UI or encoding thread.
                    service.takeScreenshotOfWindow(found.id(), ForkJoinPool.commonPool(),
                            new AccessibilityService.TakeScreenshotCallback() {
                        @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            Frame frame = null;
                            try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                                if (!current(ticket)) return;
                                Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                                if (hardware != null) {
                                    try { frame = compose(hardware, found.bounds(), ticket); }
                                    finally { hardware.recycle(); }
                                }
                            } catch (RuntimeException | OutOfMemoryError unavailable) {
                                if (frame != null) frame.bitmap().recycle();
                                frame = null;
                            }
                            Frame captured = frame;
                            main.post(() -> publish(ticket, captured));
                        }

                        @Override public void onFailure(int error) {
                            main.post(() -> failed(ticket, error));
                        }
                    });
                } catch (RuntimeException disconnected) {
                    failed(ticket, -1);
                }
            }
            main.postDelayed(poll, VISIBLE_MS);
        }
    }

    private synchronized void failed(long ticket, int error) {
        if (!current(ticket)) return;
        pending = false;
        if (Build.VERSION.SDK_INT >= 34 && error == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return;
        invalidateWindow();
        nextRequest = SystemClock.uptimeMillis() + DISCONNECTED_MS;
    }

    private void publish(long ticket, Frame frame) {
        // A request already submitted to Android cannot be cancelled. Reject stale buffers
        // before decoding and again here after the asynchronous copy has completed.
        AssistService service = AssistService.instance;
        Window found = frame != null && current(ticket) ? findWindow(service) : null;
        synchronized (this) {
            if (current(ticket)) {
                if (frame == null) failed(ticket, -1);
                else if (window != null && window.equals(found) && source.get() == service) {
                    pending = false;
                    if (latest != null) latest.bitmap().recycle();
                    latest = frame;
                    published++;
                    return;
                } else invalidateWindow();
            }
            if (frame != null) frame.bitmap().recycle();
        }
    }

    private int scale(int value, int extent, int target) {
        return (int) (((long) value * target + extent / 2L) / extent);
    }

    /** IME buffers may include transparent padding above the visible keyboard. */
    Frame compose(Bitmap input, Rect bounds, long ticket) {
        int left = bounds.left;
        int top = bounds.bottom - input.getHeight();
        Rect pixels = new Rect(left, top, left + input.getWidth(), bounds.bottom);
        if (!pixels.intersect(bounds) || !pixels.intersect(crop)) return null;
        int x = scale(pixels.left - crop.left, crop.width(), width);
        int right = scale(pixels.right - crop.left, crop.width(), width);
        int y = scale(pixels.top - crop.top, crop.height(), height);
        int bottom = scale(pixels.bottom - crop.top, crop.height(), height);
        if (right <= x || bottom <= y || !current(ticket)) return null;
        pixels.offset(-left, -top);
        Bitmap software = input.getConfig() == Bitmap.Config.HARDWARE
                ? input.copy(Bitmap.Config.ARGB_8888, false) : input;
        if (software == null) return null;
        Bitmap output = null;
        try {
            if (!current(ticket)) return null;
            output = Bitmap.createBitmap(right - x, bottom - y, Bitmap.Config.ARGB_8888);
            new Canvas(output).drawBitmap(software, pixels, new Rect(0, 0, right - x, bottom - y),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            Frame frame = new Frame(output, ticket, x, height - bottom);
            output = null;
            return frame;
        } finally {
            if (output != null) output.recycle();
            if (software != input) software.recycle();
        }
    }

    synchronized Frame take() {
        Frame frame = latest;
        latest = null;
        return frame;
    }

    synchronized boolean visible(long uploadedGeneration) {
        return current(uploadedGeneration) && window != null && AssistService.instance != null
                && source.get() == AssistService.instance;
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(poll);
        invalidateWindow();
    }
}

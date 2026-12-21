package com.kongye.floatball;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;

/** One full-screen capture session. All transitions run on main, bitmap work on the capture queue. */
final class AutoCaptureController {
    private final Context context;
    private final WindowManager windows;
    private final CaptureBounds display;
    private final int windowId;
    private final Bitmap original;
    private final ExecutorService worker;
    private final BiConsumer<Bitmap, String> finished;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finish("滚动或截图超时，已停止");
    private View control;
    private CaptureDisplayWatch watch;
    private Rect firstTarget;
    private ScrollDocument document;
    private boolean done, cancelled, lastSwipeStill;
    private boolean dragging, inFlight, settle, confirming;
    private int rowsAtStart;
    private long keepControlUntil;
    private int swipes, focusRetries;

    AutoCaptureController(Context context, CaptureBounds display, int windowId, Bitmap original,
                          ExecutorService worker, BiConsumer<Bitmap, String> finished) {
        this.context = context;
        this.windows = OverlayWindows.get(context);
        this.display = display;
        this.windowId = windowId;
        this.original = original;
        this.worker = worker;
        this.finished = finished;
    }

    void start() {
        watch = CaptureDisplayWatch.start(context, display, () -> finish("屏幕方向已改变，已停止滚动"));
        if (watch == null) { finish("屏幕尺寸已改变，请重新截图"); return; }
        // Let the previous focusable preview detach before looking for the underlying app.
        main.postDelayed(this::locate, 300);
    }

    private int dp(int value) { return Ui.dp(context, value); }

    // An injected swipe can move outside the button or cancel the tap before UP.
    // Dispatch the same click as accessibility and keyboard activation, once on DOWN.
    private static void clickOnPress(View button) {
        button.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) view.performClick();
            return true;
        });
    }

    private void showControl() {
        LinearLayout bar = Ui.row(context);
        Ui.softShadow(bar);
        Ui.pad(bar, 14, 5, 5, 5);
        TextView progress = Ui.text(context, "正在滚动截图", 13, Ui.INK, true);
        progress.setSingleLine();
        bar.addView(progress);
        View stop = Ui.action(context, "stop", "停止", "停止滚动截图", () -> finish(null));
        clickOnPress(stop);
        Ui.pad(stop, 10, 0, 12, 0);
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(-2, dp(42));
        button.leftMargin = dp(12);
        bar.addView(stop, button);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(8);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            params.setFitInsetsTypes(0);
            params.y += context.getSystemService(WindowManager.class).getCurrentWindowMetrics().getWindowInsets()
                    .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
        }
        params.setTitle("空叶滚动截图");
        windows.addView(bar, params);
        control = bar;
    }

    private boolean samePage() {
        if (done) return false;
        if (watch == null || !watch.valid()) { finish("屏幕尺寸已改变，已停止滚动"); return false; }
        if (AssistService.instance == null) { finish("无障碍服务已断开"); return false; }
        if (windowId < 0 || ScrollTarget.windowId(AssistService.instance) != windowId) {
            finish("页面已变化，请重新截图");
            return false;
        }
        return true;
    }

    private void locate() {
        // Accessibility can still report the retired preview as focused for a notification interval.
        if (!done && windowId >= 0 && AssistService.instance != null
                && ScrollTarget.windowId(AssistService.instance) < 0 && focusRetries++ < 6) {
            main.postDelayed(this::locate, 150);
            return;
        }
        if (!samePage()) return;
        try {
            firstTarget = ScrollTarget.find(AssistService.instance, windowId, display);
            if (firstTarget == null) { finish("未找到可向下滚动的区域"); return; }
            showControl();
            main.postDelayed(this::begin, 150);
        } catch (RuntimeException unavailable) {
            finish("当前页面无法继续滚动");
        }
    }

    private void begin() {
        if (!samePage()) return;
        Rect body = display.map(firstTarget, original.getWidth(), original.getHeight());
        int[] pos = new int[2];
        control.getLocationOnScreen(pos);
        int bottom = pos[1] + control.getHeight() + dp(12);
        int below = (int) Math.ceil((double) bottom * original.getHeight() / display.height());
        if (control.getHeight() == 0 || body == null || below > body.top + body.height() / 3) {
            finish("滚动区域太小，请调整页面后重试");
            return;
        }
        document = new ScrollDocument(original, body, below);
        scroll();
    }

    private void scroll() {
        if (!samePage()) return;
        if (swipes >= 40) { finish("已达到滚动次数上限"); return; }
        swipes++;
        rowsAtStart = document.addedRows();
        dragging = true;
        settle = false;
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, 8000);
        new ScrollDrag(AssistService.instance, firstTarget, this::advance, this::endDrag).start();
    }

    private boolean advance(boolean sample) {
        if (settle || !samePage()) return false;
        // Never queue up screenshots. Brake if a slow capture would exhaust the overlap.
        if (sample) {
            // On a confirmation drag, compare only after the edge has sprung back.
            if (confirming || inFlight) { settle = true; return false; }
            capture(false, false);
        }
        return !done;
    }

    private void endDrag(ScrollDrag.Outcome outcome) {
        dragging = false;
        if (done) return;
        if (outcome == ScrollDrag.Outcome.REJECTED) {
            finish("无法继续滚动，已保留截图");
        } else if (outcome == ScrollDrag.Outcome.CANCELLED) {
            // A physical touch may cancel our drag before DOWN reaches the stop button.
            keepControlUntil = android.os.SystemClock.uptimeMillis() + 250;
            finish(null);
        } else if (inFlight) {
            // The callback will collect the resting frame once the queue is free.
            settle = true;
        } else if (settle) {
            waitForRest();
        } else {
            // Hand off immediately. Do not wait for the page to become stationary.
            lastSwipeStill = false;
            scroll();
        }
    }

    private void waitForRest() {
        // A deeply stretched list can still be springing back 500 ms after UP.
        // This delay is only used after braking, never between normal frames.
        main.postDelayed(() -> capture(true, false), 740);
    }

    private void capture(boolean resting, boolean retry) {
        if (!samePage()) return;
        inFlight = true;
        try {
            // Copy the hardware buffer off main so the next stroke can start on time.
            AssistService.instance.captureBitmap(java.util.concurrent.ForkJoinPool.commonPool(),
                    (frame, error) -> main.post(() -> compare(frame, error, resting, retry)));
        } catch (RuntimeException unavailable) {
            finish("截图暂不可用，已停止滚动");
        }
    }

    private void compare(Bitmap frame, String error, boolean resting, boolean retry) {
        if (!samePage()) { if (frame != null) frame.recycle(); return; }
        if (frame == null) { finish(error); return; }
        worker.execute(() -> {
            try {
                ScrollDocument.Result result = document.append(frame, resting);
                main.post(() -> onFrame(result, resting, retry));
            } catch (RuntimeException | OutOfMemoryError failure) {
                main.post(() -> finish("无法继续拼接，已停止滚动"));
            }
        });
    }

    private void onFrame(ScrollDocument.Result result, boolean resting, boolean retry) {
        if (done) return;
        inFlight = false;
        switch (result) {
            case ADDED -> {
                if (!resting && document.slowed()) settle = true;
            }
            case STILL -> settle = true;
            case NO_MATCH -> {
                if (!resting) settle = true;
                else {
                    if (retry) finish("画面无法对齐，已停止滚动");
                    else main.postDelayed(() -> capture(true, true), 500);
                    return;
                }
            }
            case RESIZED -> { finish("屏幕尺寸已改变，已停止滚动"); return; }
            case LIMIT -> { finish("已达到长图尺寸上限"); return; }
        }
        if (resting) {
            // Compare the net displacement after any edge bounce. Only two
            // separate drags without progress confirm the bottom.
            int rows = document.addedRows();
            boolean still = rows == rowsAtStart;
            if (still && lastSwipeStill) {
                finish(rows == 0 ? "当前已在页面底部" : "已滚动到底部");
                return;
            }
            lastSwipeStill = still;
            // A correction to the footer is not forward progress. Keep using
            // short checks until the page actually moves forward again.
            confirming = result == ScrollDocument.Result.STILL || document.slowed();
            scroll();
        } else if (!dragging) waitForRest();
    }

    void cancel() {
        cancelled = true;
        removeControl();
        finish(null);
    }

    private void removeControl() {
        if (control != null) {
            try { windows.removeViewImmediate(control); } catch (IllegalArgumentException ignored) {}
            control = null;
        }
    }

    private void finish(String reason) {
        if (done) return;
        done = true;
        // A queued bitmap callback still needs to recycle its frame after cancellation.
        main.removeCallbacks(timeout);
        if (watch != null) watch.close();
        // Queue behind any in-flight comparison. No bitmap is recycled under the worker.
        boolean discard = cancelled;
        worker.execute(() -> {
            Bitmap joined = null;
            String message = reason;
            try {
                if (document != null && !discard) joined = document.render();
            } catch (RuntimeException | OutOfMemoryError failure) {
                message = "长图生成失败，已保留原截图";
            } finally {
                if (document != null) document.release();
            }
            Bitmap result = joined;
            String status = message;
            main.postDelayed(() -> {
                if (cancelled) {
                    original.recycle();
                    if (result != null) result.recycle();
                } else {
                    // Attach the preview before retiring the control. Never expose the
                    // underlying app through a gap while the long bitmap is being rendered.
                    try { finished.accept(result, status); }
                    finally { main.postDelayed(this::removeControl, 80); }
                }
            }, Math.max(0L, keepControlUntil - android.os.SystemClock.uptimeMillis()));
        });
    }
}

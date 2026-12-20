package com.kongye.floatball;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/** Display geometry at selection time. Never reinterpret a stale selection as a whole-screen request. */
record CaptureBounds(int width, int height, int rotation) {
    static CaptureBounds current(WindowManager windows) {
        return current(windows.getDefaultDisplay());
    }

    static CaptureBounds current(Display display) {
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return new CaptureBounds(metrics.widthPixels, metrics.heightPixels, display.getRotation());
    }

    static Rect clip(Rect source, int width, int height, int minimum) {
        if (source == null || source.isEmpty() || width <= 0 || height <= 0) return null;
        Rect safe = new Rect(source);
        if (!safe.intersect(0, 0, width, height) || safe.width() < minimum || safe.height() < minimum) return null;
        return safe;
    }

    Rect map(Rect source, int imageW, int imageH) {
        Rect safe = clip(source, width, height, 1);
        if (safe == null || imageW <= 0 || imageH <= 0) return null;
        // Allow a scaled display image with a pixel of rounding, never a rotated or cropped one.
        if (Math.abs((long) imageW * height - (long) imageH * width) > Math.max(width, height)) return null;
        // Round the edges inward. Multiply in long even when the input came from an untrusted Rect.
        safe.set((int) (((long) safe.left * imageW + width - 1) / width),
                (int) (((long) safe.top * imageH + height - 1) / height),
                (int) ((long) safe.right * imageW / width), (int) ((long) safe.bottom * imageH / height));
        return safe.width() < 32 || safe.height() < 32 ? null : safe;
    }

    /** The caller owns both the source and the returned bitmap, even for an exact full-frame crop. */
    static Bitmap copy(Bitmap source, Rect selection, int maxWidth) {
        Rect safe = clip(selection, source.getWidth(), source.getHeight(), 32);
        if (safe == null) throw new IllegalArgumentException("截图区域已失效，请重新选择");
        Bitmap part = Bitmap.createBitmap(source, safe.left, safe.top, safe.width(), safe.height());
        if (maxWidth > 0 && part.getWidth() > maxWidth) {
            try {
                int h = (int) Math.max(1L, (long) part.getHeight() * maxWidth / part.getWidth());
                return Bitmap.createScaledBitmap(part, maxWidth, h, true);
            } finally {
                if (part != source) part.recycle();
            }
        }
        return part == source ? source.copy(Bitmap.Config.ARGB_8888, false) : part;
    }
}

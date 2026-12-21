package com.kongye.floatball;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import java.util.ArrayList;

/** Used on one serial worker. Keep the original intact until the joined bitmap is ready. */
final class ScrollDocument {
    enum Result { ADDED, STILL, NO_MATCH, RESIZED, LIMIT }
    private static final int COLUMNS = 96;
    private static final int MAX_HEIGHT = 16000;
    private static final long MAX_PIXELS = 16_000_000;
    private final Bitmap first;
    private final Rect body;
    private final int seam, minRow;
    private final ArrayList<Bitmap> strips = new ArrayList<>();
    private Bitmap last;
    private int[] samples;
    private int lastShift, height;

    ScrollDocument(Bitmap first, Rect body, int belowControl) {
        this.first = first;
        this.body = body;
        height = first.getHeight();
        // Take the header only from the original. Every subsequent strip starts below the stop control.
        minRow = Math.max(body.height() / 10, belowControl - body.top);
        seam = body.top + body.height() * 71 / 100;
    }

    private int[] sample(Bitmap frame) {
        int[] result = new int[COLUMNS * body.height()];
        int[] row = new int[body.width()];
        for (int y = 0; y < body.height(); y++) {
            frame.getPixels(row, 0, row.length, body.left, body.top + y, row.length, 1);
            for (int x = 0; x < COLUMNS; x++)
                result[y * COLUMNS + x] = row[row.length / 24 + x * (row.length * 11 / 12) / COLUMNS];
        }
        return result;
    }

    int addedRows() { return height - first.getHeight(); }

    // Samples normally span 10–21% of the viewport. A smaller shift is
    // only a reason to lift and recheck, never evidence of reaching the end.
    boolean slowed() { return lastShift < body.height() / 15; }

    // A bouncing list or returning toolbar can move back after finger-up.
    // Use the same overlap test in reverse, never trim the original image.
    private boolean rebaseTail(int[] next) {
        int back = ScrollOverlap.shift(next, samples, COLUMNS, body.height(), minRow, 1);
        if (back <= 0) return false;
        // Rounding of translated rows during overscroll can differ by a pixel.
        if (back != addedRows() && Math.abs(back - addedRows()) <= 2
                && ScrollOverlap.shift(sample(first), next, COLUMNS, body.height(), minRow, 0) == 0)
            back = addedRows();
        if (back > addedRows()) return false;
        lastShift -= back;
        height -= back;
        while (lastShift <= 0 && !strips.isEmpty()) {
            Bitmap strip = strips.remove(strips.size() - 1);
            lastShift += strip.getHeight();
            strip.recycle();
        }
        return true;
    }

    /** Consumes every frame. A positive match is required to add any new rows. */
    Result append(Bitmap frame, boolean resting) {
        try {
            if (frame.getWidth() != first.getWidth() || frame.getHeight() != first.getHeight())
                return Result.RESIZED;
            if (samples == null) samples = sample(first);
            int[] next = sample(frame);
            int shift = ScrollOverlap.shift(samples, next, COLUMNS, body.height(), minRow,
                    lastShift > 0 ? lastShift : body.height() / 3);
            if (shift == 0 || (shift < 0 && resting && last != null && rebaseTail(next))) {
                // Use the settled footer instead of the transient scrolling frame.
                if (resting && last != null) {
                    last.recycle();
                    last = addedRows() == 0 ? null : frame;
                    samples = next;
                }
                return Result.STILL;
            }
            if (shift < 0 || seam - shift < body.top + minRow) return Result.NO_MATCH;
            if (height + shift > MAX_HEIGHT || (long) (height + shift) * first.getWidth() > MAX_PIXELS)
                return Result.LIMIT;
            if (last != null) {
                strips.add(Bitmap.createBitmap(last, 0, seam - lastShift, last.getWidth(), lastShift));
                last.recycle();
            }
            last = frame;
            samples = next;
            lastShift = shift;
            height += shift;
            return Result.ADDED;
        } finally {
            if (frame != last) frame.recycle();
        }
    }

    /** Returns null if no rows were added. The caller still owns the original. */
    Bitmap render() {
        if (last == null) return null;
        int width = first.getWidth();
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(output);
            Rect head = new Rect(0, 0, width, seam);
            canvas.drawBitmap(first, head, head, null);
            int y = seam;
            for (Bitmap strip : strips) {
                Rect band = new Rect(0, y, width, y + strip.getHeight());
                canvas.drawBitmap(strip, null, band, null);
                y = band.bottom;
            }
            Rect tail = new Rect(0, seam - lastShift, width, last.getHeight());
            canvas.drawBitmap(last, tail, new Rect(0, y, width, height), null);
            return output;
        } catch (RuntimeException | OutOfMemoryError failure) {
            output.recycle();
            throw failure;
        }
    }

    void release() {
        if (last != null) last.recycle();
        for (Bitmap strip : strips) strip.recycle();
        strips.clear();
        samples = null;
    }
}

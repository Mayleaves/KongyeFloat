package com.kongye.floatball;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

/** Exercises real Android Rect, Intent and Bitmap behavior without reading any user content. */
final class RegionBoundsChecks {
    private int passed;

    static int run() {
        RegionBoundsChecks checks = new RegionBoundsChecks();
        checks.screen();
        checks.recording();
        checks.pixels();
        return checks.passed;
    }

    private void check(boolean ok, String description) {
        if (!ok) throw new IllegalStateException(description);
        passed++;
    }

    private void screen() {
        CaptureBounds screen = new CaptureBounds(1080, 2400, 0);
        Rect selected = new Rect(-1, 10, 320, 180);
        check(new Rect(0, 10, 320, 180).equals(screen.map(selected, 1080, 2400)), "-1 is not a fullscreen request");
        check(selected.left == -1, "selection mutated");
        check(screen.map(new Rect(1080, 0, 1500, 180), 1080, 2400) == null, "edge contact");
        check(screen.map(new Rect(0, 0, 180, 180), 2400, 1080) == null, "stale rotated frame");
        check(!screen.equals(new CaptureBounds(1080, 2400, 2)), "half turn");
        check(new Rect(1, 1, 100, 100).equals(screen.map(new Rect(1, 1, 201, 201), 540, 1200)), "inward rounding");
        check(screen.map(new Rect(120, 90, 100, 180), 1080, 2400) == null, "inverted crop");
        check(screen.map(new Rect(0, 0, 31, 2400), 1080, 2400) == null, "tiny crop");
        check(new Rect(0, 8, 540, 100).equals(screen.map(
                new Rect(Integer.MIN_VALUE, 16, Integer.MAX_VALUE, 200), 540, 1200)), "overflow-safe clipping");
        check(new CaptureBounds(0, 0, 0).map(selected, 540, 1200) == null, "missing metrics");
    }

    private void recording() {
        RecordingSpec spec = new RecordingSpec();
        spec.screenW = 1080;
        spec.screenH = 2400;
        spec.rotation = 2;
        spec.density = 420;
        spec.crop = new Rect(-50, 320, 1200, 900);
        RecordingSpec round = RecordingSpec.read(spec.write(new Intent()));
        check(round.crop.equals(new Rect(0, 320, 1080, 900)), "recording partial intersection");
        check(spec.crop.left == -50 && round.rotation == 2, "recording request ownership");
        spec.crop = new Rect(0, 0, 1080, 2400);
        check(RecordingSpec.read(spec.write(new Intent())).crop.equals(spec.crop), "explicit fullscreen");
        spec.crop = new Rect(1064, 2384, 1080, 2400);
        check(RecordingSpec.read(spec.write(new Intent())).width == 16, "smallest valid recording");
        Intent missingRotation = spec.write(new Intent());
        missingRotation.removeExtra("rotation");
        reject(missingRotation);
        reject(spec.write(new Intent()).putExtra("rotation", 4));
        for (Rect bad : new Rect[]{null, new Rect(), new Rect(1200, 0, 1500, 200),
                new Rect(1065, 0, 1200, 200), new Rect(160, 0, 80, 200)}) {
            spec.crop = bad;
            reject(spec.write(new Intent()));
        }
        reject(new Intent().putExtra("crop", new Rect(0, 0, 80, 80)));
    }

    private void reject(Intent intent) {
        try {
            RecordingSpec.read(intent);
            throw new IllegalStateException("invalid recording accepted");
        } catch (IllegalArgumentException expected) {
            passed++;
        }
    }

    private void pixels() {
        Bitmap source = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888);
        try {
            source.eraseColor(Color.BLUE);
            source.setPixel(40, 12, Color.RED);
            Bitmap frame = CaptureBounds.copy(source, new Rect(40, 12, 200, 110), 0);
            try {
                check(frame.getWidth() == 88 && frame.getHeight() == 84, "clipped frame size");
                check(frame.getPixel(0, 0) == Color.RED, "clipped frame origin");
            } finally { frame.recycle(); }
            Bitmap whole = CaptureBounds.copy(source, new Rect(0, 0, 128, 96), 0);
            whole.recycle();
            check(!source.isRecycled(), "source shared with output");
            Bitmap scaled = CaptureBounds.copy(source, new Rect(-10, 12, 128, 92), 64);
            check(scaled.getWidth() == 64 && scaled.getHeight() == 40, "long screenshot resize");
            scaled.recycle();
            try {
                CaptureBounds.copy(source, new Rect(-100, 10, -1, 90), 0).recycle();
                throw new IllegalStateException("disjoint pixels accepted");
            } catch (IllegalArgumentException expected) { passed++; }
            check(ComicFrame.padded(new Rect(-30, 10, -1, 80), source, 8) == null, "OCR outside before padding");
            check(new Rect(0, 0, 18, 96).equals(ComicFrame.padded(
                    new Rect(-12, 2, 10, 98), source, 8)), "OCR edge mask");
        } finally {
            source.recycle();
        }
    }
}

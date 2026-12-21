package com.kongye.floatball;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import java.util.function.Consumer;

/** One uninterrupted drag. Short continuations allow a stop without leaving a pointer down. */
final class ScrollDrag extends AccessibilityService.GestureResultCallback {
    enum Outcome { COMPLETED, CANCELLED, REJECTED }
    interface Motion { boolean advance(boolean sample); }
    private static final int PARTS = 10;
    private static final int PART_MS = 180;
    private final AssistService service;
    private final Rect area;
    private final Motion motion;
    private final Consumer<Outcome> ended;
    private GestureDescription.StrokeDescription stroke;
    private int part;
    private float y;
    private boolean lifting;

    ScrollDrag(AssistService service, Rect area, Motion motion, Consumer<Outcome> ended) {
        this.service = service;
        this.area = area;
        this.motion = motion;
        this.ended = ended;
        y = area.top + area.height() * .84f;
    }

    void start() { send(false); }

    private void send(boolean brake) {
        Path path = new Path();
        path.moveTo(area.centerX(), y);
        if (!brake) {
            part++;
            y = area.top + area.height() * (.84f - .52f * part / PARTS);
            path.lineTo(area.centerX(), y);
        }
        lifting = brake || part == PARTS;
        boolean accepted;
        try {
            stroke = stroke == null
                    ? new GestureDescription.StrokeDescription(path, 0, PART_MS, true)
                    : stroke.continueStroke(path, 0, brake ? 110 : PART_MS, !lifting);
            GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
            accepted = service.dispatchGesture(gesture, this, null);
        } catch (RuntimeException unavailable) {
            accepted = false;
        }
        if (!accepted) ended.accept(Outcome.REJECTED);
    }

    @Override public void onCompleted(GestureDescription gesture) {
        if (lifting) ended.accept(Outcome.COMPLETED);
        // Sample at 360, 900 and 1440 ms, leaving time to process the last
        // frame before the next drag. The pointer is moving at all three.
        else send(!motion.advance(part % 3 == 2));
    }

    @Override public void onCancelled(GestureDescription gesture) {
        ended.accept(Outcome.CANCELLED);
    }
}

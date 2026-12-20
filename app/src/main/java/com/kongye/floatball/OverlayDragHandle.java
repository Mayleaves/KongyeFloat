package com.kongye.floatball;

import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.widget.FrameLayout;

/** A drag-only overlay handle. Accessibility actions use the same movement and bounds as touch. */
abstract class OverlayDragHandle extends FrameLayout {
    private final boolean horizontal, vertical;
    private final int step;
    private boolean tracking;
    private float downX, downY;

    OverlayDragHandle(Context context, int mode, int stepDp) {
        super(context);
        horizontal = mode == CropGeometry.MOVE || (mode & (CropGeometry.LEFT | CropGeometry.RIGHT)) != 0;
        vertical = mode == CropGeometry.MOVE || (mode & (CropGeometry.TOP | CropGeometry.BOTTOM)) != 0;
        step = Math.max(1, Ui.dp(context, stepDp));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setFocusable(true);
    }

    abstract boolean begin();
    abstract void move(float dx, float dy);
    abstract void end(boolean cancelled);

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                tracking = isEnabled() && begin();
                downX = event.getRawX();
                downY = event.getRawY();
                return tracking;
            }
            case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!tracking) return false;
                move(event.getRawX() - downX, event.getRawY() - downY);
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    tracking = false;
                    end(false);
                }
            }
            case MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return false;
                tracking = false;
                end(true);
            }
            default -> { return tracking; }
        }
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!isEnabled()) return;
        if (horizontal) {
            info.addAction(new AccessibilityAction(AccessibilityAction.ACTION_SCROLL_LEFT.getId(), "向左移动"));
            info.addAction(new AccessibilityAction(AccessibilityAction.ACTION_SCROLL_RIGHT.getId(), "向右移动"));
        }
        if (vertical) {
            info.addAction(new AccessibilityAction(AccessibilityAction.ACTION_SCROLL_UP.getId(), "向上移动"));
            info.addAction(new AccessibilityAction(AccessibilityAction.ACTION_SCROLL_DOWN.getId(), "向下移动"));
        }
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        int dx = 0, dy = 0;
        if (horizontal && action == AccessibilityAction.ACTION_SCROLL_LEFT.getId()) dx = -step;
        else if (horizontal && action == AccessibilityAction.ACTION_SCROLL_RIGHT.getId()) dx = step;
        else if (vertical && action == AccessibilityAction.ACTION_SCROLL_UP.getId()) dy = -step;
        else if (vertical && action == AccessibilityAction.ACTION_SCROLL_DOWN.getId()) dy = step;
        else return super.performAccessibilityAction(action, arguments);
        if (!isEnabled() || tracking || !begin()) return false;
        move(dx, dy);
        end(false);
        return true;
    }
}

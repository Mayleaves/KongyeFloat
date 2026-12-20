package com.kongye.floatball;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class RecoveryPulse extends View {
    private final View source, target;
    private final int[] ballAt = new int[2], pulseAt = new int[2];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int spreadLimit, blur;
    private boolean dismissed;
    float x, y, phase;

    RecoveryPulse(Context context, View source, View target) {
        super(context);
        this.source = source;
        this.target = target;
        spreadLimit = Ui.dp(context, 18);
        blur = Math.max(1, Ui.dp(context, 2));
        paint.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = target.getWidth(), h = target.getHeight();
        if (dismissed || !target.isAttachedToWindow() || !target.isShown() || w == 0 || h == 0) return;
        target.getLocationOnScreen(ballAt);
        getLocationOnScreen(pulseAt);
        x = ballAt[0] + w / 2f - pulseAt[0];
        y = ballAt[1] + h / 2f - pulseAt[1];
        float roomX = Math.min(x, getWidth() - x), roomY = Math.min(y, getHeight() - y);
        if (roomX < w / 2f || roomY < h / 2f) {
            // The original window may still be moving back from a negative edge inset.
            source.setAlpha(1);
            return;
        }
        float scale = RecoveryGeometry.scale(phase, w, h, roomX, roomY);
        float radius = Math.max(w, h) * scale / 2f;
        float spread = Math.min(spreadLimit * phase, Math.min(roomX, roomY) - radius - blur);
        if (spread > 0) {
            int color = Color.argb(Math.round(204 * (1 - phase)), 245, 208, 66);
            paint.setShadowLayer(blur, 0, 0, color);
            paint.setStrokeWidth(Math.max(1, spread));
            paint.setColor(color);
            canvas.drawCircle(x, y, radius + spread / 2, paint);
        }

        // Draw the live artwork (including GIFs) outside its original, unscaled touch window.
        // Drawing the child directly bypasses its parent's alpha and the child's own alpha.
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        canvas.translate(-w / 2f, -h / 2f);
        if (target.getAlpha() < 1) {
            canvas.saveLayerAlpha(0, 0, w, h, Math.round(255 * target.getAlpha()));
        }
        target.draw(canvas);
        canvas.restoreToCount(save);
        if (source.getAlpha() != 0) source.setAlpha(0);
    }

    void dismiss() {
        dismissed = true;
        source.setAlpha(1);
    }

    @Override protected void onDetachedFromWindow() {
        if (!dismissed) source.setAlpha(1);
        super.onDetachedFromWindow();
    }
}

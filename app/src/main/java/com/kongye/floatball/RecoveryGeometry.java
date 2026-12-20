package com.kongye.floatball;

/** Screen coordinates for the original touch window and the temporary visual overlay. */
public record RecoveryGeometry(int fromX, int fromY, int toX, int toY,
                               int left, int top, int right, int bottom) {
    private static final float GROWTH = .25f;

    public static RecoveryGeometry plan(int screenW, int screenH, int w, int h,
                                        int x, int y, int insetX, int insetY, int halo) {
        int freeX = Math.max(0, screenW - w), freeY = Math.max(0, screenH - h);
        int fromX = GestureRules.clamp(x, 0, freeX), fromY = GestureRules.clamp(y, 0, freeY);
        // Even a large or non-square custom image needs space for the full pulse.
        int diameter = Math.max(w, h);
        int radius = (int) Math.ceil(diameter * (1 + GROWTH) / 2f);
        int marginX = Math.min(freeX / 2, Math.max(insetX, radius - w / 2 + halo / 2));
        int marginY = Math.min(freeY / 2, Math.max(insetY, radius - h / 2 + halo / 2));
        int toX = fromX * 2 < freeX ? marginX : freeX - marginX;
        int toY = GestureRules.clamp(fromY, marginY, freeY - marginY);
        // Cover the entire path without allocating a screen-sized software layer.
        int padX = radius - w / 2 + halo, padY = radius - h / 2 + halo;
        return new RecoveryGeometry(fromX, fromY, toX, toY,
                Math.max(0, Math.min(fromX, toX) - padX),
                Math.max(0, Math.min(fromY, toY) - padY),
                Math.min(screenW, Math.max(fromX, toX) + w + padX),
                Math.min(screenH, Math.max(fromY, toY) + h + padY));
    }

    // At a partially hidden starting edge, grow only as fast as the ball moves inward.
    public static float scale(float phase, int w, int h, float roomX, float roomY) {
        float fit = 2 * Math.min(roomX / w, roomY / h);
        return Math.max(1f, Math.min(1f + GROWTH * phase, fit));
    }
}

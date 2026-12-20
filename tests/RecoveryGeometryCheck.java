import com.kongye.floatball.RecoveryGeometry;

public final class RecoveryGeometryCheck {
    private static int cases;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void path(int sw, int sh, int w, int h, int x, int y) {
        RecoveryGeometry p = RecoveryGeometry.plan(sw, sh, w, h, x, y, 40, 60, 55);
        check(p.left() >= 0 && p.top() >= 0 && p.right() <= sw && p.bottom() <= sh, "window bounds");
        check(x * 2 < sw - w ? p.toX() * 2 <= sw - w : p.toX() * 2 >= sw - w, "side preserved");
        for (int i = 0; i <= 20; i++) {
            float t = i / 20f;
            float cx = p.fromX() + Math.round((p.toX() - p.fromX()) * t) + w / 2f;
            float cy = p.fromY() + Math.round((p.toY() - p.fromY()) * t) + h / 2f;
            float roomX = Math.min(cx - p.left(), p.right() - cx);
            float roomY = Math.min(cy - p.top(), p.bottom() - cy);
            float scale = RecoveryGeometry.scale(t, w, h, roomX, roomY);
            check(scale >= 1 && scale <= 1.25f, "scale range");
            check(w * scale <= roomX * 2 + .001f && h * scale <= roomY * 2 + .001f, "no clipped edges");
            if (i == 20 && sw >= w * 1.25f + 1 && sh >= h * 1.25f + 1)
                check(scale == 1.25f, "full zoom at destination");
        }
        cases++;
    }

    public static void main(String[] args) {
        for (int[] screen : new int[][] {{1080, 2400}, {2400, 1080}, {480, 481}}) {
            for (int[] size : new int[][] {{27,27}, {90,90}, {233,233}, {450,450}, {73,449}, {448,47}}) {
                for (int x : new int[] {-320, 0, 178, screen[0] - size[0], screen[0] + 10})
                    for (int y : new int[] {-320, 0, 351, screen[1] - size[1], screen[1] + 10})
                        path(screen[0], screen[1], size[0], size[1], x, y);
            }
        }
        check(RecoveryGeometry.scale(0, 90, 90, 100, 100) == 1f, "rest size");
        check(RecoveryGeometry.scale(1, 90, 90, 45, 100) == 1f, "wait at screen edge");
        System.out.println(cases + " recovery paths passed");
    }
}

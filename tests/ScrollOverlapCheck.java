package com.kongye.floatball;

import java.util.Arrays;
import java.util.Random;

public class ScrollOverlapCheck {
    private static final int W = 96, H = 1200;
    private static final int[] PAGE = new int[2 * H * W];

    private static int[] frame(int offset, int topColor) {
        int[] result = Arrays.copyOfRange(PAGE, offset * W, (offset + H) * W);
        Arrays.fill(result, 0, 150 * W, topColor);
        Arrays.fill(result, 1100 * W, H * W, 0xff202020);
        return result;
    }

    private static void check(int expected, int[] before, int[] after) {
        int actual = ScrollOverlap.shift(before, after, W, H, 150, 410);
        if (actual != expected) throw new AssertionError(expected + " vs " + actual);
    }

    public static void main(String[] args) {
        Random random = new Random(432);
        for (int i = 0; i < PAGE.length; i++) PAGE[i] = random.nextInt();
        for (int delta : new int[]{0, 1, 23, 333, 408, 420})
            check(delta, frame(0, 0), frame(delta, 0xffffffff));
        check(-1, frame(0, 0), frame(798, 0));
        Arrays.fill(PAGE, 0xfffafafa);
        check(0, frame(0, 0), frame(0, 0xff444444));
        for (int i = 230; i < H * 2; i += 137)
            for (int y = i; y < i + 18 && y < H * 2; y++)
                Arrays.fill(PAGE, y * W, y * W + 10 + (i % 23), 0xff000000);
        check(391, frame(0, 0), frame(391, 0));
        check(14, frame(391, 0), frame(405, 0));
        int[] expanded = frame(0, 0);
        Arrays.fill(expanded, 0, 180 * W, 0xff999999);
        Arrays.fill(expanded, 1040 * W, H * W, 0xff999999);
        check(0, expanded, frame(0, 0));
        check(391, expanded, frame(391, 0));
        check(1, frame(405, 0), frame(406, 0));
        check(0, frame(406, 0), frame(406, 0));
        check(372, frame(406, 0), frame(778, 0));
        Arrays.fill(PAGE, 0xffffffff);
        Arrays.fill(PAGE, 453 * W, 453 * W + 31, 0xff000000);
        check(1, frame(0, 0), frame(1, 0));
        if (!"screenshot".equals(Prefs.canonicalAction("auto_longshot"))
                || !"整屏截图".equals(Prefs.label("auto_longshot"))
                || Prefs.ACTIONS.length != Prefs.LABELS.length) throw new AssertionError("legacy action");
        for (String[] ids : new String[][]{Prefs.ACTIONS, Prefs.quickFunctions(), Prefs.gestureActions(),
                MenuTools.DEFAULT, HomeTools.AVAILABLE}) {
            if (Arrays.asList(ids).contains("auto_longshot")
                    || !Arrays.asList(ids).containsAll(Arrays.asList("longshot", "screenshot")))
                throw new AssertionError(Arrays.toString(ids));
        }
        System.out.println("Scroll displacement, toolbar exclusion, no progress and merged entry checks passed");
    }
}

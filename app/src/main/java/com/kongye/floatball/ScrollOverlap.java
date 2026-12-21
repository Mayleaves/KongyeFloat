package com.kongye.floatball;

/** Full-height row samples of the scrolling content. A positive result is in source pixels. */
final class ScrollOverlap {
    private ScrollOverlap() {}

    static int shift(int[] before, int[] after, int columns, int height, int minRow, int expected) {
        if (columns < 8 || height < 64 || minRow < 0 || minRow > height / 3
                || before.length != (long) columns * height || after.length != before.length) return -1;
        // Browser bars can slide in at either edge. Prefer the middle of the document,
        // expanding the comparison only if there wasn't enough overlap to match.
        int stride = Math.max(1, height / 240);
        int middle = match(before, after, columns, height, Math.max(minRow, height / 6),
                height * 5 / 6, expected, stride);
        if (middle >= 0) return middle;
        return match(before, after, columns, height, minRow, height * 9 / 10, expected, stride);
    }

    private static int match(int[] before, int[] after, int columns, int height,
                             int minRow, int bottom, int expected, int stride) {
        int maxShift = Math.min(height * 45 / 100, bottom - minRow - height / 8);
        // The unshifted error for each candidate is a prefix of the same sampled rows.
        int rows = (bottom - minRow + stride - 1) / stride;
        long[] stationary = new long[rows + 1];
        for (int i = 0; i < rows; i++) {
            int y = minRow + i * stride;
            stationary[i + 1] = stationary[i] + rowError(before, after, columns, y, y);
        }
        // A one-pixel step can fall between sampled rows. Confirm low signal on
        // every row before classifying the frame as stationary.
        if (stride > 1 && stationary[rows] < (long) columns * rows / 4)
            return match(before, after, columns, height, minRow, bottom, expected, 1);
        long noise = Math.min((long) columns * rows / 16, columns * 48L);
        if (stationary[rows] < noise) return 0;

        int best = -1;
        double score = .32;
        for (int offset = 1; offset <= maxShift; offset++) {
            int count = (bottom - minRow - offset + stride - 1) / stride;
            long unchanged = stationary[count];
            // Matching blank margins alone cannot prove that the two frames overlap.
            if (unchanged < noise) continue;
            long error = 0;
            long limit = (long)Math.ceil(score * unchanged);
            for (int y = minRow; y < bottom - offset; y += stride) {
                error += rowError(before, after, columns, y + offset, y);
                if (error > limit) break;
            }
            double ratio = (double) error / unchanged;
            if (ratio < score || (ratio == score && Math.abs(offset - expected) < Math.abs(best - expected))) {
                score = ratio;
                best = offset;
            }
        }
        if (score >= .32) return -1;
        if (stride == 1) return best;
        // Refine the best sampled offset at single-row resolution.
        int candidate = best;
        long minimum = Long.MAX_VALUE;
        for (int offset = Math.max(1, candidate - stride); offset <= Math.min(maxShift, candidate + stride); offset++) {
            long difference = error(before, after, columns, minRow, bottom, offset, minimum);
            if (difference < minimum || (difference == minimum && offset == candidate)) {
                minimum = difference;
                best = offset;
            }
        }
        return best;
    }

    private static long error(int[] before, int[] after, int columns, int top, int bottom, int offset, long limit) {
        long sum = 0;
        for (int y = top; y < bottom - offset; y++) {
            sum += rowError(before, after, columns, y + offset, y);
            if (sum > limit) break;
        }
        return sum;
    }

    private static int rowError(int[] a, int[] b, int width, int ay, int by) {
        int sum = 0;
        for (int i = ay * width, j = by * width, end = i + width; i < end; i++, j++) {
            int x = a[i], y = b[j];
            if (x == y) continue;
            int delta = Math.abs((x & 255) - (y & 255)) + Math.abs((x >> 8 & 255) - (y >> 8 & 255))
                    + Math.abs((x >> 16 & 255) - (y >> 16 & 255));
            sum += Math.min(128, delta);
        }
        return sum;
    }
}

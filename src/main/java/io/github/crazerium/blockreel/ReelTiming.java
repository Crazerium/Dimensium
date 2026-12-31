/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

/** Preview edits to key start times. Zero and the end of the loop are fixed. */
final class ReelTiming {

    final int[] base, ticks;
    private final int[] earliest, latest;
    private final int first, last, pivot;
    final boolean scale;
    private final double width, start, distance;

    ReelTiming(int[] starts, int from, int to, int head, boolean scale, double x, double width) {
        this.base = starts;
        this.ticks = starts.clone();
        this.first = Math.max(1, from);
        this.last = to;
        this.pivot = head;
        this.scale = scale;
        this.width = Math.max(1, width);
        this.start = x;
        this.distance = x - this.width * head / starts[starts.length - 1];
        earliest = starts.clone();
        latest = starts.clone();
        // Reserve one tick for every key on either side of the playhead.
        // Propagate these bounds backwards before choosing any rounded times.
        if (scale)
            for (int i = last; i >= first; i--) {
                earliest[i] = Math.max(earliest[i + 1] - Reel.MAX_TICKS, base[i] >= pivot ? pivot : 0);
                latest[i] = Math.min(latest[i + 1] - 1, base[i] <= pivot ? pivot : base[base.length - 1]);
            }
    }

    void update(double x) {
        if (first > last) return;
        double drag = x - start;
        int left = base[first - 1], right = base[last + 1];
        if (!scale) {
            int min = Math.max(left + 1 - base[first], right - Reel.MAX_TICKS - base[last]);
            int max = Math.min(left + Reel.MAX_TICKS - base[first], right - 1 - base[last]);
            int delta = (int) Math.max(min, Math.min(max, Math.round(drag * base[base.length - 1] / width)));
            for (int i = first; i <= last; i++) ticks[i] = base[i] + delta;
            return;
        }
        // A handle directly on the playhead has no distance to divide by.
        double factor = Math.abs(distance) < 3 ? Math.pow(2, drag / 80) : Math.max(0, 1 + drag / distance);
        for (int i = first; i <= last; i++) {
            int min = Math.max(ticks[i - 1] + 1, earliest[i]);
            int max = Math.min(ticks[i - 1] + Reel.MAX_TICKS, latest[i]);
            ticks[i] = (int) Math.max(min, Math.min(max, Math.round(pivot + (base[i] - pivot) * factor)));
        }
    }
}

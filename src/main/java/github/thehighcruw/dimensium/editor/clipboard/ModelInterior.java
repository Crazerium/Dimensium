/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.BitSet;
import java.util.Map;

/** Mark air reachable from a boundary. Only enclosed air receives the preceding surface color. */
final class ModelInterior {

    private ModelInterior() {}

    static void fill(Map<Integer, Integer> cells, Vec3DInt size, int limit) throws IOException {
        int w = size.x(), h = size.y(), d = size.z(), n = w * h * d;
        if (Math.min(w, Math.min(h, d)) < 3 || cells.isEmpty()) return;
        var marked = new BitSet(n);
        for (int p : cells.keySet()) marked.set(((p >>> 16) * h + (p >> 8 & 255)) * d + (p & 255));
        int[] queue = new int[n];
        int tail = 0;
        for (int i = 0; i < n; i++) {
            int z = i % d, y = i / d % h, x = i / (d * h);
            if (x != 0 && x != w - 1 && y != 0 && y != h - 1 && z != 0 && z != d - 1) continue;
            if (!marked.get(i)) {
                marked.set(i);
                queue[tail++] = i;
            }
        }
        int[] steps = {-1, 1, -d, d, -h * d, h * d};
        for (int head = 0; head < tail; head++) {
            int i = queue[head];
            for (int step : steps) {
                int j = i + step;
                // Cross-row neighbors are also boundary cells, already marked.
                if (j >= 0 && j < n && !marked.get(j)) {
                    marked.set(j);
                    queue[tail++] = j;
                }
            }
        }
        if (n - tail > limit) throw new IOException("Solid model exceeds block limit");
        for (int i = marked.nextClearBit(0); i < n; i = marked.nextClearBit(i + 1)) {
            int key = (i / (d * h) << 16) | (i / d % h << 8) | i % d;
            cells.put(key, cells.get(key - 1));
        }
    }
}

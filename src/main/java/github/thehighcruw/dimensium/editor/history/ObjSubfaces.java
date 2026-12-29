/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.List;
import java.util.function.Predicate;

/** One occupancy mask per row of the host's 16 x 16 x 16 grid. Never clip a partly visible quad. */
final class ObjSubfaces {

    private final int[] rows = new int[256];

    private static int mask(TileVisuals.Box b) {
        return (1 << b.maxX()) - (1 << b.x());
    }

    private static boolean inside(TileVisuals.Box b) {
        return b.mesh() == null
                && b.x() >= 0
                && b.y() >= 0
                && b.z() >= 0
                && b.maxX() <= 16
                && b.maxY() <= 16
                && b.maxZ() <= 16
                && b.x() < b.maxX()
                && b.y() < b.maxY()
                && b.z() < b.maxZ();
    }

    private void mark(TileVisuals.Box b) {
        int bits = mask(b);
        for (int y = b.y(); y < b.maxY(); y++) for (int z = b.z(); z < b.maxZ(); z++) rows[y * 16 + z] |= bits;
    }

    private boolean filled(int xMask, int y0, int y1, int z0, int z1) {
        for (int y = y0; y < y1; y++)
            for (int z = z0; z < z1; z++) if ((rows[y * 16 + z] & xMask) != xMask) return false;
        return true;
    }

    private int hidden(TileVisuals.Box b, int boundary) {
        int x = b.x(), y = b.y(), z = b.z(), u = b.maxX(), v = b.maxY(), w = b.maxZ();
        int bits = mask(b), hidden = 0;
        if (y == 0 ? (boundary & 1) != 0 : filled(bits, y - 1, y, z, w)) hidden |= 1;
        if (v == 16 ? (boundary & 2) != 0 : filled(bits, v, v + 1, z, w)) hidden |= 2;
        if (z == 0 ? (boundary & 4) != 0 : filled(bits, y, v, z - 1, z)) hidden |= 4;
        if (w == 16 ? (boundary & 8) != 0 : filled(bits, y, v, w, w + 1)) hidden |= 8;
        if (x == 0 ? (boundary & 16) != 0 : filled(1 << (x - 1), y, v, z, w)) hidden |= 16;
        if (u == 16 ? (boundary & 32) != 0 : filled(1 << u, y, v, z, w)) hidden |= 32;
        return hidden;
    }

    static void cull(
            ObjBatch batch, int start, List<TileVisuals.Box> parts, Predicate<TileVisuals.Box> solid, int boundary) {
        if (parts.isEmpty() || parts.size() == 1 && boundary == 0) return;
        var grid = new ObjSubfaces();
        var opaque = new java.util.BitSet(parts.size());
        for (int i = 0; i < parts.size(); i++) {
            var box = parts.get(i);
            if (inside(box) && solid.test(box)) {
                grid.mark(box);
                opaque.set(i);
            }
        }
        for (int i = opaque.nextSetBit(0); i >= 0; i = opaque.nextSetBit(i + 1)) {
            int mask = grid.hidden(parts.get(i), boundary);
            if (mask != 0) batch.hidden.put(batch.boxes.get(start + i), mask);
        }
    }
}

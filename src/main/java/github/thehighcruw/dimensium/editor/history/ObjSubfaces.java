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

    static ObjSubfaces occupancy(List<TileVisuals.Box> parts, Predicate<TileVisuals.Box> solid) {
        var grid = new ObjSubfaces();
        for (var b : parts) if (inside(b) && solid.test(b)) grid.mark(b);
        return grid;
    }

    // side is the direction from the exported cell to this neighbouring grid.
    boolean covers(int side, TileVisuals.Box b) {
        return switch (side) {
            case 0 -> b.y() == 0 && filled(mask(b), 15, 16, b.z(), b.maxZ());
            case 1 -> b.maxY() == 16 && filled(mask(b), 0, 1, b.z(), b.maxZ());
            case 2 -> b.z() == 0 && filled(mask(b), b.y(), b.maxY(), 15, 16);
            case 3 -> b.maxZ() == 16 && filled(mask(b), b.y(), b.maxY(), 0, 1);
            case 4 -> b.x() == 0 && filled(1 << 15, b.y(), b.maxY(), b.z(), b.maxZ());
            case 5 -> b.maxX() == 16 && filled(1, b.y(), b.maxY(), b.z(), b.maxZ());
            default -> false;
        };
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
        cull(batch, start, parts, solid, boundary, null);
    }

    static void cull(
            ObjBatch batch,
            int start,
            List<TileVisuals.Box> parts,
            Predicate<TileVisuals.Box> solid,
            int boundary,
            ObjSubfaces[] neighbours) {
        if (parts.isEmpty() || parts.size() == 1 && boundary == 0 && neighbours == null) return;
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
            if (neighbours != null) {
                for (int side = 0; side < 6; side++) {
                    var other = neighbours[side];
                    if (other != null && other.covers(side, parts.get(i))) mask |= 1 << side;
                }
            }
            if (mask != 0) batch.hidden.put(batch.boxes.get(start + i), mask);
        }
    }
}

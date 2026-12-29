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
    private java.util.Set<LittleMesh.Triangle> surfaces;

    private void include(TileVisuals.Box box) {
        if (box.mesh() == null) {
            if (inside(box)) mark(box);
            return;
        }
        box.prepare();
        if (surfaces == null) surfaces = new java.util.HashSet<>();
        surfaces.addAll(box.mesh().triangles());
    }

    private static LittleMesh.Vertex offset(LittleMesh.Vertex v, int direction) {
        int step = (direction & 1) == 0 ? 1 : -1;
        return switch (direction >> 1) {
            case 0 -> new LittleMesh.Vertex(v.x(), v.y() + step, v.z());
            case 1 -> new LittleMesh.Vertex(v.x(), v.y(), v.z() + step);
            default -> new LittleMesh.Vertex(v.x() + step, v.y(), v.z());
        };
    }

    private boolean opposite(LittleMesh.Triangle face, boolean adjacent) {
        if (surfaces == null) return false;
        int side = face.side();
        var a = adjacent ? offset(face.a(), side) : face.a();
        var b = adjacent ? offset(face.b(), side) : face.b();
        var c = adjacent ? offset(face.c(), side) : face.c();
        return surfaces.contains(new LittleMesh.Triangle(a, c, b, side ^ 1))
                || surfaces.contains(new LittleMesh.Triangle(c, b, a, side ^ 1))
                || surfaces.contains(new LittleMesh.Triangle(b, a, c, side ^ 1));
    }

    // A triangle's dominant normal alone does not establish coverage. Only exact opposite
    // surfaces or a completely backed, axis-aligned footprint can disappear.
    private boolean covered(LittleMesh.Triangle face, int boundary, ObjSubfaces[] neighbours) {
        if (opposite(face, false)) return true;
        int side = face.side();
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        int[] min = {16, 16, 16}, max = {0, 0, 0};
        for (int i = 0; i < 3; i++) {
            var v = face.vertex(i);
            for (int a = 0; a < 3; a++) {
                double n = 16 * (a == 0 ? v.x() : a == 1 ? v.y() : v.z());
                if (!Double.isFinite(n) || n < 0 || n > 16) return false;
                min[a] = Math.min(min[a], (int) Math.floor(n));
                max[a] = Math.max(max[a], (int) Math.ceil(n));
            }
        }
        if (min[axis] != max[axis]) return false;
        if ((side & 1) == 0) max[axis]++;
        else min[axis]--;
        var plane = new TileVisuals.Box(min[0], min[1], min[2], max[0], max[1], max[2], "", 0, 0);
        if (!inside(plane)) return false;
        if ((hidden(plane, boundary) & (1 << side)) != 0) return true;
        if (neighbours == null || neighbours[side] == null) return false;
        var next = neighbours[side];
        return next.covers(side, plane)
                || ((side & 1) == 0 ? min[axis] == 0 : max[axis] == 16) && next.opposite(face, true);
    }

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
        for (var b : parts) if (solid.test(b)) grid.include(b);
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
            if ((box.mesh() != null || inside(box)) && solid.test(box)) {
                grid.include(box);
                opaque.set(i);
            }
        }
        for (int i = opaque.nextSetBit(0); i >= 0; i = opaque.nextSetBit(i + 1)) {
            if (parts.get(i).mesh() != null) {
                var faces = parts.get(i).mesh().triangles();
                java.util.BitSet removed = null;
                for (int j = 0; j < faces.size(); j++) {
                    if (!grid.covered(faces.get(j), boundary, neighbours)) continue;
                    if (removed == null) removed = new java.util.BitSet();
                    removed.set(j);
                }
                if (removed != null) batch.hiddenTriangles.put(batch.boxes.get(start + i), removed);
                continue;
            }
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

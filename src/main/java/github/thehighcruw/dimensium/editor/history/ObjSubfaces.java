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
    private ObjMeshCoverage surfaces;

    private void include(TileVisuals.Box box) {
        if (box.mesh() == null) {
            if (inside(box)) mark(box);
            return;
        }
        box.prepare();
        if (surfaces == null) surfaces = new ObjMeshCoverage();
        surfaces.add(box.mesh());
    }

    private static LittleMesh.Vertex offset(LittleMesh.Vertex v, int direction) {
        int step = (direction & 1) == 0 ? 1 : -1;
        return switch (direction >> 1) {
            case 0 -> new LittleMesh.Vertex(v.x(), v.y() + step, v.z());
            case 1 -> new LittleMesh.Vertex(v.x(), v.y(), v.z() + step);
            default -> new LittleMesh.Vertex(v.x() + step, v.y(), v.z());
        };
    }

    // Use the union of opaque triangles on the opposite surface. Partial coverage is not enough.
    private boolean covered(LittleMesh.Triangle face, LittleMesh source, int boundary, ObjSubfaces[] neighbours) {
        if (surfaces != null && surfaces.covers(face, source)) return true;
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
        if (next.covers(side, plane)) return true;
        if (next.surfaces == null || ((side & 1) == 0 ? min[axis] != 0 : max[axis] != 16)) return false;
        return next.surfaces.covers(
                new LittleMesh.Triangle(offset(face.a(), side), offset(face.b(), side), offset(face.c(), side), side),
                null);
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

    private boolean occupied(int axis, int fixed, int a, int b) {
        int x = axis == 0 ? fixed : axis == 1 ? b : a;
        int y = axis == 1 ? fixed : axis == 2 ? b : a;
        int z = axis == 2 ? fixed : axis == 0 ? b : a;
        return (rows[16 * y + z] & (1 << x)) != 0;
    }

    private static LittleMesh.Vertex vertex(int axis, int fixed, int a, int b) {
        return switch (axis) {
            case 0 -> new LittleMesh.Vertex(fixed / 16d, a / 16d, b / 16d);
            case 1 -> new LittleMesh.Vertex(b / 16d, fixed / 16d, a / 16d);
            default -> new LittleMesh.Vertex(a / 16d, b / 16d, fixed / 16d);
        };
    }

    // Split only faces with an actual partial overlap. A fragment keeps the original block UVs.
    private LittleMesh trim(TileVisuals.Box box, int hidden, ObjSubfaces[] neighbours) {
        int[] min = {box.x(), box.y(), box.z()}, max = {box.maxX(), box.maxY(), box.maxZ()};
        int[] visible = new int[16];
        java.util.ArrayList<LittleMesh.Triangle> pieces = null;
        int whole = 0;
        for (int side = 0; side < 6; side++) {
            if ((hidden & 1 << side) != 0) continue;
            int axis = side < 2 ? 1 : side < 4 ? 2 : 0, a = (axis + 1) % 3, b = (axis + 2) % 3;
            int fixed = (side & 1) == 0 ? min[axis] : max[axis];
            int other = (side & 1) == 0 ? fixed - 1 : fixed;
            var grid = other >= 0 && other < 16 ? this : neighbours == null ? null : neighbours[side];
            if (grid == null) {
                whole |= 1 << side;
                continue;
            }
            int count = 0;
            for (int v = min[b]; v < max[b]; v++) {
                int bits = 0;
                for (int u = min[a]; u < max[a]; u++) {
                    if (!grid.occupied(axis, other & 15, u, v)) bits |= 1 << u;
                    else count++;
                }
                visible[v] = bits;
            }
            if (count == 0) {
                whole |= 1 << side;
                continue;
            }
            if (pieces == null) pieces = new java.util.ArrayList<>();
            for (int v = min[b]; v < max[b]; v++)
                while (visible[v] != 0) {
                    int u = Integer.numberOfTrailingZeros(visible[v]);
                    int w = Integer.numberOfTrailingZeros(~(visible[v] >>> u));
                    int bits = ((1 << w) - 1) << u;
                    int end = v;
                    while (end < max[b] && (visible[end] & bits) == bits) visible[end++] &= ~bits;
                    quad(pieces, side, axis, fixed, u, v, u + w, end);
                    if (pieces.size() > 192) return null;
                }
        }
        if (pieces == null) return null;
        for (int side = 0; side < 6; side++) {
            if ((whole & 1 << side) == 0) continue;
            int axis = side < 2 ? 1 : side < 4 ? 2 : 0, a = (axis + 1) % 3, b = (axis + 2) % 3;
            quad(pieces, side, axis, (side & 1) == 0 ? min[axis] : max[axis], min[a], min[b], max[a], max[b]);
        }
        return LittleMesh.surface(pieces);
    }

    private static void quad(List<LittleMesh.Triangle> out, int side, int axis, int plane, int x, int y, int u, int v) {
        var p = vertex(axis, plane, x, y);
        var q = vertex(axis, plane, u, y);
        var r = vertex(axis, plane, u, v);
        var s = vertex(axis, plane, x, v);
        if ((side & 1) == 0) {
            var tmp = q;
            q = s;
            s = tmp;
        }
        out.add(new LittleMesh.Triangle(p, q, r, side));
        out.add(new LittleMesh.Triangle(p, r, s, side));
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
                    if (!grid.covered(faces.get(j), parts.get(i).mesh(), boundary, neighbours)) continue;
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
            var output = batch.boxes.get(start + i);
            if (mask != 63) {
                var trimmed = grid.trim(parts.get(i), mask, neighbours);
                if (trimmed != null) {
                    if (trimmed.triangles().isEmpty()) mask = 63;
                    else batch.trimmed.put(output, trimmed);
                }
            }
            if (mask != 0) batch.hidden.put(output, mask);
        }
    }
}

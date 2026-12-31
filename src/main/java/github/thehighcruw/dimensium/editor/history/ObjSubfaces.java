/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.editor.history.LittleMesh.Triangle;
import java.awt.geom.Area;
import java.util.List;
import java.util.function.Predicate;

/**
 * One occupancy mask per row of the host's 16 x 16 x 16 grid. Clip opaque faces using the grid and coplanar model
 * surfaces.
 */
final class ObjSubfaces {

    private final int[] rows = new int[256];
    private ObjMeshCoverage surfaces;
    private boolean boxes;
    private final java.util.Map<Integer, Area> slices = new java.util.HashMap<>();

    private void include(TileVisuals.Box box) {
        if (box.mesh() == null) {
            if (inside(box)) mark(box);
            return;
        }
        box.prepare();
        if (surfaces == null) surfaces = new ObjMeshCoverage();
        surfaces.add(box.mesh());
    }

    private Area slice(int axis, int fixed) {
        if (!boxes || fixed < 0 || fixed >= 16) return null;
        return slices.computeIfAbsent(axis * 16 + fixed, ignored -> {
            var path = new java.awt.geom.Path2D.Double();
            for (int y = 0; y < 16; y++)
                for (int x = 0; x < 16; ) {
                    if (!occupied(axis, fixed, x, y)) {
                        x++;
                        continue;
                    }
                    int start = x;
                    do {
                        x++;
                    } while (x < 16 && occupied(axis, fixed, x, y));
                    path.append(
                            new java.awt.geom.Rectangle2D.Double(start / 16d, y / 16d, (x - start) / 16d, 1 / 16d),
                            false);
                }
            return new Area(path);
        });
    }

    private static int plane(Triangle face) {
        int side = face.side(), first = Integer.MIN_VALUE;
        for (int i = 0; i < 3; i++) {
            var p = face.vertex(i);
            double n = (side < 2 ? p.y() : side < 4 ? p.z() : p.x()) * 16;
            int pos = (int) Math.round(n);
            if (pos < 0 || pos > 16 || Math.abs(pos - n) > 1e-7 || i != 0 && pos != first) return -1;
            first = pos;
        }
        return first;
    }

    private List<Triangle> clip(Triangle face, LittleMesh source, int boundary, ObjSubfaces[] neighbours) {
        int side = face.side(), axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        int pos = plane(face);
        boolean minus = (side & 1) == 0;
        boolean edge = pos == (minus ? 0 : 16);
        if (edge && (boundary & (1 << side)) != 0) return java.util.Collections.emptyList();
        var grid = edge ? (neighbours == null ? null : neighbours[side]) : this;
        // A part may extend beyond its host. Its opposing surface can lie on the
        // cell boundary even when there is no adjacent selected block.
        var local = edge && surfaces != null ? surfaces.occluder(face, source, 0) : null;
        if (grid == null) return ObjMeshCoverage.clip(face, local, null);
        int offset = edge ? (minus ? 1 : -1) : 0;
        var mesh = grid.surfaces == null ? null : grid.surfaces.occluder(face, edge ? null : source, offset);
        var cells = pos < 0 ? null : grid.slice(axis, pos + 16 * offset - (minus ? 1 : 0));
        if (local != null) {
            if (mesh == null) mesh = local;
            else {
                mesh = new Area(mesh);
                mesh.add(local);
            }
        }
        return ObjMeshCoverage.clip(face, mesh, cells);
    }

    private void cut(ObjBatch batch, TileVisuals.Box output, LittleMesh mesh, int boundary, ObjSubfaces[] neighbours) {
        var faces = mesh.triangles();
        var removed = new java.util.BitSet();
        java.util.ArrayList<Triangle> pieces = null;
        for (int i = 0; i < faces.size(); i++) {
            var face = faces.get(i);
            var visible = clip(face, mesh, boundary, neighbours);
            if (visible == null) continue;
            if (!visible.isEmpty()) {
                if (pieces == null) pieces = new java.util.ArrayList<>();
                pieces.addAll(visible);
            }
            removed.set(i);
        }
        if (pieces != null) {
            for (int i = 0; i < faces.size(); i++) if (!removed.get(i)) pieces.add(faces.get(i));
            batch.trimmed.put(output, LittleMesh.surface(pieces));
        } else if (!removed.isEmpty()) batch.hiddenTriangles.put(output, removed);
    }

    // Preserve the game's actual quad UVs, including connected textures and per-face rotations.
    static void cutNative(
            ObjBatch batch, int start, github.thehighcruw.dimensium.shared.math.Vec3DInt at, ObjSubfaces[] neighbours) {
        cutNative(batch, start, at, 0, neighbours);
    }

    static void cutNative(
            ObjBatch batch,
            int start,
            github.thehighcruw.dimensium.shared.math.Vec3DInt at,
            int boundary,
            ObjSubfaces[] neighbours) {
        var polygons = batch.polygons;
        var grid = new ObjSubfaces();
        for (int i = polygons.size() - 1; i >= start; i--) {
            var polygon = polygons.get(i);
            var p = polygon.data;
            if (p.length != 20 && p.length != 15) continue;
            int common = 63;
            var vertices = new LittleMesh.Vertex[p.length / 5];
            for (int j = 0; j < vertices.length; j++) {
                int idx = 5 * j;
                float x = p[idx] - at.x(), y = p[idx + 1] - at.y(), z = p[idx + 2] - at.z();
                common &= ObjBatch.boundary(x, y, z);
                vertices[j] = new LittleMesh.Vertex(x, y, z, p[idx + 3], p[idx + 4]);
            }
            if (Integer.bitCount(common) != 1) continue;
            if ((boundary & common) != 0) {
                polygons.remove(i);
                continue;
            }
            int side = Integer.numberOfTrailingZeros(common);
            if (neighbours[side] == null) continue;
            var result = new java.util.ArrayList<Triangle>();
            boolean changed = false;
            for (int j = 1; j < vertices.length - 1; j++) {
                var face = Triangle.of(vertices[0], vertices[j], vertices[j + 1]);
                if (face == null) continue;
                var visible = grid.clip(new Triangle(face.a(), face.b(), face.c(), side), null, 0, neighbours);
                if (visible == null) result.add(face);
                else {
                    changed = true;
                    result.addAll(visible);
                }
            }
            if (!changed) continue;
            polygons.remove(i);
            for (var face : result) {
                var data = new float[15];
                for (int j = 0; j < 3; j++) {
                    var v = face.vertex(j);
                    data[j * 5] = (float) (at.x() + v.x());
                    data[j * 5 + 1] = (float) (at.y() + v.y());
                    data[j * 5 + 2] = (float) (at.z() + v.z());
                    data[j * 5 + 3] = (float) v.u(side);
                    data[j * 5 + 4] = (float) v.v(side);
                }
                polygons.add(i, new ObjBatch.Polygon(polygon.object, polygon.texture, data));
            }
        }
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
        boxes = true;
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
                    // The mask bounds the output to at most two triangles per grid cell.
                }
        }
        if (pieces == null) {
            if (surfaces == null
                    && (neighbours == null
                            || java.util.Arrays.stream(neighbours).noneMatch(n -> n != null && n.surfaces != null)))
                return null;
            pieces = new java.util.ArrayList<>();
        }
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
            var current = batch.boxes.get(start + i);
            batch.trimmed.remove(current);
            batch.hiddenTriangles.remove(current);
            batch.hidden.remove(current);
            if (parts.get(i).mesh() != null) {
                grid.cut(batch, batch.boxes.get(start + i), parts.get(i).mesh(), boundary, neighbours);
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
                    else {
                        batch.trimmed.put(output, trimmed);
                        if (grid.surfaces != null
                                || neighbours != null
                                        && java.util.Arrays.stream(neighbours)
                                                .anyMatch(n -> n != null && n.surfaces != null))
                            grid.cut(batch, output, trimmed, boundary, neighbours);
                    }
                }
            }
            if (mask != 0) batch.hidden.put(output, mask);
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Triangle;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Occlusion in model coordinates. Materials can use different UVs or different diagonals on a shared plane. */
final class ObjMeshCoverage {

    @Desugar
    private record Plane(int side, long u, long v, long depth) {}

    @Desugar
    private record Face(Triangle face, LittleMesh source) {}

    private final Map<Plane, List<Face>> planes = new HashMap<>();
    private static final int MAX_CANDIDATES = 64;

    void add(LittleMesh mesh) {
        for (var face : mesh.triangles()) {
            var key = plane(face, false);
            if (key != null) planes.computeIfAbsent(key, k -> new ArrayList<>()).add(new Face(face, mesh));
        }
    }

    private static double value(Vertex p, int i) {
        return i == 0 ? p.x() : i == 1 ? p.y() : p.z();
    }

    private static int axis(int side) {
        return side < 2 ? 1 : side < 4 ? 2 : 0;
    }

    private static long quantize(double value) {
        return Math.round(value * 1e8);
    }

    // Solve for the dominant coordinate as a function of the other two.
    private static Plane plane(Triangle f, boolean opposite) {
        var a = f.a();
        var b = f.b();
        var c = f.c();
        int z = axis(f.side()), x = (z + 1) % 3, y = (z + 2) % 3;
        double bx = value(b, x) - value(a, x), by = value(b, y) - value(a, y), bz = value(b, z) - value(a, z);
        double cx = value(c, x) - value(a, x), cy = value(c, y) - value(a, y), cz = value(c, z) - value(a, z);
        double det = bx * cy - by * cx;
        if (Math.abs(det) < 1e-12 || !Double.isFinite(det)) return null;
        double u = (bz * cy - by * cz) / det, v = (bx * cz - bz * cx) / det;
        double depth = value(a, z) - u * value(a, x) - v * value(a, y);
        if (!Double.isFinite(u + v + depth)) return null;
        return new Plane(opposite ? f.side() ^ 1 : f.side(), quantize(u), quantize(v), quantize(depth));
    }

    private static Area area(Triangle face) {
        int z = axis(face.side()), x = (z + 1) % 3, y = (z + 2) % 3;
        var path = new Path2D.Double();
        path.moveTo(value(face.a(), x), value(face.a(), y));
        path.lineTo(value(face.b(), x), value(face.b(), y));
        path.lineTo(value(face.c(), x), value(face.c(), y));
        path.closePath();
        return new Area(path);
    }

    boolean covers(Triangle face, LittleMesh source) {
        var candidates = planes.get(plane(face, true));
        if (candidates == null || candidates.size() > MAX_CANDIDATES) return false;
        Area left = null;
        for (var candidate : candidates) {
            // A two-sided sheet is visible from both sides.
            if (candidate.source() == source) continue;
            if (left == null) left = area(face);
            left.subtract(area(candidate.face()));
            if (left.isEmpty()) return true;
        }
        return false;
    }
}

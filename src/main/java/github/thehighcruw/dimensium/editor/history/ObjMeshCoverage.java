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
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.Comparator;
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
    private final Map<Plane, Area> merged = new HashMap<>();

    void add(LittleMesh mesh) {
        merged.clear();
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

    static Area boundary(TileVisuals.Box part, int side) {
        int z = axis(side), x = (z + 1) % 3, y = (z + 2) % 3, level = side & 1;
        if (part.mesh() == null) {
            var b = part.bounds();
            if (b[z + 3 * level] != level * 16) return new Area();
            return new Area(new java.awt.geom.Rectangle2D.Double(
                    b[x] / 16d, b[y] / 16d, (b[x + 3] - b[x]) / 16d, (b[y + 3] - b[y]) / 16d));
        }
        part.prepare();
        var result = new Area();
        for (var face : part.mesh().triangles()) {
            if (face.side() == side
                    && Math.abs(value(face.a(), z) - level) < 1e-8
                    && Math.abs(value(face.b(), z) - level) < 1e-8
                    && Math.abs(value(face.c(), z) - level) < 1e-8) result.add(area(face));
        }
        return result;
    }

    private static Area union(List<Face> faces, int lo, int hi) {
        if (hi - lo == 1) return area(faces.get(lo).face());
        int mid = (lo + hi) >>> 1;
        var result = union(faces, lo, mid);
        result.add(union(faces, mid, hi));
        return result;
    }

    // The neighbour's origin is one block away along the normal. Its other two coordinates coincide.
    Area occluder(Triangle face, LittleMesh source, int offset) {
        var key = plane(face, true);
        if (key == null) return null;
        if (offset != 0) key = new Plane(key.side(), key.u(), key.v(), key.depth() + quantize(offset));
        var candidates = planes.get(key);
        if (candidates == null) return null;
        if (source == null || candidates.stream().noneMatch(f -> f.source() == source))
            return merged.computeIfAbsent(key, k -> union(candidates, 0, candidates.size()));
        var other = new ArrayList<Face>();
        for (var f : candidates) if (f.source() != source) other.add(f);
        return other.isEmpty() ? null : union(other, 0, other.size());
    }

    boolean covers(Triangle face, LittleMesh source) {
        var mask = occluder(face, source, 0);
        if (mask == null) return false;
        var remaining = area(face);
        remaining.subtract(mask);
        return remaining.isEmpty();
    }

    @Desugar
    private record Edge(double x, double y, double endX, double endY) {

        double at(double t) {
            return y + (endY - y) * ((t - x) / (endX - x));
        }
    }

    // Interpolate the original UVs, including explicit UVs from a projected or rotated model.
    private static Vertex lift(Triangle f, double u, double v) {
        int z = axis(f.side()), x = (z + 1) % 3, y = (z + 2) % 3;
        var a = f.a();
        var b = f.b();
        var c = f.c();
        double px = value(a, x),
                py = value(a, y),
                bx = value(b, x) - px,
                by = value(b, y) - py,
                cx = value(c, x) - px,
                cy = value(c, y) - py;
        double det = bx * cy - by * cx;
        double s = ((u - px) * cy - (v - py) * cx) / det, t = ((v - py) * bx - (u - px) * by) / det, r = 1 - s - t;
        int side = f.side();
        return new Vertex(
                r * a.x() + s * b.x() + t * c.x(),
                r * a.y() + s * b.y() + t * c.y(),
                r * a.z() + s * b.z() + t * c.z(),
                r * a.u(side) + s * b.u(side) + t * c.u(side),
                r * a.v(side) + s * b.v(side) + t * c.v(side));
    }

    private static void emit(List<Triangle> out, int side, Vertex a, Vertex b, Vertex c) {
        var face = Triangle.of(a, b, c);
        if (face != null) out.add((side & 1) == 0 ? new Triangle(a, c, b, side) : new Triangle(a, b, c, side));
    }

    // Decompose the remaining region into trapezoids. Even/odd edge pairs also handle holes.
    // null indicates an untouched face. An empty list indicates full occlusion.
    static List<Triangle> clip(Triangle face, Area first, Area second) {
        if (first == null && second == null) return null;
        var original = area(face);
        var left = (Area) original.clone();
        if (first != null) left.subtract(first);
        if (second != null) left.subtract(second);
        if (left.isEmpty()) return java.util.Collections.emptyList();
        if (left.equals(original)) return null;
        var edges = new ArrayList<Edge>();
        var cuts = new java.util.TreeSet<Double>();
        double[] p = new double[6];
        double x = 0, y = 0, startX = 0, startY = 0;
        for (var it = left.getPathIterator(null); !it.isDone(); it.next()) {
            int kind = it.currentSegment(p);
            if (kind == PathIterator.SEG_CLOSE) {
                p[0] = startX;
                p[1] = startY;
            } else if (kind == PathIterator.SEG_MOVETO) {
                startX = p[0];
                startY = p[1];
            }
            if (kind != PathIterator.SEG_MOVETO && x != p[0]) {
                edges.add(x < p[0] ? new Edge(x, y, p[0], p[1]) : new Edge(p[0], p[1], x, y));
            }
            x = p[0];
            y = p[1];
            cuts.add(x);
        }
        edges.sort(Comparator.comparingDouble(Edge::x));
        var active = new ArrayList<Edge>();
        var result = new ArrayList<Triangle>();
        int index = 0;
        double lo = cuts.first();
        for (double hi : cuts) {
            if (hi <= lo) continue;
            double mid = (hi + lo) * .5;
            while (index < edges.size() && edges.get(index).x() <= lo) active.add(edges.get(index++));
            active.removeIf(e -> e.endX() < hi);
            active.sort(Comparator.comparingDouble(e -> e.at(mid)));
            if ((active.size() & 1) != 0) return null;
            for (int j = 0; j < active.size(); j += 2) {
                var a = active.get(j);
                var b = active.get(j + 1);
                var p0 = lift(face, lo, a.at(lo));
                var p1 = lift(face, hi, a.at(hi));
                var p2 = lift(face, hi, b.at(hi));
                var p3 = lift(face, lo, b.at(lo));
                emit(result, face.side(), p0, p1, p2);
                emit(result, face.side(), p0, p2, p3);
                if (result.size() > 16384) return null;
            }
            lo = hi;
        }
        return result;
    }
}

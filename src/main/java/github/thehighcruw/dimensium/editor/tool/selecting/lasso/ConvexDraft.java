/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

final class ConvexDraft {

    static final int MAX_POINTS = 32;
    final List<Vec3DInt> points = new ArrayList<>();
    private final Deque<List<Vec3DInt>> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final List<Plane> planes = new ArrayList<>();
    private Vec3DInt min, max;
    int editing = -1;

    @com.github.bsideup.jabel.Desugar
    private record Plane(Vec3DDouble normal, double distance) {

        double side(double x, double y, double z) {
            return normal.x() * x + normal.y() * y + normal.z() * z - distance;
        }
    }

    void reset() {
        undo.clear();
        redo.clear();
        points.clear();
        planes.clear();
        editing = -1;
    }

    int steps(boolean forward) {
        return (forward ? redo : undo).size();
    }

    boolean hasStep(boolean forward) {
        return !(forward ? redo : undo).isEmpty();
    }

    void step(boolean forward) {
        if (!hasStep(forward)) return;
        (forward ? undo : redo).push(new ArrayList<>(points));
        points.clear();
        points.addAll((forward ? redo : undo).pop());
        rebuild();
    }

    void place(Vec3DInt p) {
        if (points.contains(p) || (editing < 0 && points.size() >= MAX_POINTS)) return;
        checkpoint();
        if (editing >= 0) points.set(editing, p);
        else points.add(p);
        rebuild();
    }

    void removePoint() {
        if (points.isEmpty()) return;
        checkpoint();
        points.remove(editing < 0 ? points.size() - 1 : editing);
        rebuild();
    }

    private void checkpoint() {
        undo.push(new ArrayList<>(points));
        if (undo.size() > 64) undo.removeLast();
        redo.clear();
    }

    private void rebuild() {
        editing = -1;
        planes.clear();
        min = Vec3DInt.MAX_VALUE;
        max = Vec3DInt.MIN_VALUE;
        List<Vec3DDouble> vertices = new ArrayList<>();
        for (Vec3DInt p : points) {
            min = min.min(p);
            max = max.max(p);
            vertices.add(p.toDouble());
        }
        for (int i = 0; i < vertices.size(); i++) {
            var a = vertices.get(i);
            for (int j = 0; j < i; j++) {
                var edge = vertices.get(j).minus(a);
                for (int k = 0; k < j; k++) {
                    var n = edge.cross(vertices.get(k).minus(a));
                    if (n.lengthSq() < 1e-10) continue;
                    n = n.normalize();
                    if (support(n, a, vertices)) {
                        planarEdges(n, vertices);
                        return;
                    }
                }
            }
        }
    }

    // Coplanar input needs the supporting lines of the polygon in its own plane as well.
    private void planarEdges(Vec3DDouble normal, List<Vec3DDouble> vertices) {
        for (int i = 0; i < vertices.size(); i++) {
            var a = vertices.get(i);
            for (int j = 0; j < i; j++)
                support(normal.cross(vertices.get(j).minus(a)).normalize(), a, vertices);
        }
    }

    private boolean support(Vec3DDouble n, Vec3DDouble a, List<Vec3DDouble> vertices) {
        double d = n.dot(a);
        boolean positive = false, negative = false;
        for (var p : vertices) {
            double side = n.dot(p) - d;
            positive |= side > 1e-6;
            negative |= side < -1e-6;
            if (positive && negative) return false;
        }
        if (!positive) include(n, d);
        if (!negative) include(n.times(-1), -d);
        return !positive && !negative;
    }

    private void include(Vec3DDouble n, double d) {
        for (Plane plane : planes)
            if (Math.abs(plane.distance - d) < 1e-6 && plane.normal.minus(n).lengthSq() < 1e-18) return;
        planes.add(new Plane(n, d));
    }

    boolean contains(int x, int y, int z) {
        for (Plane plane : planes) if (plane.side(x, y, z) > 1e-6) return false;
        return !planes.isEmpty();
    }

    boolean edge(Vec3DInt a, Vec3DInt b) {
        if (planes.isEmpty()) return true;
        Vec3DDouble first = null;
        for (var plane : planes) {
            if (Math.abs(plane.side(a.x(), a.y(), a.z())) > 1e-6 || Math.abs(plane.side(b.x(), b.y(), b.z())) > 1e-6)
                continue;
            if (first != null && Math.abs(first.dot(plane.normal)) < .999999) return true;
            first = plane.normal;
        }
        return false;
    }

    boolean ready() {
        if (planes.isEmpty()) return false;
        var size = max.minus(min).plus(1);
        return (long) size.x() * size.y() * size.z() <= 2_000_000;
    }

    void visit(java.util.function.Consumer<Vec3DInt> action) {
        if (!ready()) return;
        Vec3DInt.forEachInclusive(min, max, (x, y, z) -> {
            if (contains(x, y, z)) action.accept(Vec3DInt.from(x, y, z));
        });
    }
}

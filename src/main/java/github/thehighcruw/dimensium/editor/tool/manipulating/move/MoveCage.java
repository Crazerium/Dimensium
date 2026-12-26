/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A box split into six tetrahedra along its 0-7 diagonal. Each inverse is affine, so
 * preview and placement can sample the same source cell without iterative fitting.
 */
final class MoveCage {

    private static final int[][] ORDER = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
    private final Section[] sections = new Section[6];

    MoveCage(List<Vec3DFloat> offsets) {
        for (int i = 0; i < 6; i++) sections[i] = new Section(offsets, ORDER[i]);
    }

    boolean valid() {
        for (var s : sections) if (!(s.volume > .001f)) return false;
        return true;
    }

    static int edgeStart(int id) {
        int axis = id / 4;
        int bits = id % 4;
        int mask = (1 << axis) - 1;
        return (bits & mask) | ((bits & ~mask) << 1);
    }

    static int edgeEnd(int id) {
        return edgeStart(id) | (1 << (id / 4));
    }

    static List<Vec3DFloat> stretch(List<Vec3DFloat> initial, int handle, boolean edge, Vec3DFloat delta) {
        var next = new ArrayList<>(initial.isEmpty() ? Collections.nCopies(8, Vec3DFloat.ZERO) : initial);
        int start = edge ? edgeStart(handle) : handle;
        next.set(start, next.get(start).plus(delta));
        if (edge) {
            int end = edgeEnd(handle);
            next.set(end, next.get(end).plus(delta));
        }
        if (!new MoveCage(next).valid()) return initial;
        if (next.stream().allMatch(v -> v.lengthSq() < 1e-12f)) return Collections.emptyList();
        return Collections.unmodifiableList(next);
    }

    private static Vec3DFloat vertex(List<Vec3DFloat> offsets, int i) {
        return offsets.get(i).plus(Vec3DFloat.from(i & 1, i >> 1 & 1, i >> 2 & 1));
    }

    boolean inverse(float x, float y, float z, float[] out) {
        for (var s : sections) if (s.sample(x, y, z, out)) return true;
        return false;
    }

    private static final class Section {

        final Vec3DFloat origin, u, v, w;
        final float volume;
        final int[] axis;

        Section(List<Vec3DFloat> offsets, int[] order) {
            axis = order;
            origin = vertex(offsets, 0);
            var p = vertex(offsets, 1 << axis[0]);
            var q = vertex(offsets, 7 ^ (1 << axis[2]));
            var a = p.minus(origin);
            var b = q.minus(p);
            var c = vertex(offsets, 7).minus(q);
            float det = a.dot(b.cross(c));
            volume = axis[1] == (axis[0] + 1) % 3 ? det : -det;
            float denom = det == 0 ? 1 : det;
            u = b.cross(c).divide(denom);
            v = c.cross(a).divide(denom);
            w = a.cross(b).divide(denom);
        }

        private static float dot(Vec3DFloat row, float x, float y, float z) {
            return row.x() * x + row.y() * y + row.z() * z;
        }

        boolean sample(float x, float y, float z, float[] out) {
            x -= origin.x();
            y -= origin.y();
            z -= origin.z();
            float a = dot(u, x, y, z), b = dot(v, x, y, z), c = dot(w, x, y, z);
            if (a >= 1 || c < 0 || b > a + .000001f || c > b + .000001f) return false;
            out[axis[0]] = a;
            out[axis[1]] = b;
            out[axis[2]] = c;
            return true;
        }
    }
}

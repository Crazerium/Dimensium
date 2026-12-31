/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.List;

/** Inverse samples in clipboard space. Empty regions of sparse volumes never enter the inner loop. */
final class PasteSampling {

    interface Sink {

        void place(int x, int y, int z, long source);
    }

    private static final class Axis {

        final int[] source, start, end;

        Axis(int size, int count, float scale) {
            source = new int[count];
            start = new int[size];
            end = new int[size];
            for (int i = 0; i < count; i++) {
                int n = TransformPivot.sourceIndex(i, scale, size);
                source[i] = n;
                if (end[n] == 0) start[n] = i;
                end[n] = i + 1;
            }
        }
    }

    private final Axis x, y, z;
    private final Mat3DFloat r;
    private final Vec3DFloat center, output, factors;

    PasteSampling(Vec3DInt size, Vec3DFloat scale, Vec3DFloat center, Mat3DFloat rotation) {
        this(size, scale, center, rotation, false);
    }

    PasteSampling(Vec3DInt size, Vec3DFloat scale, Vec3DFloat output, Mat3DFloat rotation, boolean world) {
        this.output = output;
        // In world mode the inverse transform is R^T * S^-1, so leave the local grid unscaled.
        world = world && rotation != null;
        factors = world ? scale : Vec3DFloat.ONE;
        center = world ? size.toFloat().times(.5f) : output;
        r = rotation;
        var local = world ? Vec3DFloat.ONE : scale;
        x = new Axis(size.x(), (int) (center.x() * 2), local.x());
        y = new Axis(size.y(), (int) (center.y() * 2), local.y());
        z = new Axis(size.z(), (int) (center.z() * 2), local.z());
    }

    void sample(List<ClipboardBlock> rows, Sink sink) {
        if (r != null) {
            var extent = extent(center.x(), center.y(), center.z());
            // Dense volumes are cheaper to scan in one pass. Very long diagonal lines are
            // sparse in the rotated bounding box even if their source volume was full.
            if (extent.x() * extent.y() * extent.z() <= rows.size()) {
                scan(0, 0, 0, x.source.length, y.source.length, z.source.length, sink);
                return;
            }
        }
        for (var row : rows) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            var p = row.offset();
            if (p.x() < 0
                    || p.y() < 0
                    || p.z() < 0
                    || p.x() >= x.end.length
                    || p.y() >= y.end.length
                    || p.z() >= z.end.length) continue;
            int a = p.x(), b = p.y(), c = p.z();
            if (x.end[a] == 0 || y.end[b] == 0 || z.end[c] == 0) continue;
            if (r == null) {
                long key = SelectionState.clipboardKey(p);
                for (int i = x.start[a]; i < x.end[a]; i++)
                    for (int j = y.start[b]; j < y.end[b]; j++)
                        for (int k = z.start[c]; k < z.end[c]; k++) sink.place(i, j, k, key);
            } else scan(x.start[a], y.start[b], z.start[c], x.end[a], y.end[b], z.end[c], sink);
        }
    }

    private Vec3DFloat extent(float a, float b, float c) {
        return Vec3DFloat.from(
                        Math.abs(r.r00()) * a + Math.abs(r.r01()) * b + Math.abs(r.r02()) * c,
                        Math.abs(r.r10()) * a + Math.abs(r.r11()) * b + Math.abs(r.r12()) * c,
                        Math.abs(r.r20()) * a + Math.abs(r.r21()) * b + Math.abs(r.r22()) * c)
                .times(factors.abs());
    }

    private void scan(int a, int b, int c, int u, int v, int w, Sink sink) {
        float cx = center.x(), cy = center.y(), cz = center.z();
        var mid = r.mul(Vec3DFloat.from((a + u) * .5f - cx, (b + v) * .5f - cy, (c + w) * .5f - cz))
                .times(factors)
                .plus(output);
        var radius = extent((u - a) * .5f, (v - b) * .5f, (w - c) * .5f);
        // Round outward so centers on a boundary are decided by the inverse test alone.
        var low = mid.minus(radius).plus(.499f).floor();
        var high = mid.plus(radius).plus(.501f).floor();
        for (int i = low.x(); i < high.x(); i++) {
            float dx = (i + .5f - output.x()) / factors.x();
            for (int j = low.y(); j < high.y(); j++) {
                if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                float dy = (j + .5f - output.y()) / factors.y();
                float xx = r.r00() * dx + r.r10() * dy,
                        yy = r.r01() * dx + r.r11() * dy,
                        zz = r.r02() * dx + r.r12() * dy;
                for (int k = low.z(); k < high.z(); k++) {
                    float dz = (k + .5f - output.z()) / factors.z();
                    float sx = xx + r.r20() * dz + cx, sy = yy + r.r21() * dz + cy, sz = zz + r.r22() * dz + cz;
                    if (sx < a || sy < b || sz < c || sx >= u || sy >= v || sz >= w) continue;
                    sink.place(
                            i,
                            j,
                            k,
                            SelectionState.clipboardKey(x.source[(int) sx], y.source[(int) sy], z.source[(int) sz]));
                }
            }
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;

/** Isometric thumbnails for articulated clips, built off-thread using the same pose matrices as routes. */
final class ReelPartCover {

    private static final int[][] FACES = {
        {0, 4, 6, 2}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}
    };

    private ReelPartCover() {}

    private static final class Face {

        final Path2D.Double path = new Path2D.Double();
        final Color color;
        double depth;

        Face(Color color) {
            this.color = color;
        }
    }

    private static void transform(double[] v, float[] pose, double[] m, double[] p) {
        if (pose == null) return;
        double x = v[0] - p[0], y = v[1] - p[1], z = v[2] - p[2];
        for (int i = 0; i < 3; i++) v[i] = p[i] + pose[i] + m[i] * x + m[3 + i] * y + m[6 + i] * z;
    }

    static BufferedImage draw(Reel a, int[] colors, int pixels, long ticks, int turn) {
        var faces = new ArrayList<Face>();
        var cells = a.frames.get(a.frame(ticks, false)).cells;
        var owners = ReelPart.owners(a);
        int groups = a.tracks().size() + 1;
        double[][] matrices = new double[groups][], pivots = new double[groups][];
        float[][] poses = new float[groups][];
        for (int i = 0; i < groups; i++) {
            var part = i == 0 ? null : a.tracks().get(i - 1);
            poses[i] = i == 0 ? ReelPose.sample(a, ticks) : part.sample(ticks, a.duration());
            pivots[i] = i == 0 ? new double[] {a.w * .5, a.h * .5, a.d * .5} : part.centre(a);
            matrices[i] = ReelPose.axes(poses[i], 0);
        }
        double radius = Math.max(a.w + a.d, (a.w + a.d) * .5 + a.h);
        double[][] points = new double[8][3];
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] == 0) continue;
            int part = owners[i];
            for (int j = 0; j < 8; j++) {
                var v = points[j];
                v[0] = i % a.w + (j & 1);
                v[1] = i / (a.w * a.d) + ((j >> 1) & 1);
                v[2] = i / a.w % a.d + (j >> 2);
                if (part > 0) transform(v, poses[part], matrices[part], pivots[part]);
                transform(v, poses[0], matrices[0], pivots[0]);
                double x = v[0] - pivots[0][0], y = v[1] - pivots[0][1], z = v[2] - pivots[0][2];
                for (int k = 0; k < (turn & 3); k++) {
                    double tmp = x;
                    x = -z;
                    z = tmp;
                }
                v[0] = 2 * (x - z);
                v[1] = x + z - 2 * y;
                v[2] = x + y + z;
                radius = Math.max(radius, Math.max(Math.abs(v[0]), Math.abs(v[1])));
            }
            var base = new Color(colors[cells[i]]);
            for (int side = 0; side < FACES.length; side++) {
                int axis = side / 2;
                int stride = axis == 0 ? 1 : axis == 1 ? a.w * a.d : a.w;
                int width = axis == 0 ? a.w : axis == 1 ? a.h : a.d;
                int coord = i / stride % width;
                int delta = (side & 1) == 0 ? -1 : 1;
                int neighbor = i + delta * stride;
                if (coord + delta >= 0 && coord + delta < width && cells[neighbor] != 0 && owners[neighbor] == part)
                    continue;
                var f = FACES[side];
                var p = points[f[0]];
                var q = points[f[1]];
                var s = points[f[3]];
                if ((q[0] - p[0]) * (s[1] - p[1]) >= (q[1] - p[1]) * (s[0] - p[0])) continue;
                double light = Math.abs(q[1] - p[1]) + Math.abs(s[1] - p[1]);
                var face = new Face(
                        light < 2.5
                                ? base
                                : p[0] + points[f[2]][0] < 0
                                        ? base.darker()
                                        : base.darker().darker());
                face.path.moveTo(p[0], p[1]);
                for (int corner : f) {
                    var v = points[corner];
                    face.path.lineTo(v[0], v[1]);
                    face.depth += v[2];
                }
                face.path.closePath();
                faces.add(face);
            }
        }
        faces.sort(Comparator.comparingDouble(face -> face.depth));
        var image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(pixels * .5, pixels * .5);
            double scale = pixels * .45 / radius;
            g.scale(scale, scale);
            for (var f : faces) {
                g.setColor(f.color);
                g.fill(f.path);
            }
        } finally {
            g.dispose();
        }
        return image;
    }
}

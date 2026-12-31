/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.util.Arrays;

/** Keyed visual transforms, in blocks, degrees and scale factors, around the frame centre. */
final class ReelPose {

    private static final float[] IDENTITY = {0, 0, 0, 0, 0, 0, 1, 1, 1};

    private ReelPose() {}

    static boolean valid(float[] pose) {
        if (pose == null) return true;
        if (pose.length != 9) return false;
        for (int i = 0; i < 9; i++) {
            if (!Float.isFinite(pose[i])) return false;
            if (i < 3 ? Math.abs(pose[i]) > 256 : i < 6 ? Math.abs(pose[i]) > 3600 : pose[i] < .01f || pose[i] > 32)
                return false;
        }
        return true;
    }

    static float[] stored(float[] values) {
        return values == null || Arrays.equals(values, IDENTITY) ? null : values.clone();
    }

    static float[] identity() {
        return IDENTITY.clone();
    }

    // Columns of Rz * Ry * Rx * Scale rotated to the nearest route quadrant.
    static double[] axes(float[] pose, int turn) {
        if (pose == null) pose = identity();
        double[] matrix = new double[9];
        for (int col = 0; col < 3; col++) {
            matrix[col * 3 + col] = pose[6 + col];
            for (int axis = 0; axis < 3; axis++) {
                int a = col * 3 + (axis + 1) % 3, b = col * 3 + (axis + 2) % 3;
                double rad = Math.toRadians(pose[3 + axis]), x = matrix[a], y = matrix[b];
                matrix[a] = x * Math.cos(rad) - y * Math.sin(rad);
                matrix[b] = x * Math.sin(rad) + y * Math.cos(rad);
            }
            for (int j = 0; j < turn; j++) {
                double x = matrix[col * 3];
                matrix[col * 3] = matrix[col * 3 + 2];
                matrix[col * 3 + 2] = -x;
            }
        }
        return matrix;
    }

    static double weight(int mode, double t) {
        return switch (mode) {
            case 0 -> 0;
            case 1 -> t;
            case 2 -> t * t;
            case 3 -> t * (2 - t);
            case 4 -> t < .5 ? 2 * t * t : 1 - 2 * (1 - t) * (1 - t);
            default -> throw new IllegalArgumentException("Unknown interpolation");
        };
    }

    static float[] sample(Reel data, double elapsed) {
        int duration = data.duration();
        double t = elapsed - Math.floor(elapsed / duration) * duration;
        for (int key = 0; key < data.frames.size(); key++) {
            var f = data.frames.get(key);
            if (t >= f.ticks) {
                t -= f.ticks;
                continue;
            }
            float[] a = f.pose, b = data.frames.get((key + 1) % data.frames.size()).pose;
            if (a == null && b == null) return null;
            return between(a, b, weight(f.blend, t / f.ticks));
        }
        return null;
    }

    static float[] between(float[] a, float[] b, double w) {
        if (a == null) a = IDENTITY;
        if (b == null) b = IDENTITY;
        var result = new float[9];
        // Unwrapped angles permit a complete turn.
        for (int i = 0; i < 9; i++) result[i] = (float) (a[i] + (b[i] - a[i]) * w);
        return result;
    }
}

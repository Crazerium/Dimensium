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
            if (a == null) a = IDENTITY;
            if (b == null) b = IDENTITY;
            double w = weight(f.blend, t / f.ticks);
            var result = new float[9];
            // Keep unwrapped angles so a 0 -> 360 key produces a complete turn.
            for (int i = 0; i < 9; i++) result[i] = (float) (a[i] + (b[i] - a[i]) * w);
            return result;
        }
        return null;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.util.ArrayList;
import java.util.List;

/** Closed Catmull-Rom route with an arc-length table for approximately constant speed. */
final class ReelCurve {

    private final List<double[]> points;
    private final double[] distances;
    private static final int SAMPLES = 32;

    ReelCurve(List<double[]> vertices) {
        if (vertices.size() < 2 || vertices.size() > 128)
            throw new IllegalArgumentException("Use 2 to 128 path points");
        points = new ArrayList<>(vertices);
        distances = new double[points.size() * SAMPLES + 1];
        var prior = sample(0);
        for (int i = 1; i < distances.length; i++) {
            var next = sample((double) i / SAMPLES);
            double sum = 0;
            for (int axis = 0; axis < 3; axis++) sum += Math.pow(next[axis] - prior[axis], 2);
            distances[i] = distances[i - 1] + Math.sqrt(sum);
            prior = next;
        }
        if (!(length() > .01)) throw new IllegalArgumentException("Path has no length");
    }

    private double[] sample(double position) {
        int i = (int) position;
        double t = position - i;
        int n = points.size();
        var a = points.get((i + n - 1) % n);
        var b = points.get(i % n);
        var c = points.get((i + 1) % n);
        var d = points.get((i + 2) % n);
        double[] result = new double[3];
        for (int k = 0; k < 3; k++) {
            double m = (c[k] - a[k]) * .5, l = (d[k] - b[k]) * .5;
            result[k] = b[k] + t * (m + t * (3 * (c[k] - b[k]) - 2 * m - l + t * (2 * (b[k] - c[k]) + m + l)));
        }
        return result;
    }

    private double length() {
        return distances[distances.length - 1];
    }

    double[] at(double time) {
        double target = (time - Math.floor(time)) * length();
        int i = java.util.Arrays.binarySearch(distances, target);
        if (i >= 0) return sample((double) i / SAMPLES);
        i = Math.min(distances.length - 1, -i - 1);
        double f = (target - distances[i - 1]) / (distances[i] - distances[i - 1]);
        return sample((i - 1 + f) / SAMPLES);
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

/** The visible face of an axis-aligned selection. The upper bound is exclusive. */
@com.github.bsideup.jabel.Desugar
public record BoxFace(int axis, int sign, Vec3DDouble center) {

    public static BoxFace hit(Vec3DDouble origin, Vec3DDouble direction, Vec3DInt min, Vec3DInt size) {
        double[] o = {origin.x(), origin.y(), origin.z()}, d = {direction.x(), direction.y(), direction.z()};
        double near = Double.NEGATIVE_INFINITY, far = Double.POSITIVE_INFINITY;
        int in = -1, out = -1;
        for (int i = 0; i < 3; i++) {
            int low = min.get(i), high = low + size.get(i);
            if (Math.abs(d[i]) < 1e-9) {
                if (o[i] < low || o[i] > high) return null;
                continue;
            }
            double a = (low - o[i]) / d[i], b = (high - o[i]) / d[i];
            if (Math.min(a, b) > near) {
                near = Math.min(a, b);
                in = i;
            }
            if (Math.max(a, b) < far) {
                far = Math.max(a, b);
                out = i;
            }
            if (near > far) return null;
        }
        if (far < 0 || out < 0 || in < 0) return null;
        int axis = near < 0 ? out : in;
        int sign = (d[axis] > 0 ? 1 : -1) * (near < 0 ? 1 : -1);
        Vec3DDouble mid = min.toDouble().plus(size.toDouble().times(.5));
        return new BoxFace(
                axis,
                sign,
                mid.plus(Vec3DInt.ZERO
                        .withAxis(axis, sign * size.get(axis))
                        .toDouble()
                        .times(.5)));
    }
}

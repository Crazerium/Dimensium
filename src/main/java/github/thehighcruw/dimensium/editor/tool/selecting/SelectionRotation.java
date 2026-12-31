/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

/** Integer shears preserve distinct source cells even at oblique angles. */
final class SelectionRotation {

    private final Turn x, y, z;
    private final Vec3DInt origin, shift;
    final Mat3DFloat matrix;

    SelectionRotation(Vec3DDouble center, Vec3DFloat angles) {
        x = new Turn(angles.x());
        y = new Turn(angles.y());
        z = new Turn(angles.z());
        matrix = Mat3DFloat.fromEulerDeg(angles.x(), angles.y(), angles.z());
        var pivot = center.plus(-.5);
        origin = pivot.round();
        var fraction = pivot.minus(origin.toDouble()).toFloat();
        shift = origin.plus(fraction.minus(matrix.mul(fraction))
                .plus(Vec3DFloat.from(.00001f))
                .round());
    }

    Vec3DInt rotate(Vec3DInt pos) {
        var p = pos.minus(origin);
        p = x.apply(p, 1, 2);
        p = y.apply(p, 2, 0);
        return z.apply(p, 0, 1).plus(shift);
    }

    private static final class Turn {

        private final int quarter;
        private final double tangent, sine;

        Turn(float degrees) {
            int turns = Math.round(degrees / 90);
            quarter = turns & 3;
            double remainder = Math.toRadians(degrees - turns * 90.0);
            tangent = Math.tan(.5 * remainder);
            sine = Math.sin(remainder);
        }

        Vec3DInt apply(Vec3DInt p, int a, int b) {
            if (quarter == 0 && sine == 0) return p;
            int u = p.get(a), v = p.get(b);
            for (int i = 0; i < quarter; i++) {
                int old = u;
                u = -v;
                v = old;
            }
            u -= (int) Math.round(tangent * v);
            v += (int) Math.round(sine * u);
            u -= (int) Math.round(tangent * v);
            return p.withAxis(a, u).withAxis(b, v);
        }
    }
}

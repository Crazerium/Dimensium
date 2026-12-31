/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import static org.junit.Assert.assertEquals;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class LassoDepthTest {

    @Test
    public void depthCountsSurfaceAndGapsInBothDirections() {
        for (int sign : new int[] {-1, 1}) {
            var limit = new LassoComputer.DepthLimit(Vec3DDouble.from(0, 0, sign), 8);
            for (int i = 15; i >= 0; i--) {
                if (i != 4) limit.add(Vec3DInt.from(-6, 9, sign * i));
            }
            for (int i = 0; i < 16; i++) {
                if (i != 4) assertEquals(i < 8, limit.includes(Vec3DInt.from(-6, 9, sign * i)));
            }
        }
    }

    @Test
    public void obliqueAndTopViewsKeepSeparateColumns() {
        for (int dx : new int[] {0, 1}) {
            var limit = new LassoComputer.DepthLimit(Vec3DDouble.from(dx, -1, 0), 1);
            limit.add(Vec3DInt.from(0, 10, -2));
            var behind = Vec3DInt.from(dx, 9, -2);
            var beside = Vec3DInt.from(dx, 9, -1);
            limit.add(behind);
            limit.add(beside);
            assertEquals(false, limit.includes(behind));
            assertEquals(true, limit.includes(beside));
        }
    }
}

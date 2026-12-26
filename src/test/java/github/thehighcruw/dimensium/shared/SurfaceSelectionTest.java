/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class SurfaceSelectionTest {

    @Test
    public void onlyTangentsBelongToHitFace() {
        for (int side = 0; side < 6; side++) {
            int normal = new int[] {1, 1, 2, 2, 0, 0}[side];
            for (int axis = 0; axis < 3; axis++)
                org.junit.Assert.assertEquals(
                        axis != normal, SelectionState.inFacePlane(Vec3DInt.ZERO.withAxis(axis, 1), side));
            org.junit.Assert.assertFalse(SelectionState.inFacePlane(Vec3DInt.from(1, 1, 1), side));
        }
    }
}

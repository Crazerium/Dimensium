/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.gradient;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class GradientToolStateTest {

    private final GradientToolState state = new GradientToolState();

    @Test
    public void planeFollowsArrowWithUnclampedDistance() {
        state.gradientPos1 = Vec3DInt.from(7, 40, -8);
        state.gradientPos2 = Vec3DInt.from(-1, 40, -2);
        assertEquals(0, state.fraction(state.gradientPos1), 1e-8);
        assertEquals(1, state.fraction(state.gradientPos2), 1e-8);
        assertEquals(0.5, state.fraction(Vec3DInt.from(3, 60, -5)), 1e-8);
        assertEquals(-1, state.fraction(Vec3DInt.from(15, 40, -14)), 1e-8);
    }

    @Test
    public void sphereUsesStartAsCenterAndEndAsRadius() {
        state.gradientShape = GradientToolState.GradientShape.SPHERE;
        state.gradientPos1 = Vec3DInt.from(10, 30, -6);
        state.gradientPos2 = Vec3DInt.from(10, 34, -6);
        assertEquals(0.5, state.fraction(Vec3DInt.from(8, 30, -6)), 1e-8);
        assertEquals(2, state.fraction(Vec3DInt.from(10, 30, 2)), 1e-8);
        state.gradientPos2 = state.gradientPos1;
        assertEquals(0, state.fraction(Vec3DInt.ZERO), 1e-8);
    }
}

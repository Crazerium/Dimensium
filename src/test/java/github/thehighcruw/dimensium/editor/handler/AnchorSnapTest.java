/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo.Axis;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import org.junit.Test;

public class AnchorSnapTest {

    private static final Vec3DFloat BASE = Vec3DFloat.from(0, 0, 90);

    @Test
    public void worldXTurnsTheAlreadyRotatedObject() {
        // The object's X direction now points up. Turning around world X sends it toward +Z.
        assertDirection(AnchorSnap.rotate(BASE, Axis.X, 90, true), 0, 0, 1);
    }

    @Test
    public void localXPreservesTheObjectsXDirection() {
        assertDirection(AnchorSnap.rotate(BASE, Axis.X, 90, false), 0, 1, 0);
    }

    @Test
    public void noDragPreservesTheOriginalAngles() {
        assertSame(BASE, AnchorSnap.rotate(BASE, Axis.Y, 0, true));
        assertSame(BASE, AnchorSnap.rotate(BASE, Axis.NONE, 45, false));
    }

    private static void assertDirection(Vec3DFloat angles, float x, float y, float z) {
        Vec3DFloat direction =
                Mat3DFloat.fromEulerDeg(angles.x(), angles.y(), angles.z()).mul(Vec3DFloat.from(1, 0, 0));
        assertEquals(x, direction.x(), 0.0001f);
        assertEquals(y, direction.y(), 0.0001f);
        assertEquals(z, direction.z(), 0.0001f);
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class CameraTargetTest {

    @Test
    public void pasteTouchesTheTargetFaceWithoutOverwritingIt() {
        Vec3DInt block = Vec3DInt.from(-7, 42, 0), size = Vec3DInt.from(4, 3, 5);
        assertEquals(Vec3DInt.from(-9, 39, -2), CameraTarget.againstFace(block, size, 0));
        assertEquals(Vec3DInt.from(-9, 43, -2), CameraTarget.againstFace(block, size, 1));
        assertEquals(Vec3DInt.from(-9, 41, -5), CameraTarget.againstFace(block, size, 2));
        assertEquals(Vec3DInt.from(-9, 41, 1), CameraTarget.againstFace(block, size, 3));
        assertEquals(Vec3DInt.from(-11, 41, -2), CameraTarget.againstFace(block, size, 4));
        assertEquals(Vec3DInt.from(-6, 41, -2), CameraTarget.againstFace(block, size, 5));
    }

    @Test
    public void allCornersFitInANarrowViewportAtAnObliqueAngle() {
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(37, -58);
        double distance = CameraTarget.fitDistance(Vec3DDouble.from(18, 8, 41), basis, 0.32, 0.65);
        for (int x : new int[] {-18, 18})
            for (int y : new int[] {-8, 8})
                for (int z : new int[] {-41, 41}) {
                    Vec3DDouble corner = Vec3DDouble.from(x, y, z);
                    double depth = distance + corner.dot(basis[0]);
                    assertTrue(Math.abs(corner.dot(basis[1])) < depth * 0.32);
                    assertTrue(Math.abs(corner.dot(basis[2])) < depth * 0.65);
                }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.assertArrayEquals;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import org.junit.Test;

public class TranslationGizmoTest {

    @Test
    public void choosesCameraSideInLocalAxesButRespectsExplicitFaceHandles() {
        boolean old = DimensiumConfig.arrowsFaceCamera;
        try {
            DimensiumConfig.arrowsFaceCamera = true;
            var gizmo = new TranslationGizmo();
            var eye = Vec3DDouble.from(-2, 3, -4);
            gizmo.faceCamera(eye, Mat3DFloat.fromEulerDeg(0, 0, 0));
            assertArrayEquals(new float[] {-1, 1, -1}, gizmo.axisFlip, 0);
            gizmo.faceCamera(eye, Mat3DFloat.fromEulerDeg(0, 0, 90));
            assertArrayEquals(new float[] {1, 1, -1}, gizmo.axisFlip, 0);
            var fixed = new TranslationGizmo(false);
            fixed.axisFlip[1] = -1;
            fixed.faceCamera(eye, Mat3DFloat.fromEulerDeg(0, 0, 0));
            assertArrayEquals(new float[] {1, -1, 1}, fixed.axisFlip, 0);
            DimensiumConfig.arrowsFaceCamera = false;
            gizmo.faceCamera(eye, Mat3DFloat.fromEulerDeg(0, 0, 0));
            assertArrayEquals(new float[] {1, 1, 1}, gizmo.axisFlip, 0);
        } finally {
            DimensiumConfig.arrowsFaceCamera = old;
        }
    }
}

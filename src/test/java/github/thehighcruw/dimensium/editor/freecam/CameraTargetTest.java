/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.BoundingBox;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Collections;
import org.junit.Test;

public class CameraTargetTest {

    @Test
    public void fixedViewsReverseAndTurnWhileLookingDown() {
        assertArrayEquals(
                new float[] {90, 90}, CameraTarget.viewAngles(org.lwjgl.input.Keyboard.KEY_NUMPAD7, false, 80, 40), 0);
        assertArrayEquals(
                new float[] {180, 90}, CameraTarget.viewAngles(org.lwjgl.input.Keyboard.KEY_NUMPAD6, false, 90, 90), 0);
        assertArrayEquals(
                new float[] {180, 0}, CameraTarget.viewAngles(org.lwjgl.input.Keyboard.KEY_NUMPAD1, true, 90, 90), 0);
        assertArrayEquals(
                new float[] {217, -45},
                CameraTarget.viewAngles(org.lwjgl.input.Keyboard.KEY_NUMPAD9, false, 37, 45),
                0);
        assertNull(CameraTarget.viewAngles(org.lwjgl.input.Keyboard.KEY_D, false, 90, 90));
    }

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

    @Test
    public void frameIncludesEverySelectionAndThePendingBox() {
        SelectionState sel = new SelectionState();
        Vec3DInt left = Vec3DInt.from(-17, 1, -8), right = Vec3DInt.from(5, 40, 12);
        sel.applyOp(Collections.singleton(SelectionState.pack(left)), BooleanOp.ADD);
        sel.applyOp(Collections.singleton(SelectionState.pack(right)), BooleanOp.ADD);
        assertEquals(BoundingBox.from(left, right), CameraTarget.selectionBounds(sel, Vec3DInt.ZERO));
        sel.pendingPos = Vec3DInt.from(-25, 30, 3);
        sel.pendingPos1 = true;
        Vec3DInt cursor = Vec3DInt.from(1, 100, -1);
        BoundingBox union = BoundingBox.from(Vec3DInt.from(-25, 1, -8), Vec3DInt.from(5, 100, 12));
        assertEquals(union, CameraTarget.selectionBounds(sel, cursor));
        sel.boxConfirmed = true;
        sel.pendingPos1 = false;
        sel.pendingPos2 = cursor;
        assertEquals(union, CameraTarget.selectionBounds(sel, Vec3DInt.ZERO));
    }

    @Test
    public void measurementFallbackUsesTheForwardRayAndBuildHeight() {
        var eye = Vec3DDouble.from(-0.2, 70.5, 2.1);
        assertEquals(Vec3DInt.from(-1, 70, 22), CameraTarget.inFront(eye, FreecamUtils.cameraBasis(0, 0)[0], 20));
        assertEquals(Vec3DInt.from(-21, 70, 2), CameraTarget.inFront(eye, FreecamUtils.cameraBasis(90, 0)[0], 20));
        assertEquals(
                255,
                CameraTarget.inFront(eye, FreecamUtils.cameraBasis(0, -90)[0], 500)
                        .y());
    }
}

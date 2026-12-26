/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class MirrorOriginTest {

    @Test
    public void betweenBlocksSwapsAdjacentBlocksEvenAtNegativeCoordinates() {
        var plane = Vec3DInt.from(-4, 121, 0);
        var left = Vec3DInt.from(-3, 60, -1);
        var right = Vec3DInt.from(-2, 60, 0);
        assertEquals(right, MirrorOrigin.reflectPlane(left, plane, 7));
        assertEquals(left, MirrorOrigin.reflectPlane(right, plane, 7));
    }

    @Test
    public void reflectionAroundNegativeOriginIsReversibleOnEveryAxis() {
        var pos = Vec3DInt.from(3, 60, -2);
        var origin = Vec3DInt.from(-4, 62, 3);
        assertEquals(Vec3DInt.from(-11, 64, 8), MirrorOrigin.reflect(pos, origin, 7));
        for (int mask = 0; mask < 8; mask++) {
            var reflected = MirrorOrigin.reflect(pos, origin, mask);
            assertEquals(pos, MirrorOrigin.reflect(reflected, origin, mask));
            assertEquals(origin, MirrorOrigin.reflect(origin, origin, mask));
        }
    }

    @Test
    public void mirrorsReuseTheSourceSnapshotButRemainSeparateCopies() {
        int[] original = {14, 2, 91, 16};
        var reflected = MirrorOrigin.reflectedMaterial(original, 7, 3);
        assertArrayEquals(new int[] {14, 2, 91, 19, 3}, reflected);
        int[] normal = {1, 2, 3, 14, 2, 91, 16};
        int[] mirrored = {2, 2, 3, 14, 2, 91, 19, 3};
        var handles = java.util.Collections.singleton(91);
        assertTrue(TileTransform.validHandles(handles, java.util.Arrays.asList(normal, mirrored), true, false));
        assertFalse(
                TileTransform.validHandles(handles, java.util.Arrays.asList(normal, mirrored, mirrored), true, false));
        var guard = SourceGuard.expect(mirrored, new SelectionState.BlockData(null, 0, 39));
        assertTrue(SourceGuard.guarded(guard));
        assertEquals(39, guard[8]);
        assertEquals(1, guard[9]);
        assertArrayEquals(mirrored, SourceGuard.placement(guard));
    }
}

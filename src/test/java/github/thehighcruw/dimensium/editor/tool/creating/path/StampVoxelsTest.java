/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class StampVoxelsTest {

    @Test
    public void scaledVolumesMeetWithoutGapsOrDuplicates() {
        for (float x : new float[] {2, -2}) {
            var result = new java.util.HashSet<Vec3DInt>();
            var stamp = new StampVoxels(
                    new StampVoxels.Budget(),
                    Vec3DInt.ZERO,
                    Vec3DFloat.ZERO,
                    Mat3DFloat.IDENTITY,
                    Vec3DFloat.from(x, 3, 4));
            for (int i = 0; i < 4; i++) stamp.cell(Vec3DFloat.from(i, 0, 0), false, pos -> assertTrue(result.add(pos)));
            assertEquals(96, result.size());
            for (int i = 0; i < 8; i++) assertTrue(result.contains(Vec3DInt.from(x > 0 ? i : i - 6, 0, 0)));
        }
    }

    @Test
    public void nbtCellIsNeverMultiplied() {
        var result = new java.util.ArrayList<Vec3DInt>();
        var stamp = new StampVoxels(
                new StampVoxels.Budget(),
                Vec3DInt.ZERO,
                Vec3DFloat.from(0, 3, 0),
                Mat3DFloat.fromEulerDeg(0, 45, 0),
                Vec3DFloat.from(256));
        stamp.cell(Vec3DFloat.ZERO, true, result::add);
        assertEquals(java.util.Collections.singletonList(Vec3DInt.from(0, 3, 0)), result);
    }

    @Test(expected = StampVoxels.Limit.class)
    public void oversizedRotationStopsBeforeEmitting() {
        var stamp = new StampVoxels(
                new StampVoxels.Budget(),
                Vec3DInt.ZERO,
                Vec3DFloat.ZERO,
                Mat3DFloat.fromEulerDeg(30, 45, 60),
                Vec3DFloat.from(4096));
        stamp.cell(Vec3DFloat.ZERO, false, pos -> fail());
    }

    @Test
    public void spacingIncludesHeightAndRotation() {
        var t = new PathStampOptions.Transform(
                Mat3DFloat.fromEulerDeg(0, 90, 0), Vec3DFloat.from(1, 2, 3), Vec3DFloat.ZERO);
        var size = Vec3DInt.from(4, 6, 7);
        assertEquals(21, StampVoxels.length(size, t, Vec3DFloat.from(1, 0, 0)), .001);
        assertEquals(12, StampVoxels.length(size, t, Vec3DFloat.from(0, 1, 0)), .001);
    }

    @Test
    public void flattenedAxisKeepsTheOtherTwoDimensions() {
        var result = new java.util.HashSet<Vec3DInt>();
        var sampler = new StampVoxels(
                new StampVoxels.Budget(),
                Vec3DInt.ZERO,
                Vec3DFloat.ZERO,
                Mat3DFloat.IDENTITY,
                Vec3DFloat.from(0, 4, 3));
        sampler.cell(Vec3DFloat.ZERO, false, result::add);
        assertEquals(12, result.size());
    }

    @Test
    public void pathRetriesAWholeInstanceWithoutLeavingPartialBlocks() {
        var out = new java.util.HashMap<Long, int[]>();
        var first = new int[] {1, 0, 21, 0, 1};
        out.put(2L, first);
        var part = new java.util.HashMap<Long, int[]>();
        part.put(1L, new int[] {1, 0});
        part.put(2L, new int[] {2, 0});
        var usage = new BlueprintUsage.Batch();
        assertFalse(PathMath.appendInstance(out, part, usage, 2, "arch"));
        assertEquals(1, out.size());
        assertSame(first, out.get(2L));
        part.put(3L, part.remove(2L));
        assertTrue(PathMath.appendInstance(out, part, usage, 2, "arch"));
        assertEquals(3, out.size());
    }
}

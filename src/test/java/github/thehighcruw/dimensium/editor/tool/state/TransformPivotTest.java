/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import org.junit.Test;

public class TransformPivotTest {

    @Test
    public void scalingAfterRotationStretchesTheWorldAxisAndKeepsSeparateSourceCells() {
        Vec3DInt size = Vec3DInt.from(2, 2, 2);
        var rows = new ArrayList<ClipboardBlock>();
        for (int i = 0; i < 2; i++)
            for (int j = 0; j < 2; j++)
                for (int k = 0; k < 2; k++) rows.add(new ClipboardBlock(Vec3DInt.from(i, j, k), "minecraft:stone", 0));
        var rotation = Mat3DFloat.fromEulerDeg(0, 0, 90);
        for (int sign : new int[] {1, -1}) {
            var scale = Vec3DFloat.from(2 * sign, 1, 1);
            var found = new HashMap<Vec3DInt, Long>();
            new PasteSampling(size, scale, Vec3DFloat.from(2, 1, 1), rotation, true)
                    .sample(rows, (x, y, z, key) -> found.put(Vec3DInt.from(x, y, z), key));
            assertEquals(16, found.size());
            for (int x = 0; x < 4; x++)
                for (int y = 0; y < 2; y++)
                    for (int z = 0; z < 2; z++) {
                        long src = SelectionState.clipboardKey(Vec3DInt.from(y, sign > 0 ? 1 - x / 2 : x / 2, z));
                        assertEquals(Long.valueOf(src), found.get(Vec3DInt.from(x, y, z)));
                    }
        }
    }

    @Test
    public void mirroredAndScaledSamplesStayInBounds() {
        for (int i = 0; i < 8; i++) {
            int normal = TransformPivot.sourceIndex(i, 2, 4);
            assertEquals(i / 2, normal);
            assertEquals(3 - normal, TransformPivot.sourceIndex(i, -2, 4));
        }
        assertEquals(
                Vec3DFloat.from(4, 6, 1),
                TransformPivot.dimensions(Vec3DInt.from(4, 3, 1), Vec3DFloat.from(-1, 2, -1)));
    }

    @Test
    public void sparseAndDenseSamplingAgreeWithFullInverseScan() {
        var size = Vec3DInt.from(13, 5, 8);
        for (boolean dense : new boolean[] {false, true}) {
            var rows = new ArrayList<ClipboardBlock>();
            var occupied = new java.util.HashSet<Long>();
            for (int i = 0; i < 13; i++)
                for (int j = 0; j < 5; j++)
                    for (int k = 0; k < 8; k++) {
                        if (!dense && (i + j + k) % 13 != 0) continue;
                        var p = Vec3DInt.from(i, j, k);
                        rows.add(new ClipboardBlock(p, "minecraft:stone", 0));
                        occupied.add(SelectionState.clipboardKey(p));
                    }
            for (var scale : new Vec3DFloat[] {Vec3DFloat.ONE, Vec3DFloat.from(-.65f, 1.8f, -1.2f)}) {
                var half = TransformPivot.dimensions(size, scale).times(.5f);
                for (var rotation :
                        new Mat3DFloat[] {null, Mat3DFloat.fromEulerDeg(0, 90, 0), Mat3DFloat.fromEulerDeg(18, 37, 9)
                        }) {
                    var expected = new HashMap<Vec3DInt, Long>();
                    var actual = new HashMap<Vec3DInt, Long>();
                    new PasteSampling(size, scale, half, rotation)
                            .sample(rows, (x, y, z, key) -> assertNull(actual.put(Vec3DInt.from(x, y, z), key)));
                    var inv = rotation == null ? Mat3DFloat.IDENTITY : rotation.transpose();
                    for (int i = -10; i < 22; i++)
                        for (int j = -10; j < 22; j++)
                            for (int k = -10; k < 22; k++) {
                                var local = inv.mul(Vec3DFloat.from(i + .5f, j + .5f, k + .5f)
                                                .minus(half))
                                        .plus(half)
                                        .floor();
                                if (local.min() < 0
                                        || local.x() >= half.x() * 2
                                        || local.y() >= half.y() * 2
                                        || local.z() >= half.z() * 2) continue;
                                long key = SelectionState.clipboardKey(
                                        TransformPivot.sourceIndex(local.x(), scale.x(), 13),
                                        TransformPivot.sourceIndex(local.y(), scale.y(), 5),
                                        TransformPivot.sourceIndex(local.z(), scale.z(), 8));
                                if (occupied.contains(key)) expected.put(Vec3DInt.from(i, j, k), key);
                            }
                    assertEquals(expected, actual);
                }
            }
        }
    }
}

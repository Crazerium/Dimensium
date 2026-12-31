/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.Test;

public class SelectionRotationTest {

    @Test
    public void obliqueAnglesPreserveUniqueCellsAtWorldEdge() {
        var turn = new SelectionRotation(Vec3DDouble.from(29000000, 70, 2), Vec3DFloat.from(17, 45, 32));
        var cells = new HashSet<Vec3DInt>();
        for (int x = -9; x < 9; x++)
            for (int y = -9; y < 9; y++)
                for (int z = -9; z < 9; z++) assertTrue(cells.add(turn.rotate(Vec3DInt.from(x + 29000000, 70 + y, z))));
    }

    @Test
    public void rotateOnlyCopiesRetainsSnapshotAndSeparateCopyIds() {
        int[] original = {2, 65, 0, 123, 4, 91};
        var turn = new SelectionRotation(Vec3DDouble.from(1.5, 65.5, .5), Vec3DFloat.from(0, 90, 0));
        var rows = StackCopies.rotated(Collections.singletonList(original), turn);
        var copies = new StackCopies(rows, Vec3DInt.from(0, 0, -4), 2);
        assertArrayEquals(new int[] {2, 65, 0, 123, 4, 91}, original);
        assertArrayEquals(new int[] {1, 65, -5, 123, 4, 91}, Arrays.copyOf(copies.get(0), 6));
        assertTrue(copies.get(0)[6] != 0);
        assertEquals(1, copies.get(0)[7]);
        assertEquals(2, copies.get(1)[7]);
        assertTrue(StackCopies.conflicts(Collections.singletonList(original), rows, Vec3DInt.from(1, 0, 1), 1));
    }
}

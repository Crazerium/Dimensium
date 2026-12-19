/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class MovePlanTest {

    @Test
    public void overlappingMoveOnlyClearsVacatedBlocksAfterWritingDestinations() {
        long a = SelectionState.pack(Vec3DInt.from(2, 30, -5)), b = SelectionState.pack(Vec3DInt.from(3, 30, -5));
        int[] first = {3, 30, -5, 1, 7, 12}, second = {4, 30, -5, 4, 0};
        var ops = MoveToolState.plan(
                new java.util.HashSet<>(java.util.Arrays.asList(a, b)), java.util.Arrays.asList(first, second));
        assertEquals(3, ops.size());
        assertSame(first, ops.get(0));
        assertSame(second, ops.get(1));
        assertArrayEquals(new int[] {2, 30, -5, 0, 0}, ops.get(2));
    }
}

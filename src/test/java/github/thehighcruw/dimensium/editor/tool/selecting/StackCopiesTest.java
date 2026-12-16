/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class StackCopiesTest {

    private final List<int[]> source = Arrays.asList(new int[] {10, 20, 30, 35, 3}, new int[] {12, 21, 30, 1, 0});

    @Test
    public void signedStridePreservesHolesMetadataAndOriginalBlocks() {
        StackCopies copies = new StackCopies(source, Vec3DInt.from(3, 0, 0), -2);
        assertEquals(4, copies.size());
        assertArrayEquals(new int[] {7, 20, 30, 35, 3}, copies.get(0));
        assertArrayEquals(new int[] {9, 21, 30, 1, 0}, copies.get(1));
        assertArrayEquals(new int[] {4, 20, 30, 35, 3}, copies.get(2));
        assertArrayEquals(new int[] {6, 21, 30, 1, 0}, copies.get(3));
        assertEquals(10, source.get(0)[0]);
    }

    @Test
    public void offsetIsAppliedOncePerWholeCopy() {
        assertTrue(new StackCopies(source, Vec3DInt.ZERO, 0).isEmpty());
        assertArrayEquals(new int[] {12, 27, 30, 1, 0}, new StackCopies(source, Vec3DInt.from(0, 2, 0), 3).get(5));
        assertArrayEquals(new int[] {10, 20, 27, 35, 3}, new StackCopies(source, Vec3DInt.from(0, 0, 1), -3).get(4));
    }
}

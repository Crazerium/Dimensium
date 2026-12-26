/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.mask.AndNode;
import github.thehighcruw.dimensium.editor.tool.mask.BlockMask;
import github.thehighcruw.dimensium.editor.tool.mask.OrNode;
import github.thehighcruw.dimensium.editor.tool.mask.YMask;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class StackCopiesTest {

    @Test
    public void spacingAndTileHandleArePreserved() {
        int[] from = {2, 12, 16, 42, 1, 123};
        StackCopies grid = new StackCopies(
                java.util.Collections.singletonList(from), Vec3DInt.from(4, 4, 4), Vec3DInt.from(-2, 0, 0));
        org.junit.Assert.assertArrayEquals(new int[] {-6, 12, 16, 42, 1, 123, 0, 2}, grid.get(1));
        org.junit.Assert.assertEquals(2, from[0]);
    }

    @Test
    public void layerUsesOutermostFaceAndRetainsAirAndTileData() {
        var lo = Vec3DInt.from(10, 20, 30);
        var size = Vec3DInt.from(3, 2, 1);
        int[] air = {10, 21, 30, 0, 0};
        int[] tile = {12, 21, 30, 50, 2, 14};
        var rows = Arrays.asList(source.get(0), air, tile);
        var up = StackCopies.layer(rows, lo, size, Vec3DInt.from(0, 1, 0));
        assertEquals(2, up.size());
        var copies = new StackCopies(up, Vec3DInt.from(1, 1, 1), Vec3DInt.from(0, 2, 0));
        assertArrayEquals(new int[] {10, 22, 30, 0, 0}, copies.get(0));
        assertArrayEquals(new int[] {12, 23, 30, 50, 2, 14, 0, 2}, copies.get(3));
        assertEquals(
                1, StackCopies.layer(rows, lo, size, Vec3DInt.from(0, -1, 0)).size());
        assertEquals(
                2, StackCopies.layer(rows, lo, size, Vec3DInt.from(-1, 0, 0)).size());
        assertEquals(
                1, StackCopies.layer(rows, lo, size, Vec3DInt.from(1, 0, 0)).size());
    }

    private final List<int[]> source = Arrays.asList(new int[] {10, 20, 30, 35, 3}, new int[] {12, 21, 30, 1, 0});

    @Test
    public void signedStridePreservesHolesMetadataAndOriginalBlocks() {
        StackCopies copies = new StackCopies(source, Vec3DInt.from(3, 1, 1), Vec3DInt.from(-2, 0, 0));
        assertEquals(4, copies.size());
        assertArrayEquals(new int[] {7, 20, 30, 35, 3}, copies.get(0));
        assertArrayEquals(new int[] {9, 21, 30, 1, 0}, copies.get(1));
        assertArrayEquals(new int[] {4, 20, 30, 35, 3}, copies.get(2));
        assertArrayEquals(new int[] {6, 21, 30, 1, 0}, copies.get(3));
        assertEquals(10, source.get(0)[0]);
    }

    @Test
    public void offsetIsAppliedOncePerWholeCopy() {
        assertTrue(new StackCopies(source, Vec3DInt.ZERO, Vec3DInt.ZERO).isEmpty());
        assertArrayEquals(
                new int[] {12, 27, 30, 1, 0},
                new StackCopies(source, Vec3DInt.from(1, 2, 1), Vec3DInt.from(0, 3, 0)).get(5));
        assertArrayEquals(
                new int[] {10, 20, 27, 35, 3}, new StackCopies(source, Vec3DInt.ONE, Vec3DInt.from(0, 0, -3)).get(4));
    }

    @Test
    public void signedGridOmitsSourceAndIncludesDiagonalsExactlyOnce() {
        StackCopies grid = new StackCopies(source, Vec3DInt.from(3, 2, 1), Vec3DInt.from(-1, 1, 1));
        assertEquals(14, grid.size());
        Set<Vec3DInt> positions = new HashSet<>();
        for (int[] op : grid) assertTrue(positions.add(Vec3DInt.from(op[0], op[1], op[2])));
        assertFalse(positions.contains(Vec3DInt.from(10, 20, 30)));
        assertTrue(positions.contains(Vec3DInt.from(7, 22, 31)));
        assertTrue(positions.contains(Vec3DInt.from(12, 23, 31)));
        assertEquals(999_999_999_999_999_999L, StackCopies.copies(Vec3DInt.from(999999)));
    }

    @Test
    public void directionsFollowCameraOnlyWhenUnambiguous() {
        assertEquals(Vec3DInt.from(0, 1, 0), StackDirection.resolve('u', 42, 84));
        assertEquals(Vec3DInt.from(0, -1, 0), StackDirection.resolve('d', 42, 84));
        assertEquals(Vec3DInt.from(1, 0, 0), StackDirection.resolve('l', 0, 0));
        assertEquals(StackDirection.resolve('w', 45, 80), StackDirection.resolve('r', 0, 0));
        assertEquals(StackDirection.resolve('e', 45, 80), StackDirection.resolve('f', -90, 0));
        assertEquals(StackDirection.resolve('n', 45, 80), StackDirection.resolve('b', 360, 0));
        assertEquals(StackDirection.resolve('s', 45, 80), StackDirection.resolve('f', 8, 0));
        assertNull(StackDirection.resolve('f', 45, 0));
        assertNull(StackDirection.resolve('l', 90, 87));
        assertNull(StackDirection.resolve('x', 90, 0));
    }

    @Test
    public void remoteCaptureEvaluatesMasksIncludingAirAndMetadata() {
        var root = new AndNode();
        root.children.add(new YMask(YMask.Op.GREATER, 4));
        var allowed = new OrNode();
        allowed.children.add(new BlockMask(0, -1));
        allowed.children.add(new BlockMask(90, 2));
        root.children.add(allowed);
        var pos = Vec3DInt.from(3, 5, 7);
        assertTrue(StackPlacement.supportsRemoteMask(root));
        assertTrue(StackPlacement.matchesRemote(root, pos, 90, 2));
        assertFalse(StackPlacement.matchesRemote(root, pos, 90, 1));
        assertTrue(StackPlacement.matchesRemote(root, pos, 0, 0));
        assertFalse(StackPlacement.matchesRemote(root, Vec3DInt.ZERO, 0, 0));
    }
}

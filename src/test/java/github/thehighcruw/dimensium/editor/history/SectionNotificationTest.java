/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class SectionNotificationTest {

    @Test
    public void extendedClipboardCoordinatesDoNotOverlapY() {
        var pos = github.thehighcruw.dimensium.shared.math.Vec3DInt.from(4095, 2049, 3980);
        org.junit.Assert.assertEquals(
                pos,
                github.thehighcruw.dimensium.shared.SelectionState.decodeClipboardKey(
                        github.thehighcruw.dimensium.shared.SelectionState.clipboardKey(pos)));
    }

    @Test
    public void denseWritesRespectTileAndSectionBoundaries() {
        var ops = new java.util.ArrayList<int[]>();
        for (int i = 0; i < 8192; i++) ops.add(new int[] {i & 15, i >> 8, (i >> 4) & 15, 1, 0});
        var before = ops.toArray(new int[0][]);
        org.junit.Assert.assertEquals(4096, ServerEditQueue.denseEnd(ops, before, 0));
        before[2047] = new int[6];
        org.junit.Assert.assertEquals(2047, ServerEditQueue.denseEnd(ops, before, 0));
        org.junit.Assert.assertEquals(2048, ServerEditQueue.denseEnd(ops, before, 2047));
        ops.set(14, new int[7]);
        org.junit.Assert.assertEquals(14, ServerEditQueue.denseEnd(ops, before, 0));
    }

    @Test
    public void denseSectionsStayTogetherAndRespectTheTickBudget() {
        Map<Long, Deque<int[]>> pending = new LinkedHashMap<>();
        for (int x = -16; x < 0; x++)
            for (int y = 0; y < 32; y++)
                for (int z = -16; z < 0; z++) {
                    int[] op = {x, y, z};
                    pending.computeIfAbsent(ServerEditQueue.sectionKey(op), unused -> new ArrayDeque<>())
                            .add(op);
                }
        org.junit.Assert.assertEquals(2, pending.size());
        for (int i = 0; i < 2; i++) {
            int expected = i;
            int sent = ServerEditQueue.drainNotifications(
                    pending, op -> org.junit.Assert.assertEquals(expected, op[1] >> 4));
            org.junit.Assert.assertEquals(4096, sent);
        }
        org.junit.Assert.assertTrue(pending.isEmpty());
    }

    @Test
    public void sectionPacketStillFlagsEveryTileAndCountsDuplicatesOnlyOnce() {
        Map<Long, Deque<int[]>> pending = new LinkedHashMap<>();
        var section = new ArrayDeque<int[]>();
        pending.put(0L, section);
        for (int i = 0; i < 4096; i++) section.add(new int[] {i >> 8, (i >> 4) & 15, i & 15});
        section.addFirst(new int[] {0, 0, 0});
        var calls = new java.util.ArrayList<int[]>();
        int sent = ServerEditQueue.drainNotifications(pending, calls::add, 64, op -> op[0] == 10 && op[1] == 2);
        org.junit.Assert.assertEquals(4096, sent);
        org.junit.Assert.assertEquals(65 + 16, calls.size());
        org.junit.Assert.assertArrayEquals(new int[] {10, 2, 15}, calls.get(calls.size() - 1));
        calls.clear();
        org.junit.Assert.assertEquals(1, ServerEditQueue.drainNotifications(pending, calls::add, 64, op -> false));
        org.junit.Assert.assertEquals(1, calls.size());
    }

    @Test
    public void keepExistingFollowsTheCorrectCellsWhenLinkedBlocksMoveFirst() {
        var batch = new TileSnapshots.Batch();
        var rows = new java.util.ArrayList<int[]>();
        for (int x = 0; x < 8; x++) rows.add(new int[] {x, 20, -8, 1, 0});
        var before = rows.toArray(new int[0][]);
        batch.needsAir.set(0);
        batch.needsAir.set(4);
        batch.needsAir.set(7);
        for (int x : new int[] {1, 4, 6})
            batch.machines.add(github.thehighcruw.dimensium.shared.math.Vec3DInt.from(x, 20, -8));
        org.junit.Assert.assertEquals(3, batch.groupLinked(rows, before));
        for (int i = 0; i < rows.size(); i++) {
            org.junit.Assert.assertSame(before[i], rows.get(i));
            int x = rows.get(i)[0];
            org.junit.Assert.assertEquals(x == 0 || x == 4 || x == 7, batch.needsAir.get(i));
        }
    }
}

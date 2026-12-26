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
        var pos = github.thehighcruw.dimensium.shared.math.Vec3DInt.from(4095, 255, 3980);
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
}

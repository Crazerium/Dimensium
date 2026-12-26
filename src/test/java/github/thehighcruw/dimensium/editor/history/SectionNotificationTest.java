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

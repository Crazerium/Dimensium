/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.state.PasteHistory;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import org.junit.Test;

public class CornerStretchTest {

    @Test
    public void stretchOppositeSides() {
        var size = Vec3DFloat.from(4);
        var delta = Vec3DFloat.from(2, -5, 0);
        assertEquals(Vec3DFloat.from(6, 1, 4), CornerStretch.resize(size, delta, 7));
        assertEquals(Vec3DFloat.from(2, 9, 4), CornerStretch.resize(size, delta, 0));
    }

    @Test
    public void draggedVertexBackProjectsIntoTheBoxAndRejectsFolding() {
        java.util.List<Vec3DFloat> empty = java.util.Collections.emptyList();
        var offsets = MoveCage.stretch(empty, 7, false, Vec3DFloat.from(.5f, 0, 0));
        var test = new MoveCage(offsets);
        assertTrue(test.valid());
        float[] source = new float[3];
        assertTrue(test.inverse(.75f, .5f, .5f, source));
        assertArrayEquals(new float[] {.5f, .5f, .5f}, source, .0001f);
        assertFalse(test.inverse(1.25f, .1f, .1f, source));
        assertSame(empty, MoveCage.stretch(empty, 7, false, Vec3DFloat.from(-1, 0, 0)));
    }

    @Test
    public void edgesMoveBothVerticesAndHistoryRestoresThem() {
        var edges = new java.util.HashSet<Integer>();
        for (int i = 0; i < 12; i++) {
            int a = MoveCage.edgeStart(i), b = MoveCage.edgeEnd(i);
            assertEquals(1, Integer.bitCount(a ^ b));
            assertTrue(edges.add(a * 8 + b));
            var offsets = MoveCage.stretch(java.util.Collections.emptyList(), i, true, Vec3DFloat.from(.125f));
            assertEquals(offsets.get(a), offsets.get(b));
            assertEquals(
                    2, offsets.stream().filter(p -> !p.equals(Vec3DFloat.ZERO)).count());
            var history = new PasteHistory();
            history.recordPose(new PasteHistory.Pose(Vec3DFloat.ZERO, Vec3DFloat.ZERO, Vec3DFloat.ONE));
            history.recordPose(new PasteHistory.Pose(Vec3DFloat.ZERO, Vec3DFloat.ZERO, Vec3DFloat.ONE, offsets));
            assertEquals("deform", history.action(1));
            assertTrue(history.changeStep(-1).corners().isEmpty());
            assertEquals(offsets, history.changeStep(1).corners());
        }
    }
}

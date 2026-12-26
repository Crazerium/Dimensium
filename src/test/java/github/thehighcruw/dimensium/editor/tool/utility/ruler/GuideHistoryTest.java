/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class GuideHistoryTest {

    @Test
    public void mutationsAndRemovalUndoWithoutChangingTheOriginalFrame() {
        var state = new RulerToolState();
        state.mode = RulerToolState.Mode.CIRCLE;
        state.spawn(Vec3DInt.ZERO);
        state.remember();
        state.active.radii[0] = 10;
        state.remove(state.active);
        assertTrue(state.step(false));
        assertEquals(10, state.active.radii[0], 0);
        assertTrue(state.step(false));
        assertEquals(4, state.active.radii[0], 0);
        assertTrue(state.step(true));
        assertEquals(10, state.active.radii[0], 0);
        state.spawn(Vec3DInt.ONE);
        assertFalse(state.step(true));
    }
}

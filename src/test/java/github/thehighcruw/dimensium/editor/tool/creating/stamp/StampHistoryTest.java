/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import org.junit.Test;

public class StampHistoryTest {

    @Test
    public void preservesIndependentSettingsInReopenedStrokes() {
        var history = new StampHistory();
        var state = new StampToolState();
        var brush = new BrushState();
        var entry = new StampEntry((Blueprint) null);
        state.blueprints.add(entry);
        history.remember(state, brush);
        boolean previous = state.options.enabled();
        state.options.toggle();
        assertTrue(history.remember(state, brush));
        int oldRadius = brush.brushRadius;
        brush.brushRadius++;
        entry.chance = .4f;
        state.randomYFlip = true;
        assertTrue(history.remember(state, brush));
        assertFalse(history.remember(state, brush));
        var saved = history.copy();
        entry.chance = 0;
        history.clear();
        history.restore(saved, state, brush);
        assertEquals(2, history.steps());
        assertEquals(.4f, state.blueprints.get(0).chance, 0f);
        assertTrue(history.step(false, state, brush));
        assertEquals(oldRadius, brush.brushRadius);
        assertFalse(state.randomYFlip);
        assertEquals(1f, state.blueprints.get(0).chance, 0f);
        assertTrue(history.step(false, state, brush));
        assertEquals(previous, state.options.enabled());
        assertFalse(history.step(false, state, brush));
        assertTrue(history.step(true, state, brush));
        assertNotEquals(previous, state.options.enabled());
        state.toolSeed++;
        history.remember(state, brush);
        assertFalse(history.step(true, state, brush));
        assertEquals(2, history.steps());
    }

    @Test
    public void capsHistoryAndKeepsTheLatestSeed() {
        var history = new StampHistory();
        var state = new StampToolState();
        var brush = new BrushState();
        for (int i = 0; i < 50; i++) {
            state.toolSeed = i;
            history.remember(state, brush);
        }
        assertEquals(32, history.steps());
        while (history.hasStep(false)) assertTrue(history.step(false, state, brush));
        assertEquals(17, state.toolSeed);
        while (history.hasStep(true)) assertTrue(history.step(true, state, brush));
        assertEquals(49, state.toolSeed);
    }
}

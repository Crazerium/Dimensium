/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NeiSearchTimingTest {

    @Test
    public void measuresOnlyFromLastChangeToFirstNewResult() {
        Object old = new Object(), updated = new Object();
        NeiSearchTiming.clear();
        assertEquals(0, NeiSearchTiming.observe("", old, 1));
        assertEquals(0, NeiSearchTiming.observe("a", old, 2));
        assertEquals(0, NeiSearchTiming.observe("ab", old, 9));
        assertEquals(0, NeiSearchTiming.observe("ab", old, 11));
        assertEquals(6, NeiSearchTiming.observe("ab", updated, 15));
        assertEquals(0, NeiSearchTiming.observe("ab", old, 20));
        NeiSearchTiming.clear();
    }

    @Test
    public void skipsInstantResultsAndScreenChanges() {
        Object old = new Object(), updated = new Object();
        NeiSearchTiming.clear();
        assertEquals(0, NeiSearchTiming.observe("", old, 1));
        assertEquals(0, NeiSearchTiming.observe("a", updated, 2));
        assertEquals(0, NeiSearchTiming.observe("ab", updated, 3));
        NeiSearchTiming.clear();
        assertEquals(0, NeiSearchTiming.observe("ab", old, 20));
        NeiSearchTiming.clear();
    }
}

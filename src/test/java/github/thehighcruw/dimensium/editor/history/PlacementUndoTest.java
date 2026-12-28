/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import org.junit.Test;

public class PlacementUndoTest {

    @Test
    public void reversesInSlicesAndRestoresTheLinkedGroupTogether() {
        var undo = new PlacementUndo(92120, 7, true);
        int[] expected = {92119}, groups = {0};
        while (!undo.step(
                2000,
                Long.MAX_VALUE,
                i -> {
                    assertEquals(expected[0]--, i);
                    return true;
                },
                () -> {
                    groups[0]++;
                    return true;
                })) assertTrue(undo.remaining >= 7);
        assertEquals(6, expected[0]);
        assertEquals(1, groups[0]);
        assertEquals(0, undo.remaining);
        assertFalse(undo.conflict);
    }

    @Test
    public void concurrentChangeLeavesEarlierRowsInHistory() {
        var undo = new PlacementUndo(901, 10, true);
        assertTrue(undo.step(1000, Long.MAX_VALUE, i -> i != 800, () -> {
            fail();
            return false;
        }));
        assertTrue(undo.conflict);
        assertEquals(801, undo.remaining);
    }

    @Test
    public void preservesFailureEvenIfOnlyTheAttemptedCellCouldNotBeRestored() {
        var undo = new PlacementUndo(0, 5, false);
        assertTrue(undo.step(10, Long.MAX_VALUE, i -> false, () -> false));
        assertTrue(undo.conflict);
    }

    @Test
    public void linkedRollbackFailureKeepsTheWholeGroup() {
        var undo = new PlacementUndo(17, 5, true);
        assertTrue(undo.step(20, Long.MAX_VALUE, i -> true, () -> false));
        assertEquals(5, undo.remaining);
        assertTrue(undo.conflict);
    }
}

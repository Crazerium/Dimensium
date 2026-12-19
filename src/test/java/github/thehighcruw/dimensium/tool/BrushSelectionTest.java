/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.tool;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.ActiveDragState;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.SelectionState;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class BrushSelectionTest {

    @Test
    public void flushFiltersDirectWritesAndKeepsSnapshotHandles() {
        SelectionState sel = SelectionState.INSTANCE;
        boolean old = DimensiumConfig.limitBrushToSelection;
        var previous = ActiveDragState.INSTANCE.activeDrag;
        var selected = new java.util.HashSet<>(sel.getSelectedBlocks());
        try {
            DimensiumConfig.limitBrushToSelection = true;
            sel.applyOp(Collections.singleton(ChangeProposal.packKey(-1, 15, 20)), BooleanOp.REPLACE);
            int[] inside = {-1, 15, 20, 2, 0, 42};
            ActiveDragState.INSTANCE.activeDrag =
                    ChangeProposal.fromBlockList(Arrays.asList(inside, new int[] {-1, 15, 21, 4, 0}));
            var result = ChangeProposal.flush();
            assertEquals(1, result.size());
            assertArrayEquals(inside, result.get(0));
        } finally {
            sel.applyOp(selected, BooleanOp.REPLACE);
            DimensiumConfig.limitBrushToSelection = old;
            ActiveDragState.INSTANCE.activeDrag = previous;
        }
    }
}

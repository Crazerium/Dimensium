/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class SelectionHistoryTest {

    @Test
    public void releaseModifierAppliesToAllTouchedCellsIncludingUnchangedOnes() {
        var sel = new SelectionState();
        sel.applyOp(Collections.singleton(1L), BooleanOp.ADD);
        List<SelectionState.Delta> changes = new ArrayList<>();
        sel.onChange = changes::add;
        sel.beginStroke();
        sel.paintSelection(Collections.singleton(1L), false);
        sel.paintSelection(Collections.singleton(2L), false);
        sel.releaseStroke(true, null);
        assertEquals(0, sel.size());
        assertEquals(1, changes.size());
        changes.get(0).apply(sel, false);
        assertEquals(Collections.singleton(1L), sel.getSelectedBlocks());
        sel.paintSelection(Collections.singleton(2L), true);
        sel.releaseStroke(false, null);
        assertEquals(2, sel.size());
        sel.beginFlood(Collections.singleton(1L));
        sel.releaseStroke(true, BooleanOp.SUBTRACT);
        assertEquals(Collections.singleton(2L), sel.getSelectedBlocks());
    }

    @Test
    public void freehandStrokeOnlyRecordsNetChanges() {
        SelectionState sel = new SelectionState();
        List<SelectionState.Delta> changes = new ArrayList<>();
        sel.onChange = changes::add;
        sel.beginStroke();
        sel.applyOp(Collections.singleton(1L), BooleanOp.ADD);
        sel.applyOp(Collections.singleton(2L), BooleanOp.ADD);
        sel.applyOp(Collections.singleton(1L), BooleanOp.SUBTRACT);
        sel.endStroke();
        sel.endStroke();
        assertEquals(1, changes.size());
        assertEquals(1, changes.get(0).added().length);
        changes.get(0).apply(sel, false);
        assertEquals(0, sel.size());
    }

    @Test
    public void reversibleChangesSkipNoOpsAndNeverRecordReplay() {
        SelectionState sel = new SelectionState();
        List<SelectionState.Delta> changes = new ArrayList<>();
        sel.onChange = changes::add;
        Vec3DInt origin = Vec3DInt.from(-2, 9, 0);
        Set<Long> row = SelectionState.aabbBlocks(origin, origin.plus(2, 0, 0));
        sel.applyOp(row, BooleanOp.ADD);
        sel.applyOp(row, BooleanOp.ADD);
        sel.applyOp(Collections.singleton(SelectionState.pack(origin)), BooleanOp.SUBTRACT);
        sel.applyOp(Collections.singleton(SelectionState.pack(origin.plus(2, 0, 0))), BooleanOp.INTERSECT);
        sel.clearSelection();
        assertEquals(4, changes.size());
        for (int i = 3; i >= 0; i--) {
            changes.get(i).apply(sel, false);
            assertEquals(i == 0 ? 0 : 4 - i, sel.size());
        }
        changes.get(0).apply(sel, true);
        assertEquals(origin, sel.min());
        assertEquals(origin.plus(2, 0, 0), sel.max());
        assertEquals(4, changes.size());
    }

    @Test
    public void extendPreservesShapeAndStopsAtLimit() {
        Vec3DInt p = Vec3DInt.from(-3, 68, 0);
        Set<Long> row = SelectionState.aabbBlocks(p, p.plus(1, 0, 0));
        row.add(SelectionState.pack(p.plus(1, 1, 1)));
        assertNull(SelectionTransforms.extend(row, Vec3DInt.from(-2, 0, 0), 3));
        Set<Long> added = SelectionTransforms.extend(row, Vec3DInt.from(-2, 0, 0), 4);
        assertEquals(4, added.size());
        assertTrue(added.contains(SelectionState.pack(p.plus(-2, 0, 0))));
        assertFalse(added.contains(SelectionState.pack(p.plus(-2, 1, 1))));
        assertTrue(Collections.disjoint(row, added));
    }

    @Test
    public void brushClippingUsesActualSelectedBlocksAndCanBeDisabled() {
        SelectionState sel = SelectionState.INSTANCE;
        boolean old = DimensiumConfig.limitBrushToSelection;
        try {
            DimensiumConfig.limitBrushToSelection = true;
            Vec3DInt p = Vec3DInt.from(5, 8, 2);
            assertTrue(ChangeProposal.withinSelection(p));
            sel.applyOp(Collections.singleton(SelectionState.pack(p)), BooleanOp.ADD);
            sel.applyOp(Collections.singleton(SelectionState.pack(p.plus(2, 0, 0))), BooleanOp.ADD);
            assertTrue(ChangeProposal.withinSelection(p));
            assertFalse(ChangeProposal.withinSelection(p.plus(1, 0, 0)));
            DimensiumConfig.limitBrushToSelection = false;
            assertTrue(ChangeProposal.withinSelection(p.plus(1, 0, 0)));
        } finally {
            sel.clearSelection();
            DimensiumConfig.limitBrushToSelection = old;
        }
    }

    @Test
    public void disabledSelectionHistoryDoesNotRecordOrPreventEdits() {
        SelectionState sel = new SelectionState();
        List<SelectionState.Delta> changes = new ArrayList<>();
        sel.onChange = changes::add;
        boolean old = DimensiumConfig.selectionHistory;
        try {
            DimensiumConfig.selectionHistory = false;
            sel.applyOp(Collections.singleton(SelectionState.pack(Vec3DInt.ONE)), BooleanOp.ADD);
            assertTrue(sel.contains(Vec3DInt.ONE));
            sel.clearSelection();
            assertTrue(changes.isEmpty());
        } finally {
            DimensiumConfig.selectionHistory = old;
        }
    }
}

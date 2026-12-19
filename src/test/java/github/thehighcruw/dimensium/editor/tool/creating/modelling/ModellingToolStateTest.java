/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.modelling;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class ModellingToolStateTest {

    @Test
    public void restoringAppliedModelRestoresRowsAndStepHistory() {
        var model = new ModellingToolState();
        model.addPoint(Vec3DInt.ZERO);
        model.addRow();
        model.addPoint(Vec3DInt.ONE);
        var restore = model.restoreAction();
        model.clear();
        restore.run();
        assertEquals(2, model.allPoints().size());
        assertTrue(model.changeStep(false));
        assertEquals(1, model.allPoints().size());
        assertTrue(model.changeStep(false));
        assertEquals(1, model.rows.size());
        assertTrue(model.changeStep(true));
        model.addPoint(Vec3DInt.from(2));
        assertFalse(model.changeStep(true));
        model.clearDraft();
        assertTrue(model.allPoints().isEmpty());
        assertTrue(model.changeStep(false));
        assertEquals(2, model.allPoints().size());
    }

    @Test
    public void removeRowPreservesSelectionOnOtherRows() {
        ModellingToolState model = new ModellingToolState();
        model.addPoint(Vec3DInt.ZERO);
        model.addRow();
        model.addPoint(Vec3DInt.ONE);
        model.selectedRow = 1;
        model.selectedPoint = 0;
        model.addRow();
        model.removeRow(0);
        assertEquals(1, model.currentRowIndex);
        assertEquals(0, model.selectedRow);
        assertEquals(Vec3DInt.ONE, model.selectedPointObj().pos());
        model.removeRow(1);
        assertEquals(0, model.currentRowIndex);
        assertEquals(Vec3DInt.ONE, model.selectedPointObj().pos());
    }

    @Test
    public void addingPointAfterRemovingLastRowStartsANewRow() {
        ModellingToolState model = new ModellingToolState();
        model.addPoint(Vec3DInt.ZERO);
        model.selectedRow = 0;
        model.selectedPoint = 0;
        model.removeRow(0);
        assertEquals(-1, model.selectedRow);
        assertEquals(-1, model.selectedPoint);
        model.addPoint(Vec3DInt.ONE);
        assertEquals(1, model.rows.size());
        assertEquals(Vec3DInt.ONE, model.rows.get(0).get(0).pos());
    }
}

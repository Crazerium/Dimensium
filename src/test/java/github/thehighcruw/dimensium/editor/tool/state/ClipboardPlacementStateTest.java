/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import org.junit.Test;

public class ClipboardPlacementStateTest {

    @Test
    public void lateRejectionOfTheSameMaterialOnlyFillsNewPositions() {
        var state = new ClipboardPlacementState();
        var rows = new java.util.ArrayList<ClipboardBlock>();
        String key = "test:device:3";
        state.report.add("test:device", 3, Vec3DInt.ZERO, false);
        state.report.add("test:sign", 0, Vec3DInt.from(2, 0, 0), true);
        state.fillGaps(rows, key, "test:first", new int[] {1, 0});
        assertTrue(state.allReplaced());
        assertEquals(0, state.remainingGaps());

        state.report.add("test:device", 3, Vec3DInt.ONE, false);
        assertFalse(state.replaced(key));
        assertFalse(state.allReplaced());
        assertEquals(1, state.remainingGaps());
        state.fillGaps(rows, null, "test:second", new int[] {2, 0});
        assertEquals(2, rows.size());
        assertEquals(new ClipboardBlock(Vec3DInt.ZERO, "test:first", 0), rows.get(0));
        assertEquals(new ClipboardBlock(Vec3DInt.ONE, "test:second", 0), rows.get(1));
        assertTrue(state.replaced(key));
        assertTrue(state.allReplaced());
        assertEquals(1, state.report.reset());
        assertEquals(2, state.report.missing());
        state.cancel();
        assertFalse(state.allReplaced());
        assertEquals(0, state.remainingGaps());
    }

    @Test
    public void previewUndoRestoresTransformsAndANewMoveClearsOnlyPreviewRedo() {
        PasteHistory history = new PasteHistory();
        Vec3DFloat rotation = Vec3DFloat.from(0, 45, 0);
        PasteHistory.Pose start = new PasteHistory.Pose(Vec3DFloat.ZERO, Vec3DFloat.ZERO, Vec3DFloat.ONE);
        PasteHistory.Pose rotated = new PasteHistory.Pose(Vec3DFloat.ZERO, rotation, Vec3DFloat.ONE);
        PasteHistory.Pose scaled = new PasteHistory.Pose(Vec3DFloat.ZERO, rotation, Vec3DFloat.from(2, 3, 4));
        history.recordPose(start);
        history.recordPose(rotated);
        history.recordPose(rotated);
        history.recordPose(scaled);
        assertEquals(2, history.steps());
        assertEquals("rotate", history.action(1));
        assertEquals("scale", history.action(2));
        assertEquals(rotated, history.changeStep(-1));
        assertEquals(scaled, history.changeStep(1));
        assertEquals(rotated, history.changeStep(-1));
        history.recordPose(new PasteHistory.Pose(Vec3DFloat.ONE, rotation, Vec3DFloat.ONE));
        assertNull(history.changeStep(1));
        assertEquals("move", history.action(2));
        assertEquals(2, history.current());
        history.clear();
        assertNull(history.changeStep(-1));
        assertEquals(0, history.steps());
    }

    @Test
    public void retainedHistoryKeepsOneBaselineAnd128UndoSteps() {
        PasteHistory history = new PasteHistory();
        for (int i = 0; i <= 140; i++)
            history.recordPose(new PasteHistory.Pose(Vec3DFloat.from(i, 0, 0), Vec3DFloat.ZERO, Vec3DFloat.ONE));
        assertEquals(128, history.steps());
        assertEquals(Vec3DFloat.from(12, 0, 0), history.changeStep(-128).position());
        assertNull(history.changeStep(-1));
    }

    @Test
    public void volumeCanResizeAboveFlatImportLimit() {
        var cube = Vec3DFloat.from(100, 100, 100);
        assertTrue(ClipboardPlacementState.validImportSize(cube, false, true, Vec3DInt.ONE));
        assertFalse(ClipboardPlacementState.validImportSize(cube, true, false, Vec3DInt.ONE));
        assertFalse(ClipboardPlacementState.validImportSize(Vec3DFloat.from(200, 100, 100), false, true, Vec3DInt.ONE));
        assertTrue(ClipboardPlacementState.validImportSize(
                Vec3DFloat.from(200, 100, 100), false, true, Vec3DInt.from(100, 200, 100)));
    }

    @Test
    public void importedShapesKeepTheirTypeWhenMoved() {
        for (int payload : new int[] {0xfff00005, 0x01000005}) {
            var material = new int[] {14, 0, payload, TileMaterial.SHAPE};
            var block =
                    ClipboardBlock.material(Vec3DInt.ZERO, "shape", material).at(Vec3DInt.ONE);
            assertEquals(0, block.handle());
            assertArrayEquals(material, block.blockData(14));
            assertArrayEquals(
                    new int[] {1, 1, 1, 14, 0, payload, TileMaterial.SHAPE},
                    TileMaterial.operation(block.offset(), material));
        }
    }

    @Test
    public void failedOrLatePasteKeepsTheCurrentGizmoAndAllowsRetry() {
        var state = new ClipboardPlacementState();
        state.active = true;
        var sent = ChangeProposal.forPreview();
        state.preview = sent;
        state.recordPose();
        state.anchorF = Vec3DFloat.from(15, 43, -20);
        state.rot = Vec3DFloat.from(0, 45, 0);
        state.recordPose();
        assertTrue(state.beginSubmit(sent));
        assertFalse(state.beginSubmit(sent));
        assertFalse(state.finishSubmit(sent, false));
        assertTrue(state.active);
        assertEquals(1, state.steps());
        assertEquals(Vec3DFloat.from(15, 43, -20), state.anchorF);
        assertEquals(Vec3DFloat.from(0, 45, 0), state.rot);
        assertTrue(state.beginSubmit(sent));
        var newer = ChangeProposal.forPreview();
        state.preview = newer;
        assertFalse(state.finishSubmit(sent, true));
        assertTrue(state.beginSubmit(newer));
        assertFalse(state.finishSubmit(sent, true));
        assertTrue(state.submitting());
        assertTrue(state.finishSubmit(newer, true));
        assertFalse(state.submitting());
    }
}

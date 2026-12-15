/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import org.junit.Test;

public class ClipboardPlacementStateTest {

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
}

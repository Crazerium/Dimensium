/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashSet;
import java.util.Set;
import org.junit.After;
import org.junit.Test;

public class EditorWorkTest {

    @After
    public void reset() {
        EditorWork.cancel();
    }

    @Test
    public void cancelledWorkDoesNotRunFurtherStepsOrPublishResults() {
        int[] counts = new int[2];
        EditorWork.start(
                1000,
                () -> true,
                index -> {
                    counts[0]++;
                    if (index == 1) EditorWork.cancel();
                },
                () -> fail("cancelled work committed"),
                () -> counts[1]++);
        EditorWork.advance();
        EditorWork.cancel();
        assertArrayEquals(new int[] {2, 1}, counts);
        assertFalse(EditorWork.active());
    }

    @Test
    public void replacedInputAbortsBeforeFirstSample() {
        boolean[] aborted = {false};
        EditorWork.start(100, () -> false, index -> fail(), () -> fail(), () -> aborted[0] = true);
        assertTrue(aborted[0]);
        assertFalse(EditorWork.active());
    }

    @Test
    public void slicedDistortionMatchesTheOriginalTransform() {
        SelectionState selection = new SelectionState();
        Set<Long> source = new HashSet<>();
        for (int x = -20; x < 20; x++)
            for (int y = 0; y < 256; y += 3) source.add(SelectionState.pack(Vec3DInt.from(x, y, 7)));
        selection.applyOp(source, BooleanOp.REPLACE);
        Vec3DFloat distance = Vec3DFloat.from(4, 10, 3);
        Set<Long> expected = SelectionTransforms.distort(source, 8, 127L, distance);
        EditorWork.distort(selection, 8, 127L, distance);
        for (int i = 0; i < 20 && EditorWork.active(); i++) EditorWork.advance();
        assertFalse(EditorWork.active());
        assertEquals(expected, selection.getSelectedBlocks());
    }
}

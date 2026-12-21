/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.assertEquals;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import org.junit.Test;

public class EditorMouseHandlerTest {

    @Test
    public void cameraLeavesModifiedRightClickToSelectionTools() {
        for (var tool : new Tool[] {Tool.SELECT, Tool.MAGIC_SELECT, Tool.LASSO_SELECT, Tool.FREEHAND_SELECT})
            org.junit.Assert.assertFalse(EditorMouseHandler.cameraCanUseRightButton(tool));
        org.junit.Assert.assertTrue(EditorMouseHandler.cameraCanUseRightButton(Tool.POINTER));
    }

    @Test
    public void shortcutLabelsDoNotRepeatModifiers() {
        assertEquals("Ctrl", ViewState.chord(Dimensium.MOD_CTRL, ""));
        assertEquals("Ctrl+Shift+S", ViewState.chord(Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT, "S"));
    }

    @Test
    public void uiWheelHandlesRawAndNormalizedNotches() {
        assertEquals(1f, EditorMouseHandler.uiWheelSteps(120), 0f);
        assertEquals(-2f, EditorMouseHandler.uiWheelSteps(-240), 0f);
        assertEquals(0.5f, EditorMouseHandler.uiWheelSteps(60), 0f);
        assertEquals(1f, EditorMouseHandler.uiWheelSteps(1), 0f);
        assertEquals(-1f, EditorMouseHandler.uiWheelSteps(-1), 0f);
    }
}

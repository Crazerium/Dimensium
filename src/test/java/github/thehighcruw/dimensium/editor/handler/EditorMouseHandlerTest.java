/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EditorMouseHandlerTest {

    @Test
    public void uiWheelHandlesRawAndNormalizedNotches() {
        assertEquals(1f, EditorMouseHandler.uiWheelSteps(120), 0f);
        assertEquals(-2f, EditorMouseHandler.uiWheelSteps(-240), 0f);
        assertEquals(0.5f, EditorMouseHandler.uiWheelSteps(60), 0f);
        assertEquals(1f, EditorMouseHandler.uiWheelSteps(1), 0f);
        assertEquals(-1f, EditorMouseHandler.uiWheelSteps(-1), 0f);
    }
}

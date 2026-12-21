/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MagicColorTest {

    @Test
    public void unknownColorsAndToleranceBoundaries() {
        float[] color = {1, 0, 0};
        assertTrue(MagicSelectToolState.inRange(0xff0000, color, 0));
        assertFalse(MagicSelectToolState.inRange(0x0000ff, color, 10));
        assertTrue(MagicSelectToolState.inRange(0xfa0505, color, 5));
        assertFalse(MagicSelectToolState.inRange(-1, color, 255));
    }
}

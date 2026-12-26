/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class MagicColorTest {

    @Test
    public void previewFollowsFaceAndSettingsWithoutChangingBlock() {
        var tool = new MagicSelectToolState();
        var pos = Vec3DInt.from(4, 8, 12);
        var volume = tool.previewKey(pos, 1);
        assertTrue(volume.equals(tool.previewKey(pos, 2)));
        tool.magicSelectSurface = true;
        var surface = tool.previewKey(pos, 1);
        assertFalse(volume.equals(surface));
        assertFalse(surface.equals(tool.previewKey(pos, 2)));
        tool.magicSelectRange++;
        assertFalse(surface.equals(tool.previewKey(pos, 1)));
    }

    @Test
    public void unknownColorsAndToleranceBoundaries() {
        float[] color = {1, 0, 0};
        assertTrue(MagicSelectToolState.inRange(0xff0000, color, 0));
        assertFalse(MagicSelectToolState.inRange(0x0000ff, color, 10));
        assertTrue(MagicSelectToolState.inRange(0xfa0505, color, 5));
        assertFalse(MagicSelectToolState.inRange(-1, color, 255));
    }
}

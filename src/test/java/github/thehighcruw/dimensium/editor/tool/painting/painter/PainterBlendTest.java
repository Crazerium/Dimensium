/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

import static org.junit.Assert.*;

import org.junit.Test;

public class PainterBlendTest {

    @Test
    public void blendFindsMidtoneAndIgnoresUnusedSlots() {
        int[] samples = {0xFF0000, 0x0000FF, 0x00FF00};
        int[] palette = {0x0000FF, 0x800080, 0xFF0000};
        assertEquals(1, PainterBlend.nearest(samples, 2, palette, 3));
        assertEquals(0, PainterBlend.nearest(samples, 2, samples, 2));
    }

    @Test
    public void blendWithoutPalettePicksLocalMajority() {
        int[] samples = {0xFFFFFF, 0, 0};
        assertEquals(1, PainterBlend.nearest(samples, 3, samples, 3));
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import static org.junit.Assert.*;

import org.junit.Test;

public class BlockPatternsTest {

    @Test
    public void rasterIsBounded() {
        assertNull(BlockPatterns.raster(" ", 10, false));
        assertNull(BlockPatterns.raster("A", 129, true));
        var image = BlockPatterns.raster("Дом", 12, true);
        int count = 0;
        for (int y = 0; y < image.getHeight() / 2; y++)
            for (int x = 0; x < image.getWidth() / 2; x++) if (BlockPatterns.bits(image, x, y) != 0) count++;
        assertTrue(count > 5);
    }
}

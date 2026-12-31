/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ImageMosaic;
import java.awt.image.BufferedImage;
import java.util.Collections;
import org.junit.Test;

public class LittlePixelsTest {

    @Test
    public void packsFacingAndTransparentBorders() {
        for (int yaw : new int[] {0, 90, 180, 270}) {
            var image = new BufferedImage(17, 16, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 15, 0xff000000);
            image.setRGB(16, 0, 0xffffffff);
            var rows = ImageMosaic.convert(image, 17, 16, true, Collections.emptyList(), true);
            var size = ImageMosaic.faceCamera(rows, 17, 16, yaw);
            boolean z = size.z() > 1;
            var pixels = ImageMosaic.pack(rows, size, 16, z);
            assertEquals(2, pixels.grids().size());
            assertEquals(1, pixels.size().y());
            assertTrue(pixels.air().isEmpty());
            var bytes = LittlePixels.encode(pixels.grids(), 16, z);
            LittlePixels.decode(bytes, 2, (i, tag) -> {
                assertEquals(1, tag.getInteger("tilesCount"));
                var part = tag.getCompoundTag("t0");
                assertEquals(1, part.getInteger(z ? "bBox0maxX" : "bBox0maxZ"));
                assertEquals(part.getInteger("bBox0minY") + 1, part.getInteger("bBox0maxY"));
                assertEquals(part.getInteger("color") == 0 ? 0 : 15, part.getInteger("bBox0minY"));
                assertNotNull(TileVisuals.decode(TileMaterial.LITTLE_BLOCK, TileSnapshots.LITTLE, tag));
            });
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsIllegalDensity() {
        LittlePixels.encode(Collections.singletonList(new int[9]), 3, false);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsMalformedPixel() {
        var bytes = LittlePixels.encode(Collections.singletonList(new int[] {Integer.MIN_VALUE, 0, 0, 0}), 2, false);
        LittlePixels.decode(bytes, 1, (id, tag) -> fail());
    }
}

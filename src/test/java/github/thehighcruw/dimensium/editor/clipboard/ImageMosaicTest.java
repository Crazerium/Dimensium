/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import org.junit.Test;

public class ImageMosaicTest {

    @Test
    public void firstColumnStaysOnViewersLeftFromEveryHeading() {
        for (int i = 0; i < 4; i++) {
            var pixels = new java.util.ArrayList<ClipboardBlock>();
            pixels.add(new ClipboardBlock(Vec3DInt.from(0, 1, 0), "wool", 14));
            pixels.add(new ClipboardBlock(Vec3DInt.from(2, 1, 0), "wool", 0));
            Vec3DInt size = ImageMosaic.faceCamera(pixels, 3, 2, i * 90);
            assertEquals(i % 2 == 0 ? 3 : 1, size.x());
            assertEquals(i % 2 == 0 ? 1 : 3, size.z());
            assertEquals(i < 2 ? 2 : 0, pixels.get(0).offset().get(i % 2 == 0 ? 0 : 2));
            assertEquals(i < 2 ? 0 : 2, pixels.get(1).offset().get(i % 2 == 0 ? 0 : 2));
            assertEquals(14, pixels.get(0).meta());
        }
    }

    @Test
    public void decodesPngWithoutWritingToGameFiles() throws Exception {
        var file = java.io.File.createTempFile("dimensium-test", ".png");
        try {
            var pixels = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
            pixels.setRGB(1, 1, 0x808090a0);
            javax.imageio.ImageIO.write(pixels, "png", file);
            assertEquals(0x808090a0, ImageMosaic.load(file).getRGB(1, 1));
        } finally {
            java.nio.file.Files.deleteIfExists(file.toPath());
        }
    }

    @Test
    public void fitsWithoutStretching() {
        assertEquals(50, ImageMosaic.fit(200, 400, 100));
        assertEquals(1, ImageMosaic.fit(1, 400, 100));
        assertEquals(256, ImageMosaic.fit(300, 300, 300));
    }

    @Test
    public void mapsColorsFlipsRowsAndPreservesTransparencyOption() {
        var pixels = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        pixels.setRGB(1, 0, 0xfffc0101);
        pixels.setRGB(0, 1, 0xff0000fb);
        var colors = Arrays.asList(
                new ImageMosaic.Material("red", 1, 0xff0000), new ImageMosaic.Material("blue", 2, 0x0000ff));
        var blocks = ImageMosaic.convert(pixels, 2, 2, false, colors);
        assertEquals(2, blocks.size());
        assertEquals("red", blocks.get(0).registryName());
        assertEquals(1, blocks.get(0).offset().y());
        assertEquals("blue", blocks.get(1).registryName());
        assertEquals(2, blocks.get(1).meta());
        assertEquals(
                "minecraft:air",
                ImageMosaic.convert(pixels, 2, 2, true, colors).get(0).registryName());
    }
}

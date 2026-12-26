/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.elevation;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.Test;

public class HeightmapDataTest {

    @Test
    public void sixteenBitGrayIsLinearAndPreviewSizeIsBounded() throws Exception {
        BufferedImage img = new BufferedImage(2048, 2, BufferedImage.TYPE_USHORT_GRAY);
        img.getRaster().setSample(2047, 0, 0, 32768);
        img.getRaster().setSample(2047, 1, 0, 65535);
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, "png", bytes));
        var data = HeightmapData.fromStream("linear", new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(128, data.level(2047, 0, 2048, 2, 256));
        assertEquals(255, data.level(2047, 1, 2048, 2, 256));
        assertEquals(0, data.level(0, 0, 2048, 2, 256));
        assertEquals(2048, data.width());
        assertEquals(256 * 2 * 4, data.toRgbaBuffer().remaining());
    }
}

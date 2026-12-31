/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.Test;

public class BlueprintFramesTest {

    private static byte[] frame(int n, int color) throws IOException {
        var image = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 1, color);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    @Test
    public void pngCoverAndExtraFramesRoundTrip() throws Exception {
        var a = frame(16, -1);
        var b = frame(16, 0xff123456);
        var image = BlueprintFrames.join(Arrays.asList(a, b, a));
        var decoded = BlueprintFrames.split(image);
        assertEquals(3, decoded.size());
        assertArrayEquals(a, decoded.get(0));
        assertArrayEquals(b, decoded.get(1));
        assertEquals(-1, ImageIO.read(new java.io.ByteArrayInputStream(image)).getRGB(1, 1));
        image[image.length - 13] ^= 1;
        assertThrows(IOException.class, () -> BlueprintFrames.split(image));
    }

    @Test
    public void replacingCameraViewChangesOnlyTheCoverAndLeavesCancelledEditsUntouched() throws IOException {
        var first = frame(16, -1);
        var second = frame(16, 0);
        var replacement = frame(16, -65536);
        var frames = Arrays.asList(first, second);
        var saved = BlueprintFrames.split(BlueprintFrames.withCover(frames, replacement));
        assertArrayEquals(replacement, saved.get(0));
        assertArrayEquals(second, saved.get(1));
        assertSame(first, frames.get(0));
        assertThrows(IOException.class, () -> BlueprintFrames.withCover(frames, null));
        assertThrows(IOException.class, () -> BlueprintFrames.withCover(frames, frame(32, 1)));
    }

    @Test
    public void unequalFramesRejected() throws Exception {
        var a = frame(16, -1);
        var b = frame(32, -1);
        assertThrows(IOException.class, () -> BlueprintFrames.join(Arrays.asList(a, b)));
    }

    @Test
    public void smallFramesAreLimitedByBytesInsteadOfCount() throws IOException {
        var small = frame(16, 1);
        var frames = java.util.Collections.nCopies(4200, small);
        assertTrue(BlueprintFrames.fits(frames, small));
        assertEquals(4200, BlueprintFrames.split(BlueprintFrames.join(frames)).size());
        assertFalse(BlueprintFrames.fits(frames, new byte[BlueprintPng.MAX_PNG]));
    }
}

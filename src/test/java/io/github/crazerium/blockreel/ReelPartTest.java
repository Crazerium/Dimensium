/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class ReelPartTest {

    @Test
    public void animatedThumbnailChangesEvenWithinOneBlockFrame() {
        var a = clip();
        int[] colors = {0, 0xd09030};
        var left = ReelPartCover.draw(a, colors, 96, 0, 0);
        var right = ReelPartCover.draw(a, colors, 96, 9, 0);
        int[] p = left.getRGB(0, 0, 96, 96, null, 0, 96), q = right.getRGB(0, 0, 96, 96, null, 0, 96);
        assertTrue(Arrays.stream(p).anyMatch(i -> i != 0));
        assertTrue(Arrays.stream(q).anyMatch(i -> i != 0));
        assertFalse(Arrays.equals(p, q));
        assertArrayEquals(p, ReelPartCover.draw(a, colors, 96, 20, 0).getRGB(0, 0, 96, 96, null, 0, 96));
    }

    private static Reel clip() {
        var data = new Reel(3, 1, 1);
        data.palette.add("minecraft:stone@0");
        data.frames.add(new Reel.Frame(20, new int[] {1, 1, 1}));
        var turn = ReelPose.identity();
        turn[4] = 360;
        var slide = ReelPose.identity();
        slide[0] = 3;
        data.parts = Arrays.asList(
                new ReelPart(
                        "left",
                        new int[] {0},
                        Arrays.asList(new ReelPart.Key(0, 1, null), new ReelPart.Key(10, 0, turn))),
                new ReelPart(
                        "right",
                        new int[] {2},
                        Arrays.asList(new ReelPart.Key(3, 1, null), new ReelPart.Key(9, 1, slide))));
        return data;
    }

    @Test
    public void individualKeysLoopAndRespectLocalPivots() throws Exception {
        var data = clip();
        assertTrue(data.valid());
        var left = data.parts.get(0);
        var right = data.parts.get(1);
        assertArrayEquals(new int[] {1, 0, 2}, ReelPart.owners(data));
        assertArrayEquals(new double[] {.5, .5, .5}, left.centre(data), 0);
        assertArrayEquals(new double[] {2.5, .5, .5}, right.centre(data), 0);
        assertEquals(216, left.sample(6, 20)[4], .0001);
        assertEquals(1.5, right.sample(6, 20)[0], .0001);
        assertEquals(360, left.sample(-1, 20)[4], 0);
        assertArrayEquals(right.sample(19, 20), right.sample(-1, 20), 0);
        assertNull(left.sample(5, 8));
        assertNull(ReelPose.sample(data, 5));
        assertThrows(IOException.class, () -> left.with(10, new ReelPart.Key(0, 1, null)));
        assertFalse(left.with(10, null).keyed(10));
        assertTrue(left.keyed(10));
    }

    @Test
    public void masksAreDisjointAndInBounds() throws Exception {
        var reel = clip();
        assertArrayEquals(new boolean[] {false, true, true}, ReelPart.box(reel, "2 0 0 1 0 0"));
        assertThrows(IOException.class, () -> ReelPart.box(reel, "0 0 0 3 0 0"));
        reel.parts.get(1).cells[0] = 0;
        assertFalse(reel.valid());
        reel.parts.get(1).cells[0] = -1;
        assertFalse(reel.valid());
        reel.parts.get(1).cells[0] = reel.volume();
        assertFalse(reel.valid());
    }

    @Test
    public void roundTripAndRejectInvalidWirePose() throws Exception {
        var data = clip();
        var route = new ReelRoute();
        route.recordings = "parts";
        route.points.add(new double[] {0, 0, 0});
        route.points.add(new double[] {2, 0, 0});
        byte[] bytes = new ReelBundle(route, 0, Collections.singletonList(data)).encode();
        var read = ReelBundle.decode(bytes).models.get(0);
        var copy = ReelSession.inserted(null, 0, read);
        assertEquals(2, copy.tracks().size());
        assertEquals(1.5, copy.tracks().get(1).sample(6, 20)[0], .0001);
        assertArrayEquals(bytes, new ReelBundle(route, 0, Collections.singletonList(copy)).encode());
        java.nio.ByteBuffer.wrap(bytes).putFloat(bytes.length - 4, Float.NaN);
        assertThrows(IOException.class, () -> ReelBundle.decode(bytes));
    }

    @Test
    public void distantPoseUsesParentRotationAfterChildTranslation() {
        var data = clip();
        var parent = ReelPose.identity();
        parent[5] = 90;
        var part = data.tracks().get(1);
        var boxes = DistantRoutes.coarse(data, data.frames.get(0));
        assertEquals(3, boxes.size());
        assertArrayEquals(
                new double[] {-.5, 4, -.5, .5, 5, .5},
                DistantRoutes.partBounds(
                        data, boxes.get(2), DistantRoutes.axes(parent, 0), part.centre(data), part.sample(9, 20)),
                1e-6);
    }
}

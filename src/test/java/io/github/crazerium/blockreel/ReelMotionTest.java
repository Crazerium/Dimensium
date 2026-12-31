/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import static org.junit.Assert.*;

import java.util.Collections;
import org.junit.Test;

public class ReelMotionTest {

    @Test
    public void reorderingFramesKeepsTimeSlotsAndNames() {
        var a = new Reel(1, 1, 1);
        a.frames.add(new Reel.Frame(2, new int[] {0}));
        a.frames.add(new Reel.Frame(10, new int[] {1}));
        var b = new Reel(1, 1, 1);
        b.frames.add(new Reel.Frame(10, new int[] {1}, 0, null, "Рассвет"));
        b.frames.add(new Reel.Frame(2, new int[] {0}));
        ReelSession.keepTimes(a, b);
        assertEquals(2, b.frames.get(0).ticks);
        assertEquals("Рассвет", b.frames.get(0).label);
        assertEquals(10, b.frames.get(1).ticks);
        assertEquals(0, b.frames.get(1).cells[0]);
    }

    @Test
    public void patchAndEraseLeaveUnselectedCellsAndUndoSourceAlone() throws Exception {
        int[] before = {1, 2, 3, 4};
        boolean[] mask = {true, false, true, false};
        var patched = ReelSession.patch(before, mask, new int[] {9, 8, 7, 6});
        assertArrayEquals(new int[] {9, 2, 7, 4}, patched);
        assertArrayEquals(new int[] {0, 2, 0, 4}, ReelSession.patch(patched, mask, null));
        assertArrayEquals(new int[] {1, 2, 3, 4}, before);
        assertArrayEquals(new int[] {9, 2, 7, 4}, patched);
        assertThrows(java.io.IOException.class, () -> ReelSession.patch(before, new boolean[2], null));
        assertThrows(java.io.IOException.class, () -> ReelSession.patch(before, mask, new int[3]));
    }

    @Test
    public void freeCameraMovesAlongTheViewDirection() {
        var c = new ReelCamera();
        c.move(90, 0, 0, 0, 4);
        assertEquals(4, c.x, 1e-6);
        assertEquals(0, c.z, 1e-6);
        c.move(0, 90, 2, 1, 3);
        assertEquals(6, c.x, 1e-6);
        assertEquals(-2, c.y, 1e-6);
        assertEquals(0, c.z, 1e-6);
    }

    @Test
    public void distantBoundingBoxesFollowKeyframedScaleAndRotation() {
        var pose = ReelPose.identity();
        pose[5] = 90;
        pose[6] = 2;
        var bounds = DistantRoutes.bounds(new Reel(2, 2, 2), new int[] {0, 0, 0, 1, 1, 1}, DistantRoutes.axes(pose, 0));
        assertArrayEquals(new double[] {0, -1, -1, 1, 1, 0}, bounds, 1e-6);
    }

    @Test
    public void shiftsSelectedKeysAsOneAndStopsBeforeNeighbours() {
        int[] base = {0, 10, 20, 30, 40};
        var gesture = new ReelTiming(base, 1, 2, 22, false, 200, 400);
        gesture.update(230);
        assertArrayEquals(new int[] {0, 13, 23, 30, 40}, gesture.ticks);
        gesture.update(600);
        assertArrayEquals(new int[] {0, 19, 29, 30, 40}, gesture.ticks);
        gesture.update(-600);
        assertArrayEquals(new int[] {0, 1, 11, 30, 40}, gesture.ticks);
        gesture.update(200);
        assertArrayEquals(new int[] {0, 10, 20, 30, 40}, base);
        assertArrayEquals(base, gesture.ticks);
    }

    @Test
    public void scalesAroundPlayheadAndPreservesLoopAndMinimumDuration() {
        int[] base = {0, 10, 20, 30, 40};
        var gesture = new ReelTiming(base, 0, 3, 20, true, 100, 400);
        gesture.update(150);
        assertArrayEquals(new int[] {0, 15, 20, 25, 40}, gesture.ticks);
        gesture.update(50);
        assertArrayEquals(new int[] {0, 5, 20, 35, 40}, gesture.ticks);
        gesture.update(-500);
        assertArrayEquals(new int[] {0, 1, 20, 39, 40}, gesture.ticks);
        gesture.update(500);
        assertArrayEquals(new int[] {0, 19, 20, 21, 40}, gesture.ticks);
        for (int i = 1; i < base.length; i++) assertTrue(gesture.ticks[i] > gesture.ticks[i - 1]);
        int max = Reel.MAX_TICKS;
        var longKeys = new ReelTiming(new int[] {0, max, 2 * max, 3 * max}, 0, 2, 4, true, 0, 200);
        longKeys.update(1100);
        assertArrayEquals(longKeys.base, longKeys.ticks);
    }

    private static Reel moving() {
        var reel = new Reel(1, 1, 1);
        reel.frames.add(new Reel.Frame(10, new int[] {0}, 1));
        var pose = ReelPose.identity();
        pose[0] = 10;
        pose[4] = 360;
        pose[8] = 3;
        reel.frames.add(new Reel.Frame(10, new int[] {0}, 0, pose));
        return reel;
    }

    @Test
    public void holdsCellsAndSamplesTransformsAtFractionalTicks() {
        var clip = moving();
        assertEquals(1, clip.frame(5, false));
        var mid = ReelPose.sample(clip, 5);
        assertEquals(5, mid[0], 0);
        assertEquals(180, mid[4], 0);
        assertEquals(2, mid[8], 0);
        assertEquals(2.5f, ReelPose.sample(clip, 22.5)[0], 0);
        assertEquals(10, ReelPose.sample(clip, -1)[0], 0);
        clip.frames.get(0).blend = 2;
        assertEquals(2.5, ReelPose.sample(clip, 5)[0], 0);
        clip.frames.get(0).blend = 3;
        assertEquals(7.5, ReelPose.sample(clip, 5)[0], 0);
        clip.frames.get(0).blend = 4;
        assertEquals(1.25, ReelPose.sample(clip, 2.5)[0], 0);
        clip.frames.get(0).blend = 0;
        assertEquals(0, ReelPose.sample(clip, 9.99)[0], 0);
    }

    @Test
    public void poseRoundTripsOnVisualRoutesAndAcrossPalettes() throws Exception {
        var clip = moving();
        var route = new ReelRoute();
        route.recordings = "clip";
        route.points.add(new double[] {0, 0, 0});
        route.points.add(new double[] {2, 0, 0});
        var bytes = new ReelBundle(route, 0, Collections.singletonList(clip)).encode();
        var decoded = ReelBundle.decode(bytes).models.get(0);
        assertNull(decoded.frames.get(0).pose);
        assertArrayEquals(clip.frames.get(1).pose, decoded.frames.get(1).pose, 0);
        var pasted = ReelSession.inserted(null, 0, decoded);
        assertArrayEquals(clip.frames.get(1).pose, pasted.frames.get(1).pose, 0);
        assertArrayEquals(bytes, new ReelBundle(route, 0, Collections.singletonList(decoded)).encode());
        // The final pose is followed by the transition byte and one unsigned short cell.
        var wire = java.nio.ByteBuffer.wrap(bytes);
        int offset = bytes.length - Short.BYTES - 1 - 9 * Float.BYTES;
        assertEquals(10f, wire.getFloat(offset), 0);
        wire.putFloat(offset, Float.NaN);
        assertThrows(java.io.IOException.class, () -> ReelBundle.decode(bytes));
    }

    @Test
    public void rejectsInvalidOrExcessivePose() {
        var clip = moving();
        assertTrue(clip.valid());
        var f = clip.frames.get(1);
        f.pose[8] = 0;
        assertFalse(clip.valid());
        f.pose[8] = 33;
        assertFalse(clip.valid());
        f.pose[8] = 1;
        f.pose[0] = Float.POSITIVE_INFINITY;
        assertFalse(clip.valid());
        f.pose[0] = 0;
        f.pose[5] = Float.NaN;
        assertFalse(clip.valid());
        f.pose = new float[8];
        assertFalse(clip.valid());
        f.pose = null;
        assertTrue(clip.valid());
    }
}

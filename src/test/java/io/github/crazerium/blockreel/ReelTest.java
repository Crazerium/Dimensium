/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import static org.junit.Assert.*;

import org.junit.Test;

public class ReelTest {

    @Test
    public void routeWrapsAndPreservesSpeedOnReturn() {
        var route = new ReelCurve(java.util.Arrays.asList(new double[] {0, 2, 1}, new double[] {16, 2, 1}));
        assertArrayEquals(route.at(0), route.at(1), 1e-8);
        assertEquals(8, route.at(.25)[0], .05);
        assertEquals(16, route.at(.5)[0], .05);
        assertEquals(8, route.at(-.25)[0], .05);
    }

    @Test
    public void durationsOffsetsAndReverse() {
        var data = new Reel(1, 1, 1);
        data.frames.add(new Reel.Frame(2, new int[] {0}));
        data.frames.add(new Reel.Frame(3, new int[] {0}));
        assertTrue(data.valid());
        assertEquals(1, data.frame(-1, false));
        assertEquals(0, data.frame(1, false));
        assertEquals(1, data.frame(2, false));
        assertEquals(0, data.frame(5, false));
        assertEquals(1, data.frame(2, true));
        assertEquals(0, data.frame(3, true));
        data.frames.get(0).cells[0] = 1;
        assertFalse(data.valid());
        assertFalse(Reel.validSize(Integer.MAX_VALUE, 4, 4));
    }

    @Test
    public void routeFilesKeepPlaybackAndDoNotOverwrite() throws Exception {
        var root = java.nio.file.Files.createTempDirectory("reel");
        try {
            var data = new ReelRoute();
            data.recordings = "bus,truck";
            data.points.add(new double[] {0, 64, 0});
            data.points.add(new double[] {2, 66, 2});
            data.seed = 212;
            data.copies = 4;
            data.save(root, "street");
            var copy = ReelRoute.load(root, "street");
            assertEquals(data.recordings, copy.recordings);
            assertEquals(212, copy.seed);
            assertEquals(4, copy.copies);
            assertArrayEquals(data.points.get(1), copy.points.get(1), 0);
            try {
                data.save(root, "street");
                fail();
            } catch (java.nio.file.FileAlreadyExistsException expected) {
                assertTrue(java.nio.file.Files.exists(root.resolve("routes/street.json")));
            }
        } finally {
            java.nio.file.Files.deleteIfExists(root.resolve("routes/street.json"));
            java.nio.file.Files.deleteIfExists(root.resolve("routes"));
            java.nio.file.Files.deleteIfExists(root);
        }
    }

    @Test(expected = java.io.IOException.class)
    public void routeRejectsInvalidCoordinates() throws Exception {
        var data = new ReelRoute();
        data.recordings = "car";
        data.points.add(new double[] {0, 64, 0});
        data.points.add(new double[] {2, 66, Double.NaN});
        data.validate();
    }

    @Test
    public void sharedRouteTransfersInOrderAndRejectsCrossConnectionFragments() throws Exception {
        var data = new ReelRoute();
        data.recordings = "bus";
        data.points.add(new double[] {3, 41, 0});
        data.points.add(new double[] {12, 43, 5});
        var reel = new Reel(16, 16, 16);
        reel.palette.add("minecraft:stone@1");
        for (int i = 0; i < 5; i++) {
            int[] row = new int[4096];
            row[20 + i] = 1;
            reel.frames.add(new Reel.Frame(i + 1, row));
        }
        var bytes = new ReelBundle(data, 17123, java.util.Collections.singletonList(reel)).encode();
        var a = new ReelSync.Chunk(-5, bytes, 0);
        var b = new ReelSync.Chunk(-5, bytes, 24000);
        var receiver = new ReelSync.Receiver();
        receiver.accept(this, a);
        receiver.accept(new Object(), b);
        assertNull(receiver.take(this, -5));
        for (var part : new ReelSync.Chunk[] {a, b}) {
            var buffer = io.netty.buffer.Unpooled.buffer();
            try {
                part.toBytes(buffer);
                assertTrue(buffer.readableBytes() < 32768);
                var decoded = new ReelSync.Chunk();
                decoded.fromBytes(buffer);
                receiver.accept(this, decoded);
            } finally {
                buffer.release();
            }
        }
        assertNull(receiver.take(this, 1));
        var unpack = ReelBundle.decode(receiver.take(this, -5));
        assertEquals(17123L, unpack.start);
        assertEquals(5, unpack.models.get(0).frames.size());
        assertEquals(1, unpack.models.get(0).frames.get(4).cells[24]);
        assertNull(receiver.take(this, -5));
        receiver.accept(this, new ReelSync.Chunk(-5, new byte[0], 0));
        assertEquals(0, receiver.take(this, -5).length);
    }

    @Test
    public void sharesSeveralIndependentClocksAndAcceptsSingleLegacyRoutes() throws Exception {
        var path = new ReelRoute();
        path.recordings = "bus";
        path.points.add(new double[] {1, 41, 0});
        path.points.add(new double[] {6, 41, 0});
        var reel = new Reel(1, 1, 1);
        reel.frames.add(new Reel.Frame(18, new int[] {0}));
        var models = java.util.Collections.singletonList(reel);
        var first = new ReelBundle(path, 2, models).encode();
        var second = new ReelBundle(path, 37, models).encode();
        assertEquals(2L, ReelBundle.unpack(first).get(0).start);
        var data = ReelBundle.pack(java.util.Arrays.asList(first, second));
        var result = ReelBundle.unpack(data);
        assertEquals(2, result.size());
        assertEquals(2L, result.get(0).start);
        assertEquals(37L, result.get(1).start);
        org.junit.Assert.assertThrows(
                java.io.IOException.class, () -> ReelBundle.unpack(java.util.Arrays.copyOf(data, data.length - 1)));
        org.junit.Assert.assertThrows(
                java.io.IOException.class, () -> ReelBundle.pack(java.util.Collections.nCopies(9, first)));
        assertTrue(ReelBundle.unpack(new byte[0]).isEmpty());
    }

    @Test
    public void migratesOldRouteAndRoundTripsNewNamesWithoutRestartingClocks() {
        var tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setString("route", "first");
        tag.setLong("routeStart", 321);
        var state = new ReelWorld("test");
        state.readFromNBT(tag);
        state.routes.put("second", 555L);
        state.writeToNBT(tag);
        state.readFromNBT(tag);
        assertEquals(321L, (long) state.routes.get("first"));
        assertEquals(555L, (long) state.routes.get("second"));
        state.routes.clear();
        state.writeToNBT(tag);
        state.readFromNBT(tag);
        assertTrue(state.routes.isEmpty());
    }

    @Test
    public void distantFramesHaveBoundedGeometryAndSkipAir() {
        var reel = new Reel(16, 16, 16);
        int[] all = new int[4096];
        var frame = new Reel.Frame(10, all);
        assertTrue(DistantRoutes.coarse(reel, frame).isEmpty());
        all[4095] = 2;
        var last = DistantRoutes.coarse(reel, frame);
        assertEquals(1, last.size());
        org.junit.Assert.assertArrayEquals(new int[] {15, 15, 15, 16, 16, 16, 2}, last.get(0));
        java.util.Arrays.fill(all, 1);
        assertEquals(64, DistantRoutes.coarse(reel, frame).size());
    }
}

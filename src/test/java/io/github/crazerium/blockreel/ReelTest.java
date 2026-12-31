/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import static org.junit.Assert.*;

import org.junit.Test;

public class ReelTest {

    @Test
    public void storesUnicodeLabelsAndCameraWithoutChangingRecordingPath() throws Exception {
        var root = java.nio.file.Files.createTempDirectory("reel-info");
        var catalog = new ReelCatalog(root);
        catalog.update(new ReelCatalog.Info("clip", "Мост", "Город", "дорога,桥", 3));
        var loaded = new ReelCatalog(root).get("clip");
        assertEquals("Мост", loaded.label());
        assertEquals("Город", loaded.folder);
        assertTrue(loaded.matches("桥"));
        assertTrue(loaded.matches("мост"));
        assertEquals(3, loaded.turn);
        assertEquals("clip", loaded.key);
        assertThrows(java.io.IOException.class, () -> catalog.update(new ReelCatalog.Info("../name", "", "", "", 0)));
        assertEquals("Мост", new ReelCatalog(root).get("clip").label());
    }

    @Test
    public void thumbnailsFollowKeyAndViewOnNonSquareVolumes() {
        var data = new Reel(3, 2, 1);
        data.palette.add("minecraft:stone@0");
        // Two identical blocks on opposite ends of this diagonal project onto the same two pixels
        // from two angles. Distinct colors let the test detect their reversal.
        data.palette.add("minecraft:wool@14");
        data.frames.add(new Reel.Frame(7, new int[] {1, 0, 0, 0, 0, 2}));
        data.frames.add(new Reel.Frame(3, new int[] {0, 0, 0, 0, 0, 0}));
        var images = new java.util.HashSet<Integer>();
        for (int angle = 0; angle < 4; angle++) {
            var image = ReelArchive.render(data, new int[] {0, 0x88aacc, 0xee3322}, 96, 0, angle);
            images.add(java.util.Arrays.hashCode(image.getRGB(0, 0, 96, 96, null, 0, 96)));
            image = ReelArchive.render(data, new int[] {0, 0x88aacc, 0xee3322}, 96, 1, angle);
            assertArrayEquals(new int[96 * 96], image.getRGB(0, 0, 96, 96, null, 0, 96));
        }
        assertEquals(4, images.size());
    }

    @Test
    public void interpolationPreservesKeyTimesAndReversesExactly() {
        var reel = new Reel(1, 1, 1);
        reel.frames.add(new Reel.Frame(5, new int[] {0}, 1));
        reel.frames.add(new Reel.Frame(10, new int[] {0}, 3));
        assertEquals(0, reel.key(4));
        assertEquals(0, reel.frame(2, false));
        assertEquals(1, reel.frame(3, false));
        assertEquals(1, reel.frame(7, false));
        assertEquals(0, reel.frame(8, false));
        for (int i = 0; i < 15; i++) assertEquals(reel.frame(i, false), reel.frame(14 - i, true));
        assertEquals(10, Reel.switchTick(10, 0));
        assertEquals(7, Reel.switchTick(10, 2));
        assertEquals(5, Reel.switchTick(10, 4));
        reel.frames.get(0).blend = Reel.MODES;
        assertFalse(reel.valid());
    }

    @Test
    public void networkRoutesPreserveTimingAndRejectInvalidModes() throws Exception {
        var path = new ReelRoute();
        path.recordings = "blink";
        path.points.add(new double[] {1, 41, 0});
        path.points.add(new double[] {6, 41, 0});
        var reel = new Reel(1, 1, 1);
        reel.frames.add(new Reel.Frame(12, new int[] {0}));
        var bundle = new ReelBundle(path, 8, java.util.Collections.singletonList(reel));
        var legacy = bundle.encode();
        assertEquals(0, ReelBundle.decode(legacy).models.get(0).frames.get(0).blend);
        reel.frames.get(0).blend = 3;
        var bytes = bundle.encode();
        assertEquals(legacy.length + 1, bytes.length);
        assertEquals(3, ReelBundle.decode(bytes).models.get(0).frames.get(0).blend);
        bytes[bytes.length - 3] = (byte) 255;
        assertThrows(java.io.IOException.class, () -> ReelBundle.decode(bytes));
    }

    @Test
    public void portableRecordingHasVisibleCoverAndAllFrames() throws Exception {
        var src = new Reel(2, 1, 1);
        src.palette.add("minecraft:wool@5");
        src.frames.add(new Reel.Frame(4, new int[] {1, 0}));
        src.frames.add(new Reel.Frame(17, new int[] {0, 1}));
        var image = ReelArchive.cover(src, new int[] {0, 0xcc3311}, 128);
        byte[] bytes = ReelArchive.encode(src, image);
        var png = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        assertEquals(128, png.getWidth());
        int visible = 0;
        for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) if (png.getRGB(x, y) >>> 24 != 0) visible++;
        assertTrue(visible > 200);
        var loaded = ReelArchive.decode(bytes);
        assertEquals(src.palette, loaded.palette);
        assertEquals(21, loaded.duration());
        assertArrayEquals(new int[] {0, 1}, loaded.frames.get(1).cells);
        bytes[bytes.length - 18] ^= 1;
        try {
            ReelArchive.decode(bytes);
            fail("Corrupt recording accepted");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("corrupt"));
        }
    }

    @Test
    public void packsOnlyNamedRecordings() throws Exception {
        var dir = java.nio.file.Files.createTempDirectory("reel-pack");
        var src = java.nio.file.Files.createDirectories(dir.resolve("blockreels"));
        var reel = new Reel(1, 1, 1);
        reel.frames.add(new Reel.Frame(1, new int[] {0}));
        ReelFiles.export(src.resolve("clip.json"), reel);
        var zip = ReelArchive.zip(src, java.util.Collections.singletonList("clip"));
        try (var check = new java.util.zip.ZipFile(zip.toFile())) {
            assertEquals(1, check.size());
            assertNotNull(check.getEntry("clip.json"));
        }
        try {
            ReelArchive.source(src, "../other");
            fail("Unexpected path");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("Invalid"));
        }
    }

    @Test
    public void transferRemapsBlockMetadataAndPreservesBothInputs() throws Exception {
        var src = new Reel(2, 1, 1);
        src.palette.add("minecraft:wool@5");
        src.palette.add("minecraft:stone@0");
        src.frames.add(new Reel.Frame(4, new int[] {1, 2}));
        src.frames.add(new Reel.Frame(20, new int[] {0, 1}));
        var dst = new Reel(2, 1, 1);
        dst.palette.add("minecraft:stone@0");
        dst.frames.add(new Reel.Frame(9, new int[] {1, 1}));
        var merged = ReelSession.inserted(dst, 1, src);
        org.junit.Assert.assertTrue(merged.valid());
        org.junit.Assert.assertEquals(33, merged.duration());
        org.junit.Assert.assertArrayEquals(new int[] {2, 1}, merged.frames.get(1).cells);
        org.junit.Assert.assertArrayEquals(new int[] {0, 2}, merged.frames.get(2).cells);
        org.junit.Assert.assertEquals("minecraft:wool@5", merged.palette.get(2));
        org.junit.Assert.assertArrayEquals(new int[] {1, 2}, src.frames.get(0).cells);
        org.junit.Assert.assertEquals(1, dst.frames.size());
        org.junit.Assert.assertEquals(2, dst.palette.size());
    }

    @Test(expected = java.io.IOException.class)
    public void refusesToReshapeCopiedFrames() throws Exception {
        var src = new Reel(2, 1, 1);
        src.frames.add(new Reel.Frame(3, new int[] {0, 0}));
        ReelSession.inserted(new Reel(1, 1, 2), 0, src);
    }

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

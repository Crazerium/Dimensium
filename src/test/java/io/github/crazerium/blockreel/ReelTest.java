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
}

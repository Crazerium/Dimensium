/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import org.junit.Test;

public class WorldViewScreenTest {

    @Test
    public void worldCameraFollowsMinecraftYawAndPitch() {
        assertArrayEquals(new double[] {0, 0, 1}, WorldViewScreen.motion(0, 0, 1, 0, 0, 1), 1e-7);
        assertArrayEquals(new double[] {-1, 0, 0}, WorldViewScreen.motion(90, 0, 1, 0, 0, 1), 1e-7);
        assertArrayEquals(new double[] {0, 1, 0}, WorldViewScreen.motion(0, -90, 1, 0, 0, 1), 1e-7);
        var d = WorldViewScreen.motion(0, 0, 1, 1, 1, 2);
        assertEquals(4, d[0] * d[0] + d[1] * d[1] + d[2] * d[2], 1e-6);
    }
}

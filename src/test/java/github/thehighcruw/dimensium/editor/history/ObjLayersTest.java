/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import org.junit.Test;

public class ObjLayersTest {

    @Test
    public void channelLayersKeepTheirUvAndDoNotHideBehindTheCable() {
        var layers = new ObjLayers();
        float[] base = {0, 0, .5f, 0, 0, 1, 0, .5f, 1, 0, 1, 1, .5f, 1, 1, 0, 1, .5f, 0, 1};
        float[] first = base.clone(), second = base.clone(), adjacent = base.clone();
        for (int i = 0; i < 20; i += 5) adjacent[i]++;
        layers.separate(base);
        layers.separate(first);
        layers.separate(second);
        layers.separate(adjacent);
        for (int i = 0; i < 20; i++) {
            if (i % 5 == 2) {
                assertEquals(.5f, base[i], 0);
                assertEquals(.5f, adjacent[i], 0);
                assertTrue(base[i] < first[i] && first[i] < second[i]);
            } else {
                assertEquals(base[i], first[i], 0);
                assertEquals(base[i], second[i], 0);
            }
        }
    }

    @Test
    public void inwardFacesAndOtherBlocksHaveSeparateLayers() {
        var layers = new ObjLayers();
        float[] outside = {0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1};
        float[] inside = {0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 1, 1, 0, 1, 1, 1, 0, 0, 1, 0};
        layers.separate(outside);
        layers.separate(inside);
        assertEquals(0, inside[2], 0);
        layers.separate(inside);
        assertTrue(inside[2] < 0);
        assertFalse(ObjLayers.supports("net.minecraft.block.BlockGlass"));
    }
}

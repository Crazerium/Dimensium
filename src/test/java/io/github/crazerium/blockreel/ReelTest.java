/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import static org.junit.Assert.*;

import org.junit.Test;

public class ReelTest {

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
}

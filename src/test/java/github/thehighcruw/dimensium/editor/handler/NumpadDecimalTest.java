/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import org.junit.Test;

public class NumpadDecimalTest {

    @Test
    public void decimalUsesPhysicalKeyAndDoesNotAdvanceTheBuffer() {
        ByteBuffer keys = ByteBuffer.allocate(256);
        keys.put(220, (byte) 1);
        assertFalse(NumpadDecimal.pressed(keys));
        keys.put(99, (byte) 1);
        assertTrue(NumpadDecimal.pressed(keys));
        assertEquals(0, keys.position());
        keys.limit(99);
        assertFalse(NumpadDecimal.pressed(keys));
    }
}

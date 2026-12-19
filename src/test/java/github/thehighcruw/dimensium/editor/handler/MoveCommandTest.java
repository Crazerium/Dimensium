/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.*;

import org.junit.Test;

public class MoveCommandTest {

    @Test
    public void signedProductsAndIncompleteInput() {
        assertEquals(-45f, MoveCommand.evaluate("45*-1"), .001f);
        assertEquals(96f, MoveCommand.evaluate("32*3"), .001f);
        assertEquals(-2.5f, MoveCommand.evaluate("-5/2"), .001f);
        assertTrue(Float.isNaN(MoveCommand.evaluate("20*")));
        assertTrue(Float.isNaN(MoveCommand.evaluate("3/0")));
        assertTrue(Float.isNaN(MoveCommand.evaluate("1e8")));
        assertEquals(-1f, MoveCommand.evaluate("-"), 0);
        assertEquals(-.5f, MoveCommand.evaluate("-.5"), 0);
        assertEquals(6f, MoveCommand.evaluate("1+3*4/2-1"), 0);
        for (String invalid : new String[] {".", "1.2.3", "1/", "5*/2", "2+", "1+NaN", "0/0", "1000001", "2;exit()"})
            assertTrue(invalid, Float.isNaN(MoveCommand.evaluate(invalid)));
    }
}

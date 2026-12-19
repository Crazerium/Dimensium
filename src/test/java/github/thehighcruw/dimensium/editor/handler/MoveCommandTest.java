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
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static github.thehighcruw.dimensium.shared.BlockColorCache.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class ColourFieldTest {

    @Test
    public void tileCandidatesStayExcludedEvenWhenEveryCategoryIsEnabled() {
        int all = CAT_SOLID | CAT_TRANSLUCENT | CAT_TILE_ENTITY;
        assertTrue(SelectionOps.colourAllowed(CAT_SOLID, all));
        assertTrue(SelectionOps.colourAllowed(CAT_TRANSLUCENT, all));
        assertFalse(SelectionOps.colourAllowed(CAT_TILE_ENTITY, all));
        assertFalse(SelectionOps.colourAllowed(CAT_SOLID | CAT_TILE_ENTITY, all));
        assertFalse(SelectionOps.colourAllowed(CAT_TRANSLUCENT | CAT_TILE_ENTITY, all));
        assertFalse(SelectionOps.colourAllowed(CAT_TRANSLUCENT, CAT_SOLID));
    }
}

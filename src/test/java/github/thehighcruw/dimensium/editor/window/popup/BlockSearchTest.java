/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import static org.junit.Assert.*;

import org.junit.Test;

public class BlockSearchTest {

    @Test
    public void wordsCanBePartialAndOutOfOrder() {
        assertTrue(BlockPickerPopup.containsTerms("structural concrete", new String[] {"conc", "stru"}));
        assertFalse(BlockPickerPopup.containsTerms("concrete", new String[] {"stru", "conc"}));
    }
}

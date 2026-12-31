/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LibraryCompletionTest {

    @Test
    public void appendsDelimiterOnlyToTags() {
        assertEquals("дом, башня, ", LibraryCompletion.complete("дом, ба", 4, "башня", true));
        assertEquals("башня, ", LibraryCompletion.complete("ба", 0, "башня", true));
        assertEquals("башня", LibraryCompletion.complete("ба", 0, "башня", false));
    }
}

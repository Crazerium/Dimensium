/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import static org.junit.Assert.*;

import java.io.File;
import java.util.Arrays;
import org.junit.Test;

public class BlueprintTransfersTest {

    @Test
    public void filteredSelectionKeepsHiddenItemsAndSupportsIndividualToggles() {
        var view = new BlueprintTransfers();
        File a = new File("a"), b = new File("b"), c = new File("c");
        view.select(a, false);
        view.select(b, true);
        view.toggleGroup(Arrays.asList(b, c));
        assertEquals(Arrays.asList(a, b, c), new java.util.ArrayList<>(view.selected));
        view.toggleGroup(Arrays.asList(b, c));
        assertEquals(java.util.Collections.singleton(a), view.selected);
        view.select(b, false);
        assertEquals(java.util.Collections.singleton(b), view.selected);
        view.select(b, true);
        assertTrue(view.selected.isEmpty());
    }
}

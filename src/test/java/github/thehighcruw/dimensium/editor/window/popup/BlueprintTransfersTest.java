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

    @Test
    public void gridShrinksToOneColumnAndStaysWithinThumbnailLimits() {
        assertEquals(1, BlueprintTransfers.columns(120));
        assertEquals(2, BlueprintTransfers.columns(164));
        assertTrue(BlueprintTransfers.columns(3000) > 12);
        for (int width = 80; width <= 3000; width++) {
            int count = BlueprintTransfers.columns(width);
            float size = BlueprintTransfers.cellSize(width, count);
            assertTrue(size >= 80 && size <= 160);
            assertTrue(size * count + (count - 1) * BlueprintTransfers.GAP <= width + .01);
        }
    }
}

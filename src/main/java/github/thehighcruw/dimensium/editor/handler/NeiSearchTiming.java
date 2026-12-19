/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import codechicken.nei.ItemList;
import codechicken.nei.ItemPanels;
import codechicken.nei.LayoutManager;
import github.thehighcruw.dimensium.Dimensium;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;

/**
 * Approximate time from the last observed change to NEI publishing a new result list.
 * Never install an ItemFilter, read tooltips, or log search text. Only sample an open inventory.
 */
final class NeiSearchTiming {

    private static final long SLOW = 2_000_000_000L;
    private static String query;
    private static Object results;
    private static long changed;
    private static boolean disabled;

    private NeiSearchTiming() {}

    static void tick(GuiScreen screen) {
        if (disabled) return;
        if (!(screen instanceof GuiContainer)) {
            clear();
            return;
        }
        try {
            if (!ItemList.loadFinished || LayoutManager.searchField == null) {
                clear();
                return;
            }
            String current = LayoutManager.searchField.text();
            Object published = ItemPanels.itemPanel.realItems;
            long elapsed = observe(current, published, System.nanoTime());
            if (elapsed >= SLOW) {
                Dimensium.logger.info(
                        "NEI result list changed after {} ms ({} indexed items)",
                        elapsed / 1_000_000L,
                        ItemList.items.size());
            }
        } catch (LinkageError | RuntimeException ex) {
            // A different NEI version should only disable the timing probe.
            disabled = true;
            clear();
            Dimensium.logger.debug("NEI search timing unavailable", ex);
        }
    }

    static long observe(String current, Object published, long now) {
        long elapsed = 0;
        if (query == null || !query.equals(current)) {
            changed = query == null || published != results || current.isEmpty() ? 0 : now;
            query = current;
        } else if (changed != 0 && published != results) {
            elapsed = now - changed;
            changed = 0;
        }
        results = published;
        return elapsed;
    }

    static void clear() {
        query = null;
        results = null;
        changed = 0;
    }
}

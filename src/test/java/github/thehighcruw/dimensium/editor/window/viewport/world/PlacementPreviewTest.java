/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import org.junit.Test;

public class PlacementPreviewTest {

    @Test
    public void cacheOnlyUsesBoundedGeometryWithoutSnapshotsOrRemovals() {
        var preview = ChangeProposal.forPreview();
        var rgb = new int[] {1, 0, 0x123456, TileMaterial.RGB};
        for (long i = 0; i < 65536; i++) preview.proposed.put(i, rgb);
        assertTrue(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {1, 0, 25});
        assertFalse(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {0, 0});
        assertFalse(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {1, 0, 12, TileMaterial.SHAPE});
        assertFalse(PlacementPreview.cacheable(preview));
        for (long i = 0; i <= 131072; i++) preview.proposed.put(i, rgb);
        assertFalse(PlacementPreview.cacheable(preview));
    }
}

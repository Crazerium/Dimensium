/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import org.junit.Test;

public class PlacementPreviewTest {

    @Test
    public void cacheKeepsMixedCellsButRejectsRemovalsAndOversizeSurfaces() {
        var preview = ChangeProposal.forPreview();
        var rgb = new int[] {1, 0, 0x123456, TileMaterial.RGB};
        for (long i = 0; i < 65536; i++) preview.proposed.put(i, rgb);
        assertTrue(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {1, 0, 25});
        assertTrue(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {0, 0});
        assertFalse(PlacementPreview.cacheable(preview));
        preview.proposed.put(0L, new int[] {1, 0, 12, TileMaterial.SHAPE});
        assertTrue(PlacementPreview.cacheable(preview));
        for (long i = 0; i <= 131072; i++) preview.proposed.put(i, rgb);
        assertFalse(PlacementPreview.cacheable(preview));
    }

    @Test
    public void largeSolidVolumeCachesItsSurfaceWithoutWrappingWorldHeight() {
        var preview = ChangeProposal.forPreview();
        var rgb = new int[] {1, 0, 0xabcdef, TileMaterial.RGB};
        for (int y = 0; y < 52; y++)
            for (int x = 0; x < 52; x++)
                for (int z = 0; z < 52; z++) preview.proposed.put(ChangeProposal.packKey(x, y, z), rgb);
        preview.proposed.put(ChangeProposal.packKey(5, 255, 5), rgb);
        assertTrue(PlacementPreview.cacheable(preview));
        var surface = PlacementPreview.surface(preview, Vec3DInt.ZERO);
        org.junit.Assert.assertEquals(52 * 52 * 52 - 50 * 50 * 50 + 1, surface.size());
        assertTrue(surface.contains(Vec3DInt.from(5, 0, 5)));
        var ghost = new GhostBlockAccess(preview.proposed);
        assertFalse(ghost.hiddenFace(5, 0, 5, 0));
        assertTrue(ghost.hiddenFace(5, 0, 5, 1));
    }
}

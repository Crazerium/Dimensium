/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.mask.MaskRole;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.world.World;
import org.junit.Test;

public class PlacementPreviewTest {

    @Test
    public void cacheKeepsMixedAndLargeSurfacesButRejectsRemovals() {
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
        preview.proposed.put(0L, new int[] {1, 0, 25});
        assertTrue(PlacementPreview.cacheable(preview));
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

    @Test
    public void translationsShareGeometryButKeepWorldPositionsAndDontWrapY() {
        var p = ChangeProposal.forPreview();
        var data = new int[] {7, 2, 15, 4};
        p.proposed.put(ChangeProposal.packKey(-10, 0, 5), data);
        var a = p.translated(Vec3DInt.from(5, 60, 3));
        var b = a.translated(Vec3DInt.from(3, 195, -33));
        assertSame(p.geometryKey(), b.geometryKey());
        assertArrayEquals(new int[] {-2, 255, -25, 7, 2, 15, 4}, b.toOps().get(0));
        assertSame(data, b.proposed.get(ChangeProposal.packKey(-2, 255, -25)));
        assertFalse(b.proposed.containsKey(ChangeProposal.packKey(-2, 0, -25)));
        assertArrayEquals(new int[] {-10, 0, 5, 7, 2, 15, 4}, p.toOps().get(0));
    }

    @Test
    public void sectionBoundsAndClipPlanesWorkAcrossNegativeCoordinates() {
        var grouped = PlacementPreview.split(
                java.util.Arrays.asList(Vec3DInt.from(-16, 0, -1), Vec3DInt.from(-1, 15, -16), Vec3DInt.from(0, 0, 0)));
        assertEquals(2, grouped.size());
        assertEquals(-16, grouped.get(0).x);
        assertEquals(2, grouped.get(0).positions.size());
        float[] m = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        assertTrue(PreviewFrustum.visible(m, 1, 0, 0, 1));
        assertFalse(PreviewFrustum.visible(m, -3, 0, 0, 1));
        assertFalse(PreviewFrustum.visible(m, 0, 0, 4, 1));
    }

    @Test
    public void maskFollowsTranslationButReusesOnlyUnchangedRelativeGeometry() {
        var p = ChangeProposal.forPreview();
        p.proposed.put(ChangeProposal.packKey(0, 10, 0), new int[] {1, 0});
        p.proposed.put(ChangeProposal.packKey(1, 10, 0), new int[] {2, 0});
        var renderer = new PlacementPreview();
        var mask = new ToolMask("positive x") {

            @Override
            public boolean test(World world, Vec3DInt pos) {
                return pos.x() > 0;
            }

            @Override
            public String toMaskString() {
                return "x>0";
            }
        };
        var a = renderer.visible(p, null, mask);
        assertSame(a, renderer.displayed(p));
        assertEquals(1, a.proposed.size());
        var moved = p.translated(Vec3DInt.from(0, 1, 0));
        renderer.retain(moved);
        var b = renderer.visible(moved, null, mask);
        assertSame(a.geometryKey(), b.geometryKey());
        assertTrue(b.proposed.containsKey(ChangeProposal.packKey(1, 11, 0)));
        var across = moved.translated(Vec3DInt.from(1, 0, 0));
        var c = renderer.visible(across, null, mask);
        assertEquals(2, c.proposed.size());
        assertNotSame(b.geometryKey(), c.geometryKey());
        assertEquals(1, b.proposed.size());
        mask.setRole(MaskRole.SOURCE);
        assertSame(across, renderer.visible(across, null, mask));
        assertSame(across, renderer.displayed(across));
    }
}

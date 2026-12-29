/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.mask.MaskRole;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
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

    @Test
    public void partialModeRechecksGroupsWithoutMovingThePreview() throws ReflectiveOperationException {
        var entries = new NBTTagList();
        var input = ChangeProposal.forPreview();
        for (int half = 0; half < 2; half++) {
            var tag = new NBTTagCompound();
            tag.setString("type", "pcl.opensecurity.tileentity.TileEntitySecureDoor");
            tag.setString("block", "opensecurity:securityDoor");
            tag.setIntArray("offset", new int[] {0, half, 0});
            tag.setInteger("meta", 8 * half);
            entries.appendTag(tag);
            input.proposed.put(ChangeProposal.packKey(0, 10 + half, 0), new int[] {1, 8 * half, 90 + half});
        }
        long neighbour = ChangeProposal.packKey(1, 10, 0);
        input.proposed.put(neighbour, new int[] {2, 0});
        var mask = new ToolMask("lower layer") {

            @Override
            public boolean test(World world, Vec3DInt pos) {
                return pos.y() == 10;
            }

            @Override
            public String toMaskString() {
                return "y=10";
            }
        };
        var renderer = new PlacementPreview();
        var paste = ClipboardPlacementState.INSTANCE;
        var groups = ClipboardPlacementState.class.getDeclaredField("groups");
        groups.setAccessible(true);
        var previousGroups = groups.get(paste);
        var previousPreview = paste.preview;
        boolean previousMode = paste.allowPartial;
        try {
            groups.set(paste, new TileGroups(entries).index(90));
            paste.preview = input;
            paste.allowPartial = false;
            var strict = renderer.visible(input, null, mask);
            assertEquals(2, strict.proposed.size());
            paste.allowPartial = true;
            var partial = renderer.visible(input, null, mask);
            assertEquals(java.util.Collections.singleton(neighbour), partial.proposed.keySet());
            assertEquals(2, strict.proposed.size());
            paste.allowPartial = false;
            assertEquals(strict.proposed, renderer.visible(input, null, mask).proposed);
        } finally {
            groups.set(paste, previousGroups);
            paste.preview = previousPreview;
            paste.allowPartial = previousMode;
        }
    }

    @Test
    public void editsInvalidateOnlyAdjacentSectionsAndMixedVolumesKeepSpecialParts() {
        var p = ChangeProposal.forPreview();
        for (int x = 14; x <= 16; x++)
            for (int y = 4; y <= 6; y++)
                for (int z = 4; z <= 6; z++)
                    p.proposed.put(ChangeProposal.packKey(x, y, z), new int[] {1, 0, 42, TileMaterial.RGB});
        assertEquals(26, PlacementPreview.geometry(p, Vec3DInt.ZERO).size());
        var q = ChangeProposal.forPreview();
        q.proposed.putAll(p.proposed);
        q.proposed.put(ChangeProposal.packKey(15, 5, 5), new int[] {2, 0, 1234});
        assertEquals(27, PlacementPreview.geometry(q, Vec3DInt.ZERO).size());
        var dirty = PlacementPreview.changed(p, Vec3DInt.ZERO, q, Vec3DInt.ZERO);
        assertEquals(2, dirty.size());
        assertTrue(dirty.contains(Vec3DInt.ZERO));
        assertTrue(dirty.contains(Vec3DInt.from(16, 0, 0)));
        var d = Vec3DInt.from(4, 10, -60);
        assertTrue(
                PlacementPreview.changed(p, Vec3DInt.ZERO, p.translated(d), d).isEmpty());
    }

    @Test
    public void precomputedLayoutIsValidOnlyForTheSameRelativeCoordinates() {
        var p = ChangeProposal.forPreview();
        p.proposed.put(ChangeProposal.packKey(6, 10, 5), new int[] {2, 1});
        var first = Vec3DInt.from(3, 9, 4);
        var next = ChangeProposal.forPreview();
        next.proposed.putAll(p.proposed);
        var layout = new PreviewLayout(next, first, p, first, java.util.Collections.emptySet());
        assertTrue(layout.dirty.isEmpty());
        var by = Vec3DInt.from(-4, 1, 27);
        assertTrue(layout.matches(next.translated(by), first.plus(by)));
        assertFalse(layout.matches(next.translated(by), first));
        assertTrue(layout.compared(p, first));
        assertFalse(layout.compared(next, first));
    }

    @Test
    public void farSectionsKeepThinStructuresAndNegativeOrigins() {
        var points = java.util.Arrays.asList(
                Vec3DInt.from(-16, 40, -2), Vec3DInt.from(-15, 40, -1), Vec3DInt.from(-1, 40, -2));
        int[] out = PreviewLod.boxes(PlacementPreview.split(points).get(0));
        assertArrayEquals(new int[] {-16, 40, -2, -14, 41, 0, -1, 40, -2, 0, 41, -1}, out);
    }

    @Test
    public void outlineMovesWithoutRebuildingAndChangesAtHalfPlanes() {
        var p = ChangeProposal.forPreview();
        p.proposed.put(ChangeProposal.packKey(10, 2, 1), new int[] {1, 0});
        p.cachedEdgeMask = new java.util.HashMap<>();
        p.wireCacheSize = 1;
        p.wireOrigin = Vec3DInt.from(10, 2, 1);
        var q = p.translated(Vec3DInt.from(-30, 1, 0));
        assertSame(p.cachedEdgeMask, q.cachedEdgeMask);
        assertEquals(Vec3DInt.from(-20, 3, 1), q.wireOrigin);
        assertEquals(PreviewWire.key(Vec3DDouble.from(.1, -.2, 0)), PreviewWire.key(Vec3DDouble.from(.5, -.1, 0)));
        assertFalse(
                PreviewWire.key(Vec3DDouble.from(.5, -.1, 0)).equals(PreviewWire.key(Vec3DDouble.from(.51, -.1, 0))));
    }
}

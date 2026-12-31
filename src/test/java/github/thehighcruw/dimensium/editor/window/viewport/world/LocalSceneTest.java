/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import org.junit.Test;

public class LocalSceneTest {

    @Test
    public void clipsAtWorldEdgesAndKeepsVerticalSlicesDistinct() {
        var scene = new LocalScene();
        scene.center(new Vec3DInt(-30000000, 0, 29999999));
        assertEquals(new Vec3DInt(-30000000, 0, 29999980), scene.corner());
        assertEquals(scene.corner().plus(19, 19, 19), scene.position(7999));
        assertEquals(scene.corner().plus(0, 1, 0), scene.position(400));
        scene.move(4, 256, -2);
        assertEquals(new Vec3DInt(-29999996, 236, 29999978), scene.corner());
    }

    @Test
    public void scansInBatchesAndOnlyRebuildsWhenCellsChange() {
        var scene = new LocalScene();
        scene.center(new Vec3DInt(0, 80, 0));
        var edits = ChangeProposal.forPreview();
        for (int i = 0; i < 8000; i++) edits.proposed.put(ChangeProposal.packKey(scene.position(i)), new int[] {0, 0});
        var last = ChangeProposal.packKey(scene.position(7999));
        edits.proposed.put(last, new int[] {1, 12});
        for (int i = 0; i < 15; i++) assertFalse(scene.advance(null, edits, 1));
        assertTrue(scene.occupied.isEmpty());
        assertTrue(scene.advance(null, edits, 1));
        assertEquals(1, scene.occupied.size());
        assertArrayEquals(new int[] {1, 12}, scene.occupied.get(last));
        for (int i = 0; i < 16; i++) assertFalse(scene.advance(null, edits, 1000000000L));
        edits.proposed.put(last, new int[] {0, 0});
        for (int i = 0; i < 15; i++) assertFalse(scene.advance(null, edits, 2000000000L));
        assertTrue(scene.advance(null, edits, 2000000000L));
        assertTrue(scene.occupied.isEmpty());
    }
}

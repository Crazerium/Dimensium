/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import static org.junit.Assert.assertEquals;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import org.junit.Test;

public class GhostBlockAccessTest {

    @Test
    public void neighborsAboveAndBelowTheWorldDoNotWrap() {
        var blocks = new java.util.HashMap<Long, int[]>();
        blocks.put(ChangeProposal.packKey(2, 0, 3), new int[] {1, 4});
        blocks.put(ChangeProposal.packKey(2, 255, 3), new int[] {1, 7});
        var access = new GhostBlockAccess(blocks, Vec3DInt.from(2, 1, 3));
        assertEquals(0, access.getBlockMetadata(0, -2, 0));
        assertEquals(4, access.getBlockMetadata(0, -1, 0));
        assertEquals(7, access.getBlockMetadata(0, 254, 0));
        assertEquals(0, access.getBlockMetadata(0, 255, 0));
    }
}

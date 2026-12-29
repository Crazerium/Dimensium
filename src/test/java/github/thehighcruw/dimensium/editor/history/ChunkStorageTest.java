/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class ChunkStorageTest {

    @Test
    public void movingATileWithinTheChunkCreditsOnlyVacatedCellsOnce() {
        var usage = new ChunkTileUsage.Usage();
        int[] destination = {-3, 80, -16};
        int[] source = {-8, 80, -16};
        usage.set(-8, 80, -16, 80);
        usage.set(-3, 80, -16, 20);
        assertFalse(usage.plan(destination, 90, 100));
        usage.vacate(destination);
        assertSame(destination, usage.overflow(100));
        usage.vacate(source);
        usage.vacate(source);
        assertTrue(usage.needsGroup());
        assertNull(usage.overflow(100));
        assertFalse(usage.plan(destination, 11, 100));
        assertSame(destination, usage.overflow(100));
    }

    @Test
    public void anvilUsesZlibAndCountsAdditionalModData() throws Exception {
        var root = new NBTTagCompound();
        var level = new NBTTagCompound();
        root.setTag("Level", level);
        level.setIntArray("HeightMap", new int[256]);
        assertEquals(0, ChunkStorage.extraBytes(root));
        var bytes = new byte[1050000];
        root.setByteArray("forgeData", bytes);
        level.setInteger("mod:level", 12);
        assertTrue(ChunkStorage.extraBytes(root) > bytes.length);
        assertTrue(ChunkStorage.compressedSize(root) < ChunkStorage.MAX_BYTES);
        new java.util.Random(1987).nextBytes(bytes);
        assertTrue(ChunkStorage.compressedSize(root) > ChunkStorage.MAX_BYTES);
        assertEquals(255, (ChunkStorage.MAX_BYTES + 5) / 4096 + 1);
        assertEquals(256, (ChunkStorage.MAX_BYTES + 6) / 4096 + 1);
    }
}

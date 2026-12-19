/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class TileSnapshotsTest {

    @Test
    public void copiesBeamModeAndDirectionButNeverEnergyOrLiveState() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setByte("teDirection", (byte) 4);
        tag.setInteger("teState", 2);
        assertEquals(2, TileSnapshots.fixture(tag, true).getInteger("teState"));
        tag.setByte("teMode", (byte) 1);
        assertNull(TileSnapshots.fixture(tag, true));
        tag.setDouble("storageEU", 300);
        NBTTagCompound copy = TileSnapshots.fixture(tag, false);
        assertEquals(4, copy.getByte("teDirection"));
        assertFalse(copy.hasKey("storageEU"));
        assertFalse(copy.hasKey("teMode"));
        tag.setByte("teMode", (byte) 0);
        assertNull(TileSnapshots.fixture(tag, true));
    }

    @Test
    public void onlyStandaloneDecorativeMicroblocksCanBeCloned() {
        NBTTagCompound tag = new NBTTagCompound();
        assertFalse(TileSnapshots.plainMicroblocks(tag));
        tag.setInteger("tilesCount", 1);
        NBTTagCompound part = new NBTTagCompound();
        part.setString("tID", "BlockTileColored");
        tag.setTag("t0", part);
        assertTrue(TileSnapshots.plainMicroblocks(tag));
        part.setBoolean("isStructure", true);
        assertFalse(TileSnapshots.plainMicroblocks(tag));
        part.setBoolean("isStructure", false);
        part.setString("tID", "BlockTileEntity");
        assertFalse(TileSnapshots.plainMicroblocks(tag));
        tag.setInteger("tilesCount", 5000);
        assertFalse(TileSnapshots.plainMicroblocks(tag));
    }
}

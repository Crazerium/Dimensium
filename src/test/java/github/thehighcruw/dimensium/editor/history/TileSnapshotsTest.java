/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.BlockColorCache;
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
        assertTrue(TileSnapshots.matchesLamp(tag, copy));
        tag.setString("owner", "another player");
        assertFalse(TileSnapshots.matchesLamp(tag, copy));
        tag.removeTag("owner");
        tag.setByte("teDirection", (byte) 1);
        assertFalse(TileSnapshots.matchesLamp(tag, copy));
        tag.setByte("teMode", (byte) 0);
        assertNull(TileSnapshots.fixture(tag, true));
    }

    public static final class TestContainer {

        public java.util.List<Object> getTiles() {
            return java.util.Collections.singletonList(new Object());
        }
    }

    @Test
    public void rejectsSkippedMicroblocksEvenIfTheModReportedNoError() {
        TestContainer container = new TestContainer();
        assertTrue(LittleTileLinks.matchesTileCount(container, 1));
        assertFalse(LittleTileLinks.matchesTileCount(container, 2));
        assertFalse(LittleTileLinks.matchesTileCount(container, 0));
        assertFalse(LittleTileLinks.matchesTileCount(new Object(), 1));
    }

    @Test
    public void rejectsUnknownStructuresAndEmbeddedTileEntities() {
        NBTTagCompound tag = new NBTTagCompound();
        assertFalse(LittleTileLinks.supported(tag));
        tag.setInteger("tilesCount", 1);
        NBTTagCompound part = new NBTTagCompound();
        part.setString("tID", "BlockTileColored");
        tag.setTag("t0", part);
        assertTrue(LittleTileLinks.supported(tag));
        part.setBoolean("isStructure", true);
        part.setBoolean("main", true);
        part.setString("id", "unknown");
        assertFalse(LittleTileLinks.supported(tag));
        part.setBoolean("isStructure", false);
        part.setString("tID", "BlockTileEntity");
        assertFalse(LittleTileLinks.supported(tag));
        tag.setInteger("tilesCount", 5000);
        assertFalse(LittleTileLinks.supported(tag));
    }

    @Test
    public void paletteColorsUseTheVolumeOfEachColoredTile() throws Exception {
        var data = TileMaterial.colorTag(0xff0000);
        data.setInteger("tilesCount", 2);
        data.getCompoundTag("t0").setInteger("bBox0maxX", 4);
        var blue = TileMaterial.colorTag(0x0000ff).getCompoundTag("t0");
        blue.setInteger("bBox0minX", 4);
        data.setTag("t1", blue);
        var entry = new NBTTagCompound();
        entry.setString("type", TileSnapshots.LITTLE);
        entry.setString("block", TileMaterial.LITTLE_BLOCK);
        entry.setTag("data", data);
        var list = new net.minecraft.nbt.NBTTagList();
        list.appendTag(entry);
        var root = new NBTTagCompound();
        root.setInteger("version", 1);
        root.setTag("tiles", list);
        try {
            TileVisuals.INSTANCE.load(400, 1, TileArchive.seal(root, new byte[32]));
            assertEquals(0x3f00bf, BlockColorCache.INSTANCE.materialColor(new int[] {10, 0, 400}));
        } finally {
            TileVisuals.INSTANCE.clear();
        }
    }

    @Test
    public void forceEraseIsOnlyAnExplicitAirOperation() {
        org.junit.Assert.assertTrue(TileSnapshots.forceErase(new int[] {1, 2, 3, 0, 0, 0, 53}));
        for (int[] op : new int[][] {
            {1, 2, 3, 0, 0},
            {1, 2, 3, 5, 0, 0, 53},
            {1, 2, 3, 0, 0, 1, 53},
            {1, 2, 3, 0, 0, 0, 49},
            {1, 2, 3, 0, 0, 0, 53, 1}
        }) org.junit.Assert.assertFalse(TileSnapshots.forceErase(op));
    }
}

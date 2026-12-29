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

    @Test
    public void emptyFixtureWhitelistExcludesMachinesAndRetainsSmallFloodlightRotation() {
        assertEquals(
                TileSnapshots.SMALL_FLOOD,
                TileMaterial.defaultTile("de.keridos.floodlights.block.BlockSmallElectricFloodlight"));
        assertEquals(
                TileSnapshots.FLOOD, TileMaterial.defaultTile("de.keridos.floodlights.block.BlockElectricFloodlight"));
        assertNull(TileMaterial.defaultTile("gregtech.common.blocks.GTBlockMachines"));
        assertNull(TileMaterial.defaultTile("gcewing.architecture.common.block.BlockShape"));
        assertNull(TileMaterial.defaultTile("de.keridos.floodlights.block.BlockPhantomLight"));
        org.junit.Assert.assertTrue(TileMaterial.auxiliaryLight("GalacticraftCore:tile.brightAir"));
        var tag = new NBTTagCompound();
        tag.setByte("teDirection", (byte) 4);
        tag.setBoolean("teRotationState", true);
        org.junit.Assert.assertTrue(TileSnapshots.fixture(tag, false).getBoolean("teRotationState"));
    }

    @Test
    public void smallAndLargeLampPreviewFollowDirectionWithoutLiveTiles() {
        for (boolean small : new boolean[] {false, true})
            for (int dir = 0; dir < 6; dir++) {
                var tag = new NBTTagCompound();
                tag.setByte("teDirection", (byte) dir);
                var lamp = TileVisuals.decode("fixture", small ? TileSnapshots.SMALL_FLOOD : TileSnapshots.FLOOD, tag);
                assertNotNull(lamp);
                var lens = lamp.parts().get(1);
                var body = lamp.parts().get(0);
                switch (dir) {
                    case 0:
                        assertEquals(lens.maxY(), body.y());
                        break;
                    case 1:
                        assertEquals(lens.y(), body.maxY());
                        break;
                    case 2:
                        assertEquals(lens.maxZ(), body.z());
                        break;
                    case 3:
                        assertEquals(lens.z(), body.maxZ());
                        break;
                    case 4:
                        assertEquals(lens.maxX(), body.x());
                        break;
                    default:
                        assertEquals(lens.x(), body.maxX());
                }
            }
    }

    @Test
    public void portableLightsOmitWorldLinksAndEnergy() {
        var tag = new NBTTagCompound();
        tag.setShort("face", (short) 5);
        tag.setBoolean("isInverted", true);
        tag.setBoolean("requiresPower", true);
        tag.setIntArray("lightNodes", new int[] {1, 2, 3});
        tag.setInteger("storedEnergyRF", 123);
        assertNull(LampFixture.electric(tag, true));
        var clean = LampFixture.electric(tag, false);
        assertFalse(clean.hasKey("lightNodes"));
        assertFalse(clean.hasKey("storedEnergyRF"));
        assertTrue(clean.getBoolean("isInverted"));
        LampFixture.rotateDirection(LampFixture.ELECTRIC, clean, new TileTransform(1));
        assertEquals(4, clean.getShort("face"));
        tag.setInteger("Facing", 2);
        tag.setTag("AirBlocks", new net.minecraft.nbt.NBTTagList());
        assertFalse(LampFixture.arc(tag, 0).hasKey("AirBlocks"));
        assertNull(LampFixture.arc(tag, 6));
        for (int mount = 0; mount < 6; mount++)
            for (int orientation = 0; orientation < 4; orientation++) {
                for (int code = 0; code < 48; code++) {
                    tag.setInteger("Facing", orientation);
                    var turn = new TileTransform(code);
                    int next = LampFixture.rotateArc(tag, mount, turn);
                    assertEquals(turn.facing(mount), next);
                    assertTrue(tag.getInteger("Facing") >= 0 && tag.getInteger("Facing") < 4);
                    if (code == 0) assertEquals(orientation, tag.getInteger("Facing"));
                }
            }
    }

    @Test
    public void pipeCopyKeepsConnectionsAndCannotOverwriteContentsOrCovers() {
        var tag = new NBTTagCompound();
        assertNull(TileSnapshots.pipeData(tag, false));
        tag.setShort("mID", (short) 330);
        tag.setByte("mConnections", (byte) 35);
        tag.setInteger("mColor", 6);
        tag.setInteger("mFluidAmount", 500);
        var payload = TileSnapshots.pipeData(tag, false);
        assertEquals(35, payload.getByte("mConnections"));
        assertEquals(6, payload.getInteger("mColor"));
        assertFalse(payload.hasKey("mFluidAmount"));
        assertNull(TileSnapshots.pipeData(tag, true));
        tag.removeTag("mFluidAmount");
        tag.setIntArray("mCoverSides", new int[6]);
        assertNotNull(TileSnapshots.pipeData(tag, true));
        tag.setIntArray("mCoverSides", new int[] {0, 0, 0, 4, 0, 0});
        assertNull(TileSnapshots.pipeData(tag, true));
    }
}

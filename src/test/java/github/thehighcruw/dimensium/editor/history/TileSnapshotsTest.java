/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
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
        assertEquals(TileSnapshots.SIGN, TileMaterial.defaultTile("net.minecraft.block.BlockSign"));
        assertEquals(TileSnapshots.FLOWER_POT, TileMaterial.defaultTile("net.minecraft.block.BlockFlowerPot"));
        assertEquals(TileSnapshots.DATA, TileMaterial.defaultTile("pcl.opensecurity.blocks.BlockData"));
        assertNull(TileMaterial.defaultTile("net.minecraft.block.BlockChest"));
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

    @Test
    public void doorControllerMustBeUnownedUnlockedAndEmpty() {
        var tag = new NBTTagCompound();
        String type = SecurityDevices.PREFIX + "DoorController";
        tag.setString("owner", "");
        tag.setString("password", "");
        var items = new NBTTagList();
        tag.setTag("Items", items);
        assertTrue(SecurityDevices.snapshot(type, tag, false).hasNoTags());
        tag.setString("owner", "owner");
        assertNull(SecurityDevices.snapshot(type, tag, false));
        tag.setInteger("owner", 0);
        assertNull(SecurityDevices.snapshot(type, tag, false));
        tag.setString("owner", "");
        items.appendTag(new NBTTagCompound());
        assertNull(SecurityDevices.snapshot(type, tag, false));
        assertTrue(SecurityDevices.supported(SecurityDevices.DOOR));
        assertNull(SecurityDevices.snapshot(SecurityDevices.DOOR, tag, true));
        tag.removeTag("Items");
        tag.setString("owner", "owner");
        assertNull(SecurityDevices.snapshot(SecurityDevices.DOOR, tag, false));
        tag.removeTag("owner");
        tag.setString("password", "secret");
        assertNull(SecurityDevices.snapshot(SecurityDevices.DOOR, tag, false));
        assertNull(SecurityDevices.defaultType("pcl.opensecurity.blocks.BlockSecurityDoor"));
    }

    @Test
    public void secureDoorHalvesRequireOneCompleteUprightPairPerInstance() {
        var pairs = new SecurityDevices.DoorPairs();
        var src = Vec3DInt.ZERO;
        var top = Vec3DInt.from(0, 1, 0);
        var dst = Vec3DInt.from(-2, 43, 5);
        var upper = Vec3DInt.from(-2, 44, 5);
        assertFalse(pairs.add(src, dst, 0, 1, 2, false));
        assertTrue(pairs.add(src, dst, 0, 1, 1, false));
        assertEquals(dst, pairs.incomplete());
        assertTrue(pairs.add(top, upper, 8, 1, 1, false));
        assertNull(pairs.incomplete());
        assertFalse(pairs.add(top, upper, 8, 1, 1, false));
        assertTrue(pairs.add(src, dst, 0, 2, 1, false));
        assertNotNull(pairs.incomplete());
        assertEquals(6, SecurityDevices.doorMeta(4, new TileTransform(1)));
        assertEquals(9, SecurityDevices.doorMeta(8, new TileTransform(1)));
    }

    @Test
    public void authorizedStructuralPipesKeepCoversAndRecalculateNetworkState() {
        var tag = new NBTTagCompound();
        tag.setString("id", "pipe");
        tag.setInteger("mID", 301);
        tag.setBoolean("eActive", true);
        tag.setIntArray("mCoverSides", new int[] {0, 0, 0, 0, 2, 1});
        tag.setIntArray("mCoverData", new int[] {0, 0, 0, 0, 3, 4});
        String type = GregTechParts.PIPE + "#STRUCTURAL_PIPE:tectech.thing.metaTileEntity.pipe.MTEPipeLaser";
        var copy = MachineSnapshot.capture(tag, type);
        assertNotNull(copy);
        assertFalse(copy.hasKey("eActive"));
        assertFalse(MachineSnapshot.allowed("gt:pipe", "gt:pipe", type, tag));
        assertTrue(MachineSnapshot.allowed("gt:pipe@301", "gt:pipe", type, tag));
        GregTechParts.turn(copy, new TileTransform(1), GregTechParts.Kind.STRUCTURAL_PIPE);
        assertArrayEquals(new int[] {0, 0, 0, 0, 1, 2}, copy.getIntArray("mCoverSides"));
        assertArrayEquals(new int[] {0, 0, 0, 0, 4, 3}, copy.getIntArray("mCoverData"));
        assertFalse(GregTechParts.retainedPipe(copy, tag));
    }

    @Test
    public void structuralPipesAreAnExactAllowlistAndDoNotCloneActiveState() {
        String pipe = "tectech.thing.metaTileEntity.pipe.MTEPipeLaser";
        assertTrue(GregTechParts.structuralPipe(pipe));
        assertTrue(GregTechParts.structuralPipe(pipe + "Mirror"));
        for (String extra : new String[] {"MTEPipeBlockLaser", "MTEPipeBlockData", "MTEPipeBECBlock"})
            assertTrue(GregTechParts.structuralPipe("tectech.thing.metaTileEntity.pipe." + extra));
        assertFalse(GregTechParts.structuralPipe(pipe + "Unknown"));
        var data = new NBTTagCompound();
        data.setShort("mID", (short) 15);
        data.setByte("mConnections", (byte) 12);
        data.setBoolean("eActive", true);
        var copy = TileSnapshots.pipeData(data, false);
        assertFalse(copy.hasKey("eActive"));
        assertEquals(12, copy.getByte("mConnections"));
    }

    @Test
    public void openSecurityRotatesMountsButNotStatusValues() {
        for (int code = 0; code < 48; code++) {
            var t = new TileTransform(code);
            for (int side = 0; side < 6; side++) {
                assertEquals(
                        t.facing(side), SecurityDevices.facing(SecurityDevices.PREFIX + "BiometricReader", side, t));
                assertEquals(t.facing(side), SecurityDevices.facing(SecurityDevices.PREFIX + "KVM", side, t));
                assertEquals(side, SecurityDevices.facing(SecurityDevices.PREFIX + "MagReader", side, t));
                assertEquals(side, SecurityDevices.facing(SecurityDevices.PREFIX + "RFIDReader", side, t));
            }
        }
        var alarm = new NBTTagCompound();
        alarm.setBoolean("computerPlaying", true);
        alarm.setString("oc:node", "server only");
        assertTrue(TileMaterial.directionalFixture(SecurityDevices.PREFIX + "BiometricReader"));
        assertFalse(TileMaterial.directionalFixture(SecurityDevices.PREFIX + "RFIDReader"));
        assertTrue(SecurityDevices.alarm(alarm).getBoolean("computerPlaying"));
        assertFalse(SecurityDevices.alarm(alarm).hasKey("oc:node"));
    }

    @Test
    public void keypadCopyExcludesNetworkIdentityAndRejectsProtectedDevices() {
        String type = SecurityDevices.PREFIX + "KeypadLock";
        var tag = new NBTTagCompound();
        tag.setString("btn:0", "test");
        tag.setString("eventName", "room");
        tag.setTag("oc:node", new NBTTagCompound());
        var copy = SecurityDevices.snapshot(type, tag, false);
        assertEquals("test", copy.getString("btn:0"));
        assertFalse(copy.hasKey("oc:node"));
        assertTrue(SecurityDevices.snapshot(type, tag, true).hasKey("oc:node"));
        assertTrue(SecurityDevices.matches(type, copy, tag));
        tag.setString("password", "locked");
        assertNull(SecurityDevices.snapshot(type, tag, false));
        tag.removeTag("password");
        tag.setString("owner", "player");
        assertNull(SecurityDevices.snapshot(type, tag, true));
        assertNull(SecurityDevices.snapshot(SecurityDevices.PREFIX + "Unknown", tag, false));
    }

    @Test
    public void pipeSidesFollowEveryPermutation() {
        for (int i = 0; i < 48; i++) {
            var transform = new TileTransform(i);
            var tag = new NBTTagCompound();
            tag.setShort("mID", (short) 330);
            tag.setByte("mConnections", (byte) 0x81);
            tag.setByte("mLastReceivedFrom", (byte) 4);
            tag.setByte("mDisableInput", (byte) 3);
            tag.setByte("mStrongRedstone", (byte) 8);
            tag.setByteArray("mRedstoneSided", new byte[] {1, 2, 3, 4, 5, 6});
            var fluid = TileSnapshots.pipeData(tag, true);
            GregTechParts.turn(fluid, transform, GregTechParts.Kind.FLUID_PIPE);
            assertEquals(transform.sides(0x81), fluid.getByte("mConnections") & 255);
            assertEquals(transform.sides(4), fluid.getByte("mLastReceivedFrom"));
            assertEquals(transform.sides(3), fluid.getByte("mDisableInput"));
            assertEquals(transform.sides(8), fluid.getByte("mStrongRedstone"));
            assertEquals(6, fluid.getByteArray("mRedstoneSided")[transform.facing(5)]);
            GregTechParts.turn(tag, transform, GregTechParts.Kind.ITEM_PIPE);
            assertEquals(transform.facing(4), tag.getByte("mLastReceivedFrom"));
            var same = (NBTTagCompound) fluid.copy();
            assertTrue(GregTechParts.retainedPipe(same, fluid));
            fluid.setByte("mDisableInput", (byte) 0);
            assertFalse(GregTechParts.retainedPipe(same, fluid));
        }
    }

    @Test
    public void partPreviewsKeepWireArmsAndLampAim() {
        var wire = new NBTTagCompound();
        wire.setByte("side", (byte) 1);
        wire.setInteger("connMap", 0x21);
        wire.setByte("colour", (byte) 11);
        var boxes = new java.util.ArrayList<TileVisuals.Box>();
        assertTrue(PartGeometry.projectRed(boxes, wire, "pr_insulated"));
        assertEquals(3, boxes.size());
        for (var box : boxes) {
            assertEquals(11, box.meta());
            assertEquals(14, box.y());
            assertEquals(16, box.maxY());
        }
        var decoded = new TileVisuals.Visual("host", boxes, null);
        assertSame(
                decoded,
                TileVisuals.bounded("host", 0, MultipartTiles.TYPE, new byte[] {0, 0, 0, 16, 16, 16}, decoded));
        for (int side = 0; side < 6; side++) {
            var directions = new java.util.HashSet<String>();
            for (int facing = 0; facing < 4; facing++)
                directions.add(java.util.Arrays.toString(
                        PartGeometry.arc("lamp", side, facing).parts().get(3).bounds()));
            assertEquals(4, directions.size());
        }
    }

    @Test
    public void switchPortsRotateWithoutCopyingNetworkAddresses() {
        var tag = new NBTTagCompound();
        tag.setBoolean("west", true);
        tag.setBoolean("east", false);
        tag.setTag("oc:node", new NBTTagCompound());
        var data = SecurityDevices.snapshot(SecurityDevices.PREFIX + "KVM", tag, false);
        SecurityDevices.turn(data, new TileTransform(1));
        assertTrue(data.getBoolean("east"));
        assertFalse(data.getBoolean("west"));
        assertFalse(data.hasKey("oc:node"));
    }

    @Test
    public void nestedDecorationIsAtomicAndBounded() {
        var tag = new NBTTagCompound();
        var layer = new NBTTagCompound();
        var layers = new net.minecraft.nbt.NBTTagList();
        layer.setIntArray("colors", new int[] {1, 2, 3});
        layers.appendTag(layer);
        tag.setTag("layers", layers);
        assertEquals(tag, DecorativeTiles.extract(tag));
        layer.setString("owner", "player");
        assertNull(DecorativeTiles.extract(tag));
        layer.removeTag("owner");
        layer.setIntArray("colors", new int[17]);
        assertNull(DecorativeTiles.extract(tag));
        layer.setIntArray("colors", new int[1]);
        layer.setFloat("offsetX", Float.NaN);
        assertNull(DecorativeTiles.extract(tag));
        layer.removeTag("offsetX");
        for (int i = 0; i < 5; i++) {
            var next = new NBTTagCompound();
            layer.setTag("appearance", next);
            layer = next;
        }
        assertNull(DecorativeTiles.extract(tag));
    }

    @Test
    public void liveChunkBudgetIncludesExistingTilesAndCreditsAReplacementOnce() {
        var usage = new ChunkTileUsage.Usage();
        usage.set(-1, 40, -16, 60);
        usage.set(-1, 41, -16, 35);
        assertTrue(usage.plan(new int[] {-1, 40, -16}, 65, 100));
        assertFalse(usage.plan(new int[] {-1, 40, -16}, 1, 100));
        usage.set(-1, 40, -16, 70);
        assertFalse(usage.fits(100));
        usage.set(-1, 40, -16, 64);
        assertTrue(usage.fits(100));
        assertFalse(usage.plan(new int[] {-2, 40, -16}, 2, 100));
    }

    @Test
    public void chunkBudgetCountsEveryInstanceAcrossSignedChunkBoundaries() {
        var budget = new ChunkNbtBudget(100);
        assertTrue(budget.reserve(-1, -1, 50));
        assertTrue(budget.reserve(-16, -16, 50));
        assertFalse(budget.reserve(-2, -3, 1));
        assertTrue(budget.reserve(0, -1, 100));
        assertTrue(budget.reserve(-1, 0, 100));
        assertFalse(budget.reserve(5, -16, Integer.MAX_VALUE));
        assertFalse(budget.reserve(0, 0, -1));
        assertTrue(budget.reserve(0, 0, 100));
    }

    @Test
    public void chunkBudgetAlsoBoundsTheEditTotal() {
        var budget = new ChunkNbtBudget(TileArchive.MAX_PAYLOAD);
        assertTrue(budget.reserve(0, 0, TileArchive.MAX_PAYLOAD));
        assertFalse(budget.reserve(16, 0, 1));
    }

    @Test
    public void cosmeticExtensionsAreExactAndCannotIncludeProtectedData() {
        var keys = DecorativeTiles.customFields("mod:a=Trim|decals,mod:ab=more,mod:a=owner|*", "mod:a");
        var tag = new NBTTagCompound();
        tag.setInteger("Trim", 5);
        assertEquals(tag, DecorativeTiles.extract(tag, keys));
        tag.setInteger("more", 2);
        assertNull(DecorativeTiles.extract(tag, keys));
        tag.removeTag("more");
        tag.setString("owner", "name");
        assertNull(DecorativeTiles.extract(tag, keys));
    }

    @Test
    public void onlyInertEmptyTurretPosesArePortable() {
        var tag = new NBTTagCompound();
        String type = SecurityDevices.PREFIX + "EnergyTurret";
        tag.setFloat("yaw", 15f);
        tag.setTag("oc:node", new NBTTagCompound());
        var pose = SecurityDevices.snapshot(type, tag, false);
        assertEquals(15f, pose.getFloat("yaw"), 0f);
        assertFalse(pose.hasKey("oc:node"));
        for (String key : new String[] {"armed", "powered", "cool"}) {
            tag.setByte(key, (byte) 1);
            assertNull(SecurityDevices.snapshot(type, tag, false));
            tag.removeTag(key);
        }
        tag.setFloat("yaw", Float.NaN);
        assertNull(SecurityDevices.snapshot(type, tag, true));
    }

    @Test
    public void rotatedPipeCoversMayChangeOrderButNotContentsOrSide() {
        var saved = new NBTTagCompound();
        var actual = new NBTTagCompound();
        var a = new NBTTagCompound();
        var b = new NBTTagCompound();
        a.setByte("s", (byte) 5);
        b.setByte("s", (byte) 0);
        var left = new NBTTagList();
        left.appendTag(a);
        left.appendTag(b);
        var right = new NBTTagList();
        right.appendTag(b.copy());
        right.appendTag(a.copy());
        saved.setTag("gt.covers", left);
        actual.setTag("gt.covers", right);
        assertTrue(GregTechParts.retainedPipe(saved, actual));
        saved.setByte("mLastReceivedFrom", (byte) 2);
        assertFalse(GregTechParts.retainedPipe(saved, actual));
        actual.setByte("mLastReceivedFrom", (byte) 2);
        a.setInteger("data", 10);
        assertFalse(GregTechParts.retainedPipe(saved, actual));
        a.removeTag("data");
        saved.setTag("mFluid0", new NBTTagCompound());
        assertFalse(GregTechParts.retainedPipe(saved, actual));
    }

    @Test
    public void surfaceWireCornerFlagsFollowArmsAndPreserveOtherBits() {
        for (int code = 0; code < 48; code++) {
            var transform = new TileTransform(code);
            var wire = new WirePreview("pr_insulated", 1, 0x4111111, 11, false, 3);
            var mapped = wire.transform(transform);
            int bits = mapped.mask();
            assertEquals(transform.facing(1), mapped.side());
            assertEquals(0x4010000, bits & 0x40f0000);
            assertEquals(bits & 15, (bits >>> 20) & 15);
            assertEquals(
                    transform.facing(ProjectRedParts.tangent(1, 0)),
                    ProjectRedParts.tangent(mapped.side(), Integer.numberOfTrailingZeros(bits & 15)));
        }
    }

    @Test
    public void wireThumbnailQuadsRetainTheirThickness() {
        var mesh = WirePreview.surface(
                new double[] {0, .125, 0, 0, 0, 1, .125, 0, 1, 0, 1, .125, 1, 1, 1, 0, .125, 1, 0, 1});
        assertEquals(2, mesh.triangles().size());
        assertEquals(.125, mesh.triangles().get(0).b().y(), 0);
    }

    @Test
    public void budgetRechecksLateGrowthFromLinkedStructures() {
        var op = new int[] {-1, 64, -17, 1, 0, 1};
        var tag = new NBTTagCompound();
        int size = SnapshotStore.encodedSize(tag);
        var budget = new ChunkNbtBudget(size + 10);
        assertTrue(budget.reserve(op, size, true));
        tag.setByteArray("links", new byte[32]);
        assertSame(op, budget.overflow(java.util.Collections.singletonMap(op, tag)));
    }

    @Test
    public void forcePreferenceIsOptionalForOrdinaryEditsAndStillRequiresOperatorForFallback() {
        for (int id : new int[] {0, 3}) {
            for (boolean operator : new boolean[] {true, false}) {
                var ops = new java.util.ArrayList<int[]>();
                ops.add(new int[] {
                    2, 64, -3, id, 0, 0, id == 0 ? TileSnapshots.FORCE_ERASE : TileSnapshots.FORCE_REPLACE
                });
                assertEquals(operator, TileSnapshots.normalizePlainEdit(ops, 0, operator));
                assertArrayEquals(new int[] {2, 64, -3, id, 0}, ops.get(0));
            }
        }
        var preserved = new java.util.ArrayList<int[]>();
        preserved.add(new int[] {2, 64, -3, 3, 0, 42, TileSnapshots.FORCE_REPLACE});
        assertFalse(TileSnapshots.normalizePlainEdit(preserved, 0, true));
        assertEquals(42, preserved.get(0)[5]);
    }
}

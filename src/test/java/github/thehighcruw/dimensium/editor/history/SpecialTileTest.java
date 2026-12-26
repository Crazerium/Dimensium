/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Arrays;
import java.util.Collections;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Test;

public class SpecialTileTest {

    private static final Mat3DFloat TURN = Mat3DFloat.fromEulerDeg(0, 90, 0);

    @Test
    public void fortyFiveDegreeLittleTilesMatchPreviewAndKeepMaterial() {
        var tag = TileMaterial.colorTag(0x456789);
        var part = tag.getCompoundTag("t0");
        part.setInteger("bBox0minZ", 6);
        part.setInteger("bBox0maxZ", 10);
        var rotated = (NBTTagCompound) tag.copy();
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE);
        assertTrue(TileTransform.detailed(code));
        assertTrue(MicroRotation.apply(tag, rotated, code));
        assertTrue(rotated.getInteger("tilesCount") > 1);
        assertEquals(1, tag.getInteger("tilesCount"));
        var actual = TileVisuals.decode("little", TileSnapshots.LITTLE, rotated);
        var ghost = TileVisuals.decode("little", TileSnapshots.LITTLE, tag).transform(code);
        assertEquals(actual.parts(), ghost.parts());
        assertEquals(0x456789, actual.parts().get(0).rgb());
        part.setBoolean("isStructure", true);
        assertFalse(MicroRotation.apply(tag, rotated, code));
    }

    @Test
    public void rgbImageMaterialSurvivesTagSerialization() {
        var tag = TileMaterial.colorTag(0xf012a0ff);
        assertTrue(LittleTileLinks.supported(tag));
        var visual = TileVisuals.decode(TileMaterial.LITTLE_BLOCK, TileSnapshots.LITTLE, tag);
        assertEquals(0x12a0ff, visual.parts().get(0).rgb());
        assertEquals(16, visual.parts().get(0).maxZ());
    }

    @Test
    public void trustedSnapshotPreservesNestedDataAndDropsAbsolutePosition() {
        var original = new NBTTagCompound();
        original.setString("id", "decor:column");
        original.setInteger("x", 130);
        var appearance = new NBTTagCompound();
        appearance.setIntArray("colors", new int[] {2, 5, 4});
        original.setTag("appearance", appearance);
        var saved = TrustedTile.payload(original);
        assertFalse(saved.hasKey("x"));
        assertTrue(original.hasKey("x"));
        appearance.removeTag("colors");
        assertArrayEquals(
                new int[] {2, 5, 4}, saved.getCompoundTag("appearance").getIntArray("colors"));
        original.setString("ownerUUID", "secret");
        assertNull(TrustedTile.payload(original));
    }

    @Test
    public void emptyContainerRequiresExplicitOptInAndNeverAcceptsContents() {
        var tag = new NBTTagCompound();
        tag.setString("id", "Chest");
        var items = new NBTTagList();
        tag.setTag("Items", items);
        assertNull(TrustedTile.payload(tag));
        assertNotNull(TrustedTile.payload(tag, true));
        items.appendTag(new NBTTagCompound());
        assertNull(TrustedTile.payload(tag, true));
    }

    @Test
    public void rejectSensitiveFieldsInsideCompoundLists() {
        var original = new NBTTagCompound();
        original.setString("id", "example:pillar");
        var parts = new NBTTagList();
        var part = new NBTTagCompound();
        part.setString("shape", "cylinder");
        parts.appendTag(part);
        original.setTag("parts", parts);
        assertNotNull(TrustedTile.payload(original));
        part.setTag("Items", new NBTTagList());
        assertNull(TrustedTile.payload(original));
    }

    @Test
    public void oversizedSingleTileUsesDiskEvenWhenMemoryIsEmpty() {
        var data = new NBTTagCompound();
        var pixels = new byte[17 * 1024 * 1024];
        pixels[pixels.length - 1] = 123;
        data.setByteArray("pixels", pixels);
        var state = new TileSnapshots.State(null, 0, "test:large", data, Vec3DInt.ZERO);
        try (var store = new SnapshotStore()) {
            assertTrue(store.put(1, state));
            var roundTrip = store.get(1);
            assertNotSame(state, roundTrip);
            assertArrayEquals(pixels, roundTrip.data.getByteArray("pixels"));
            store.remove(1);
            assertNull(store.get(1));
        }
    }

    @Test
    public void overflowSnapshotsStayReadableWhenAnOlderHandleIsRemoved() {
        var data = new NBTTagCompound();
        data.setByteArray("pixels", new byte[1024 * 1024]);
        var pos = Vec3DInt.from(-65, 53, 992);
        var state = new TileSnapshots.State(null, 5, "test:tile", data, pos);
        assertTrue(state.bytes() > 1024 * 1024);
        try (var store = new SnapshotStore()) {
            for (int i = 1; i <= 17; i++) assertTrue(store.put(-i, state));
            store.remove(-16);
            assertNull(store.get(-16));
            var restored = store.get(-17);
            assertNotSame(state, restored);
            assertEquals(state.data, restored.data);
            assertEquals(state.meta, restored.meta);
            assertEquals(state.type, restored.type);
            assertEquals(state.pos, restored.pos);
            assertEquals(16, store.size());
        }
    }

    @Test
    public void additionalDecorationsRequireAnExactNameAndOnlyVisualFields() {
        assertFalse(DecorativeTiles.listed("*", "decor:column"));
        assertFalse(DecorativeTiles.listed("decor:column", "decor:column2"));
        assertTrue(DecorativeTiles.listed("decor:other, decor:column", "decor:column"));
        var tag = new NBTTagCompound();
        tag.setString("id", "column");
        tag.setInteger("x", 77);
        tag.setString("texture", "decor:example");
        tag.setInteger("colour", 15);
        var data = DecorativeTiles.extract(tag);
        assertFalse(data.hasKey("x"));
        assertFalse(data.hasKey("id"));
        assertEquals(15, data.getInteger("colour"));
        tag.setString("owner", "somebody");
        assertNull(DecorativeTiles.extract(tag));
        tag.removeTag("owner");
        tag.setTag("pattern", new NBTTagList());
        assertNull(DecorativeTiles.extract(tag));
    }

    @Test
    public void onlyExactRgbCubesCanUseCompactUndo() {
        var tag = TileMaterial.colorTag(0);
        assertEquals(0, TileMaterial.compactColor(tag));
        var part = tag.getCompoundTag("t0");
        part.setByte("cVecx", (byte) 0);
        assertEquals(0, TileMaterial.compactColor(tag));
        part.setBoolean("disableCollision", true);
        assertEquals(-1, TileMaterial.compactColor(tag));
        part.removeTag("disableCollision");
        part.setInteger("bBox0maxX", 15);
        assertEquals(-1, TileMaterial.compactColor(tag));
        assertEquals(0xffffff, TileMaterial.compactColor(TileMaterial.colorTag(0xffffff)));
    }

    @Test
    public void projectRedAndMicroblocksRotateTogether() {
        var tag = new NBTTagCompound();
        var parts = new NBTTagList();
        tag.setTag("parts", parts);
        for (String id : new String[] {
            "mcr_edge", "mcr_face", "mcr_hllw", "mcr_cnr", "mcr_post", "pr_redwire", "pr_sgate", "pr_finsulated"
        }) {
            var part = new NBTTagCompound();
            part.setString("id", id);
            part.setString("material", "minecraft:stone");
            part.setByte("shape", (byte) 32);
            part.setByte("side", (byte) 5);
            part.setByte("orient", (byte) 3);
            parts.appendTag(part);
        }
        var original = tag.copy();
        var turn = new TileTransform(TileTransform.encode(TURN, Vec3DFloat.ONE));
        assertTrue(MultipartTiles.remap(tag, turn));
        assertEquals(2, parts.getCompoundTagAt(5).getByte("side"));
        assertEquals(33, parts.getCompoundTagAt(0).getByte("shape"));
        for (int i = 1; i < 4; i++) assertTrue(MultipartTiles.remap(tag, turn));
        assertEquals(original, tag);
        for (int i = 0; i < 3; i++) {
            var flip = new TileTransform(1 << i);
            assertTrue(MultipartTiles.remap(tag, flip));
            assertTrue(MultipartTiles.remap(tag, flip));
            assertEquals(original, tag);
        }
        parts.getCompoundTagAt(3).setString("id", "unknown:component");
        assertFalse(MultipartTiles.remap(tag, turn));
    }

    @Test
    public void nearestPreservesEveryExactOrientationAndRequiresExplicitResampling() {
        for (int rx = 0; rx < 360; rx += 90)
            for (int ry = 0; ry < 360; ry += 90)
                for (int rz = 0; rz < 360; rz += 90) {
                    var r = Mat3DFloat.fromEulerDeg(rx, ry, rz);
                    for (float x : new float[] {-1, 1}) {
                        int exact = TileTransform.encode(r, Vec3DFloat.from(x, 1, 1));
                        assertEquals(exact, TileTransform.nearest(r, Vec3DFloat.from(x * 2, 3, 1)));
                    }
                }
        assertEquals(
                TileTransform.encode(TURN, Vec3DFloat.ONE),
                TileTransform.nearest(Mat3DFloat.fromEulerDeg(0, 70, 0), Vec3DFloat.ONE));
        var source = Collections.singleton(42);
        var ops = Arrays.asList(new int[] {0, 0, 0, 10, 0, 42}, new int[] {0, 0, 1, 10, 0, 42});
        assertFalse(TileTransform.validHandles(source, ops, false, false));
        assertTrue(TileTransform.validHandles(source, ops, false, true));
        assertFalse(TileTransform.validHandles(Collections.singleton(21), ops, false, true));
        assertFalse(TileTransform.validHandles(source, Collections.emptyList(), false, true));
    }

    @Test
    public void archivePreviewKeepsSmallBoxesAndColorWithoutMutatingData() throws Exception {
        var root = new NBTTagCompound();
        root.setInteger("version", 1);
        var entries = new NBTTagList();
        root.setTag("tiles", entries);
        var entry = new NBTTagCompound();
        entries.appendTag(entry);
        entry.setString("block", "test:tiles");
        entry.setString("type", TileSnapshots.LITTLE);
        var data = new NBTTagCompound();
        entry.setTag("data", data);
        data.setInteger("tilesCount", 1);
        var part = new NBTTagCompound();
        part.setString("tID", "BlockTileColored");
        part.setString("block", "minecraft:stone");
        part.setInteger("bSize", 1);
        part.setInteger("color", 0xf4c320);
        part.setInteger("bBox0maxX", 4);
        part.setInteger("bBox0maxY", 16);
        part.setInteger("bBox0maxZ", 8);
        data.setTag("t0", part);
        byte[] archive = TileArchive.seal(root, new byte[32]);
        assertTrue(TileVisuals.read(archive, 2).isEmpty());
        var visual = TileVisuals.read(archive, 1).get(1);
        assertEquals(0, visual.parts().get(0).x());
        assertEquals(12, visual.transform(1).parts().get(0).x());
        var turned = visual.transform(TileTransform.encode(TURN, Vec3DFloat.ONE))
                .parts()
                .get(0);
        assertEquals(12, turned.z());
        assertEquals(8, turned.maxX());
        assertEquals(0xf4c320, turned.rgb());
        assertEquals(0, visual.parts().get(0).x());
        part.setInteger("bBox0maxX", 500);
        assertNull(TileVisuals.decode("test:tiles", TileSnapshots.LITTLE, data));
    }

    @Test
    public void machinePolicyRequiresSpecificGregTechMachineAndPreservesRuntimeNbt() {
        var nbt = new NBTTagCompound();
        nbt.setString("id", "gt");
        nbt.setInteger("x", 14);
        nbt.setShort("mID", (short) 234);
        nbt.setShort("mFacing", (short) 3);
        nbt.setByte("mMainFacing", (byte) 4);
        nbt.setLong("mStoredEnergy", 5000L);
        nbt.setInteger("mProgresstime", 101);
        nbt.setString("mOwnerUuid", "bound");
        var slot = new NBTTagCompound();
        slot.setByte("Count", (byte) 34);
        var list = new NBTTagList();
        list.appendTag(slot);
        nbt.setTag("Inventory", list);
        String id = "gregtech:gt.blockmachines";
        assertFalse(MachineSnapshot.allowed(id, id, MachineSnapshot.GT, nbt));
        assertFalse(MachineSnapshot.allowed(id + "@233", id, MachineSnapshot.GT, nbt));
        assertTrue(MachineSnapshot.allowed(id + "@234", id, MachineSnapshot.GT, nbt));
        var stored = MachineSnapshot.payload(nbt, true);
        assertNotNull(stored);
        assertFalse(stored.hasKey("x"));
        assertTrue(nbt.hasKey("x"));
        assertEquals(5000, stored.getLong("mStoredEnergy"));
        assertEquals(101, stored.getInteger("mProgresstime"));
        assertEquals(34, stored.getTagList("Inventory", 10).getCompoundTagAt(0).getByte("Count"));
        var transform = new TileTransform(TileTransform.encode(TURN, Vec3DFloat.ONE));
        MachineSnapshot.turn(stored, transform);
        assertEquals(transform.facing(3), stored.getShort("mFacing"));
        assertEquals(transform.facing(4), stored.getByte("mMainFacing"));
        assertTrue(stored.hasKey("mFacing", 2) && stored.hasKey("mMainFacing", 1));
        assertEquals(3, nbt.getShort("mFacing"));
        assertTrue(MachineSnapshot.retained(nbt, stored));
        var lost = (NBTTagCompound) stored.copy();
        lost.removeTag("Inventory");
        assertFalse(MachineSnapshot.retained(nbt, lost));
        lost = (NBTTagCompound) stored.copy();
        lost.setLong("mStoredEnergy", 0);
        assertFalse(MachineSnapshot.retained(nbt, lost));
        slot.setString("networkId", "private");
        assertNull(MachineSnapshot.payload(nbt, true));
        assertNull(MachineSnapshot.payload(stored, false));
    }

    @Test
    public void machinePolicyNeverAcceptsWildcardOrLiveNetworkClass() {
        var tag = new NBTTagCompound();
        tag.setString("id", "test");
        assertFalse(MachineSnapshot.allowed("*", "mod:block", "mod.Machine", tag));
        assertFalse(MachineSnapshot.allowed("mod:block", "mod:block", "appeng.Tile", tag));
        assertTrue(MachineSnapshot.allowed("mod:block", "mod:block", "mod.Machine", tag));
        var batch = new TileSnapshots.Batch();
        assertFalse(batch.add(
                new int[] {0, 0, 0, 1, 0, 1},
                new TileSnapshots.State(null, 0, MachineSnapshot.PREFIX + "mod.Machine", tag, Vec3DInt.ZERO),
                false));
    }
}

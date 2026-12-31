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
        assertEquals(1, rotated.getInteger("tilesCount"));
        var plate = rotated.getCompoundTag("t0");
        assertEquals(12, plate.getByte("cutoutType"));
        assertNotEquals(plate.getInteger("cutoutCorner0Z"), plate.getInteger("cutoutCorner1Z"));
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

    @Test
    public void opaqueNestedListsSurviveInspectionButNestedLiveIdentitiesDoNot() {
        var tag = new NBTTagCompound();
        tag.setString("id", "foo:decor");
        var matrix = new NBTTagList();
        var row = new NBTTagList();
        var p = new NBTTagCompound();
        p.setIntArray("points", new int[] {12, 34, 56});
        row.appendTag(p);
        matrix.appendTag(row);
        tag.setTag("matrix", matrix);
        var before = (NBTTagCompound) tag.copy();
        assertEquals(before, TrustedTile.payload(tag));
        assertEquals(before, MachineSnapshot.payload(tag, false));
        assertEquals(before, tag);
        p.setString("nodeId", "external");
        assertNull(TrustedTile.payload(tag));
        assertNull(MachineSnapshot.payload(tag, false));
        assertEquals(1, matrix.tagCount());
        assertEquals(1, row.tagCount());
    }

    @Test
    public void explicitVisualRulesHandlePrimitiveListsAndTypedDirections() {
        var tag = new NBTTagCompound();
        var palette = new net.minecraft.nbt.NBTTagList();
        palette.appendTag(new net.minecraft.nbt.NBTTagInt(0x123456));
        tag.setTag("palette", palette);
        assertEquals(tag, DecorativeTiles.extract(tag));
        var invalid = new net.minecraft.nbt.NBTTagList();
        invalid.appendTag(new net.minecraft.nbt.NBTTagFloat(Float.NaN));
        tag.setTag("palette", invalid);
        assertNull(DecorativeTiles.extract(tag));
        tag.setLong("flags", (1L << 40) | 16L);
        tag.setIntArray("offset", new int[] {2, 4, 6});
        tag.setByteArray("ports", new byte[] {0, 1, 2, 3, 4, 5});
        TileDirections.apply("mod:test=offset@vector|flags@mask|ports@sides", "mod:test", tag, new TileTransform(1));
        assertArrayEquals(new int[] {-2, 4, 6}, tag.getIntArray("offset"));
        assertEquals((1L << 40) | 32L, tag.getLong("flags"));
        assertArrayEquals(new byte[] {0, 1, 2, 3, 5, 4}, tag.getByteArray("ports"));
        assertThrows(
                IllegalArgumentException.class,
                () -> TileDirections.apply("mod:test=offset@sides", "mod:test", tag, new TileTransform(1)));
    }

    @Test
    public void unknownDirectionFieldsRequireExactNamesAndPreserveUnderlyingTypes() {
        var tag = new NBTTagCompound();
        tag.setString("id", "foo:decor");
        var nested = new NBTTagCompound();
        nested.setString("front", "west");
        nested.setByte("unchanged", (byte) 4);
        tag.setTag("appearance", nested);
        tag.setShort("side", (short) 4);
        tag.setLong("port", 5);
        var flip = new TileTransform(1);
        TileDirections.apply("foo:decorator=side,foo:decor=side|appearance/front|port|side", "foo:decor", tag, flip);
        assertTrue(tag.hasKey("side", 2));
        assertEquals(5, tag.getShort("side"));
        assertTrue(tag.hasKey("port", 4));
        assertEquals(4, tag.getLong("port"));
        assertEquals("east", nested.getString("front"));
        assertEquals(4, nested.getByte("unchanged"));
        var restored = (NBTTagCompound) tag.copy();
        restored.setInteger("newDefault", 1);
        assertTrue(TrustedTile.restored(tag, restored));
        restored.getCompoundTag("appearance").removeTag("front");
        assertFalse(TrustedTile.restored(tag, restored));
        assertThrows(
                IllegalArgumentException.class,
                () -> TileDirections.apply("foo:decor=missing", "foo:decor", tag, flip));
    }

    @Test
    public void projectRedDevicesRotateAllConnectionPlanesAndRetainControlBits() {
        var tag = new NBTTagCompound();
        var parts = new NBTTagList();
        tag.setTag("parts", parts);
        for (String id : new String[] {
            "pr_solar",
            "pr_rgate",
            "pr_icgate",
            "pr_fixture",
            "pr_cagelamp",
            "pr_cagelamp2",
            "pr_lantern",
            "pr_insulated",
            "pr_fredwire",
            "pr_pipe",
            "pr_pt",
            "pr_rpt",
            "pr_netlatency",
            "pr_netvalve",
            "pr_lightbutton",
            "pr_flightbutton"
        }) {
            var part = new NBTTagCompound();
            part.setString("id", id);
            part.setInteger("connMap", 0x11111);
            part.setByte("side", (byte) 4);
            part.setByte("orient", (byte) 17);
            part.setByte("meta", (byte) 9);
            if (id.equals("pr_netvalve")) part.setShort("ioflag", (short) (3 << 8));
            parts.appendTag(part);
        }
        var original = tag.copy();
        var flip = new TileTransform(1);
        assertTrue(MultipartTiles.remap(tag, flip));
        assertEquals(5, parts.getCompoundTagAt(7).getByte("side"));
        assertEquals(10, parts.getCompoundTagAt(14).getByte("meta"));
        assertEquals(3 << 10, parts.getCompoundTagAt(13).getShort("ioflag"));
        assertTrue(MultipartTiles.remap(tag, flip));
        assertEquals(original, tag);
        var centre = parts.getCompoundTagAt(8);
        centre.setInteger("connMap", 0x1041 << 4);
        var left = parts.getCompoundTagAt(7);
        left.setByte("side", (byte) 0);
        left.setInteger("connMap", 0x12222);
        assertTrue(MultipartTiles.remap(tag, flip));
        assertEquals(0x1041 << 5, centre.getInteger("connMap"));
        assertEquals(0x18888, left.getInteger("connMap"));
    }

    @Test
    public void routedPipesNeverCloneLiveRouterIdsOrTravellingPayloads() {
        var root = new NBTTagCompound();
        var parts = new NBTTagList();
        root.setTag("parts", parts);
        var id = java.util.UUID.randomUUID().toString();
        var part = new NBTTagCompound();
        part.setString("id", "pr_rinterface");
        part.setString("rid", id);
        part.setByte("io", (byte) 4);
        parts.appendTag(part);
        var batch = new TileSnapshots.Batch();
        var state = new TileSnapshots.State(null, 0, MultipartTiles.TYPE, root, Vec3DInt.ZERO);
        int[] op = {1, 2, 3, 4, 0, 8, 1};
        assertTrue(batch.add(op, state, false));
        var copy = batch.transformed.get(op).getTagList("parts", 10).getCompoundTagAt(0);
        assertNotEquals(id, copy.getString("rid"));
        assertEquals(id, part.getString("rid"));
        assertEquals(5, copy.getByte("io"));
        var items = new NBTTagList();
        items.appendTag(new NBTTagCompound());
        part.setTag("chipsitems", items);
        assertFalse(batch.add(op, state, false));
        part.removeTag("chipsitems");
        part.setTag("itemFlow", items);
        assertFalse(batch.add(op, state, false));
    }

    @Test
    public void directionRulesVisitEachNamedListItemAndSkipSentinels() {
        var tag = new NBTTagCompound();
        var list = new net.minecraft.nbt.NBTTagList();
        for (String face : new String[] {"west", "UNKNOWN", "EAST"}) {
            var port = new NBTTagCompound();
            port.setString("normal", face);
            port.setLong("other", 4);
            list.appendTag(port);
        }
        tag.setTag("ports", list);
        TileDirections.apply("mod:decor=ports[]/normal|ports[]/normal", "mod:decor", tag, new TileTransform(1));
        assertEquals("east", list.getCompoundTagAt(0).getString("normal"));
        assertEquals("UNKNOWN", list.getCompoundTagAt(1).getString("normal"));
        assertEquals("WEST", list.getCompoundTagAt(2).getString("normal"));
        assertEquals(4, list.getCompoundTagAt(0).getLong("other"));
        assertThrows(
                IllegalArgumentException.class,
                () -> TileDirections.apply("mod:decor=ports/normal", "mod:decor", tag, new TileTransform(1)));
    }

    @Test
    public void expansionMachineConnectionsTrackFacesAndTangentOrientations() {
        String name = "mrtjp.projectred.expansion.TileAutoCrafter";
        var machine = new NBTTagCompound();
        for (int code = 0; code < 48; code++) {
            var turn = new TileTransform(code);
            for (int rot = 0; rot < 24; rot++) {
                machine.setByte("rot", (byte) rot);
                machine.setLong("connMap", Long.MIN_VALUE | (0x100000001L << rot) | (1L << (24 + rot / 4)));
                assertTrue(ProjectRedParts.machine(name, machine, turn));
                int mapped = machine.getByte("rot");
                assertEquals(turn.facing(rot / 4), mapped / 4);
                assertEquals(
                        Long.MIN_VALUE | (0x100000001L << mapped) | (1L << (24 + mapped / 4)),
                        machine.getLong("connMap"));
            }
        }
        assertFalse(ProjectRedParts.machine("other.TileAutoCrafter", machine, new TileTransform(0)));
    }

    @Test
    public void emptySawbenchKeepsNativePagesButNeverDropsContents() {
        var tag = new NBTTagCompound();
        tag.setByte("side", (byte) 4);
        tag.setInteger("Page", 2);
        tag.setIntArray("Slots", new int[] {0, 2, 1});
        var contents = new net.minecraft.nbt.NBTTagList();
        tag.setTag("inventory", contents);
        var saved = TileSnapshots.emptySawbench(tag);
        assertEquals(2, saved.getInteger("Page"));
        assertEquals(4, saved.getByte("side"));
        assertEquals(2, saved.getIntArray("Slots")[1]);
        tag.setBoolean("PMU", true);
        assertNull(TileSnapshots.emptySawbench(tag));
        tag.setBoolean("PMU", false);
        contents.appendTag(new NBTTagCompound());
        assertNull(TileSnapshots.emptySawbench(tag));
        assertEquals(0, saved.getTagList("inventory", 10).tagCount());
    }

    @Test
    public void nativeSelectionBoundsSurviveArchiveAndRotation() throws Exception {
        var box = net.minecraft.util.AxisAlignedBB.getBoundingBox(82.25, 42, -10.75, 82.75, 42.5, -10.25);
        byte[] encoded = TileBounds.pack(Collections.singletonList(box), 82, 42, -11);
        assertArrayEquals(new byte[] {4, 0, 4, 12, 8, 12}, encoded);
        var entry = new NBTTagCompound();
        entry.setString("block", "ae2:cable");
        entry.setString("type", MachineSnapshot.PREFIX + GridSnapshot.CABLE);
        entry.setByteArray("outline", encoded);
        entry.setInteger("meta", 3);
        var list = new NBTTagList();
        list.appendTag(entry);
        var root = new NBTTagCompound();
        root.setInteger("version", 1);
        root.setTag("tiles", list);
        var visual = TileVisuals.read(TileArchive.seal(root, new byte[32]), 1).get(1);
        assertEquals(3, visual.itemMeta());
        assertArrayEquals(new int[] {4, 0, 4, 12, 8, 12}, visual.parts().get(0).bounds());
        assertNotEquals(
                visual.parts(),
                visual.transform(TileTransform.encode(Mat3DFloat.fromEulerDeg(90, 0, 0), Vec3DFloat.ONE))
                        .parts());
        assertFalse(TileBounds.valid(new byte[] {0, 0, 0, 16, -1, 0}));
        assertFalse(TileBounds.valid(new byte[128 * 6 + 6]));
        assertNull(TileVisuals.bounded("invalid", 0, "pr", new byte[5], null));
    }
}

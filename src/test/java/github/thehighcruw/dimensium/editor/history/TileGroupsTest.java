/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.BitSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Test;

public class TileGroupsTest {

    private static NBTTagCompound door(int x, int y, int meta) {
        var tag = new NBTTagCompound();
        tag.setString("block", "opensecurity:securityDoor");
        tag.setString("type", SecurityDevices.DOOR);
        tag.setInteger("meta", meta);
        tag.setIntArray("offset", new int[] {x, y, -1});
        return tag;
    }

    private static byte[] signed(NBTTagCompound... records) throws Exception {
        var rows = new NBTTagList();
        for (var row : records) rows.appendTag(row);
        var root = new NBTTagCompound();
        root.setInteger("version", 1);
        root.setTag("tiles", rows);
        return TileArchive.seal(root, new byte[32]);
    }

    @Test
    public void repairCannotOverwriteHalfOfALinkedDoor() throws Exception {
        var lower = door(0, 0, 0);
        var upper = door(0, 1, 8);
        var origin = github.thehighcruw.dimensium.shared.math.Vec3DInt.from(0, 0, 1);
        var original = signed(lower, upper);
        var donor = door(0, 0, 0);
        donor.setString("type", "fixture");
        var bytes = TileArchiveSet.combine(original, origin, signed(donor), origin);
        org.junit.Assert.assertThrows(java.io.IOException.class, () -> TileArchiveSet.verified(bytes, 2, new byte[32]));
        var full = TileArchiveSet.combine(original, origin, signed(lower, upper), origin);
        org.junit.Assert.assertEquals(
                2, TileArchiveSet.verified(full, 2, new byte[32]).tagCount());
    }

    @Test
    public void doorsAreRetainedAsPairsAcrossOmissionsAndArchiveBudgets() {
        var entries = new NBTTagList();
        entries.appendTag(door(-2, 0, 9));
        entries.appendTag(row(4, 0));
        entries.appendTag(door(-2, -1, 5));
        entries.appendTag(door(-1, -1, 0));
        entries.appendTag(door(-1, 0, 8));
        var groups = new TileGroups(entries);
        assertTrue(groups.excluded(new BitSet()).isEmpty());
        for (int half : new int[] {0, 2}) {
            var missing = new BitSet();
            missing.set(half);
            assertEquals(BitSet.valueOf(new long[] {5}), groups.excluded(missing));
        }
        assertEquals(BitSet.valueOf(new long[] {26}), groups.retain(new BitSet(), new int[] {2, 1, 2, 1, 1}, 3));
    }

    @Test
    public void malformedDoorNeverCapturesAnIndependentNeighbour() {
        var entries = new NBTTagList();
        entries.appendTag(door(0, 0, 0));
        var sign = row(0, 0);
        sign.setIntArray("offset", new int[] {0, 1, -1});
        sign.setString("type", TileSnapshots.SIGN);
        entries.appendTag(sign);
        entries.appendTag(door(1, 0, 0));
        entries.appendTag(door(1, 1, 1));
        entries.appendTag(door(2, 0, 0));
        var other = door(2, 1, 8);
        other.setString("block", "different:door");
        entries.appendTag(other);
        var groups = new TileGroups(entries);
        assertEquals(BitSet.valueOf(new long[] {61}), groups.excluded(new BitSet()));
        var ops = new java.util.ArrayList<int[]>();
        for (int i = 0; i < 6; i++) ops.add(new int[] {i, 7, 0, 1, 0, 81 + i});
        groups.index(81).keepComplete(ops);
        assertEquals(1, ops.size());
        assertEquals(82, ops.get(0)[5]);
    }

    @Test
    public void doorClippedByAMaskDoesNotCancelTheOtherCopy() {
        var entries = new NBTTagList();
        entries.appendTag(door(0, 0, 2));
        entries.appendTag(door(0, 1, 8));
        var index = new TileGroups(entries).index(10);
        var original = java.util.Arrays.asList(
                new int[] {0, 4, 0, 1, 2, 10, 0, 1},
                new int[] {0, 5, 0, 1, 8, 11, 0, 1},
                new int[] {1, 4, 0, 1, 2, 10, 0, 2},
                new int[] {1, 5, 0, 1, 8, 11, 0, 2},
                new int[] {2, 4, 0, 1, 0});
        var visible = ChangeProposal.fromBlockList(original);
        visible.proposed.remove(ChangeProposal.packKey(0, 5, 0));
        index.keepWhole(ChangeProposal.fromBlockList(original), visible);
        assertEquals(3, visible.proposed.size());
        assertFalse(visible.proposed.containsKey(ChangeProposal.packKey(0, 4, 0)));
        var filtered = new java.util.ArrayList<int[]>();
        for (var op : original) if (op != original.get(1)) filtered.add(SourceGuard.expectAir(op));
        var stamped = new java.util.ArrayList<>(filtered);
        index.keepWhole(original, filtered);
        index.keepComplete(stamped);
        assertEquals(3, filtered.size());
        assertEquals(filtered, stamped);
        assertEquals(1, filtered.get(0)[0]);
        assertEquals(2, filtered.get(2)[0]);
    }

    private static NBTTagCompound row(int x, long freq) {
        var tag = new NBTTagCompound();
        tag.setString("type", MachineSnapshot.PREFIX + GridSnapshot.CABLE);
        tag.setIntArray("offset", new int[] {x, 0, 0});
        var data = new NBTTagCompound();
        var link = new NBTTagCompound();
        link.setLong("freq", freq);
        data.setTag("extra:0", link);
        tag.setTag("data", data);
        return tag;
    }

    @Test
    public void partialRepairDoesNotCrossLinkCoincidentFrequencies() throws Exception {
        var origin = github.thehighcruw.dimensium.shared.math.Vec3DInt.ZERO;
        var old = signed(row(0, 7), row(1, 7));
        var conflict = TileArchiveSet.combine(old, origin, signed(row(2, 7), row(3, 7)), origin);
        org.junit.Assert.assertThrows(
                java.io.IOException.class, () -> TileArchiveSet.verified(conflict, 4, new byte[32]));
        var separate = TileArchiveSet.combine(old, origin, signed(row(2, 8), row(3, 8)), origin);
        assertEquals(4, TileArchiveSet.verified(separate, 4, new byte[32]).tagCount());
    }

    @Test
    public void removesWholeNetworkButKeepsIndependentBlocks() {
        var entries = new NBTTagList();
        entries.appendTag(row(0, 7));
        entries.appendTag(row(1, 0));
        entries.appendTag(row(2, 7));
        var groups = new TileGroups(entries);
        var missing = new BitSet();
        missing.set(2);
        assertEquals(BitSet.valueOf(new long[] {5}), groups.excluded(missing));
        var a = new int[] {0, 1, 0, 1, 0, 10};
        var b = new int[] {1, 1, 0, 1, 0, 11};
        var c = new int[] {2, 1, 0, 1, 0, 12};
        var rows = new java.util.ArrayList<>(java.util.Arrays.asList(a, b));
        var index = groups.index(10);
        index.keepWhole(java.util.Arrays.asList(a, b, c), rows);
        var all = ChangeProposal.fromBlockList(java.util.Arrays.asList(
                a, b, c, new int[] {3, 1, 0, 1, 0, 10, 0, 1}, new int[] {4, 1, 0, 1, 0, 12, 0, 1}));
        var visible = ChangeProposal.forPreview();
        visible.proposed.putAll(all.proposed);
        visible.proposed.remove(ChangeProposal.packKey(2, 1, 0));
        index.keepWhole(all, visible);
        assertEquals(3, visible.proposed.size());
        assertFalse(visible.proposed.containsKey(ChangeProposal.packKey(0, 1, 0)));
        assertTrue(visible.proposed.containsKey(ChangeProposal.packKey(3, 1, 0)));
        assertEquals(1, rows.size());
        assertSame(b, rows.get(0));
    }

    @Test
    public void budgetAndInvalidLinksAreIsolated() {
        var entries = new NBTTagList();
        var broken = row(0, 7);
        broken.setString("type", TileSnapshots.LITTLE);
        entries.appendTag(broken);
        for (int i = 1; i < 4; i++) {
            var block = row(i, 0);
            block.setString("type", TileSnapshots.FLOOD);
            entries.appendTag(block);
        }
        assertEquals(
                BitSet.valueOf(new long[] {10}),
                new TileGroups(entries).retain(new BitSet(), new int[] {1, 2, 8, 1}, 3));
    }

    @Test
    public void partialArchiveDoesNotShiftRemainingReferences() throws Exception {
        var tag = new NBTTagCompound();
        var list = new NBTTagList();
        list.appendTag(row(0, 0));
        list.appendTag(row(4, 0));
        tag.setTag("tiles", list);
        tag.setIntArray("retained", new int[] {0, 4});
        assertArrayEquals(new int[] {1, 0, 0, 0, 2}, TileGroups.references(TileArchive.seal(tag, new byte[32]), 5));
        tag.setIntArray("retained", new int[] {0, 0});
        try {
            TileGroups.references(TileArchive.seal(tag, new byte[32]), 5);
            fail("Repeated handle");
        } catch (java.io.IOException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    public void wireConnectionsAndHollowCoversHaveRealGaps() {
        var tag = new NBTTagCompound();
        tag.setByte("mConnections", (byte) 32);
        var wire = PartGeometry.pipe("wire", tag);
        assertEquals(2, wire.parts().size());
        assertEquals(16, wire.parts().get(1).maxX());
        var parts = new NBTTagList();
        var face = new NBTTagCompound();
        face.setString("id", "mcr_hllw");
        face.setByte("shape", (byte) 16);
        face.setString("material", "minecraft:stone");
        parts.appendTag(face);
        tag.setTag("parts", parts);
        var cover = PartGeometry.multipart("multipart", tag);
        assertEquals(4, cover.parts().size());
        for (var b : cover.parts()) assertTrue(b.maxX() <= 4 || b.maxZ() <= 4 || b.x() >= 12 || b.z() >= 12);
    }

    @Test
    public void horizontalSignRotationsPreserveAllSixteenSteps() {
        for (int code = 0; code < 48; code++) {
            var transform = new TileTransform(code);
            if (transform.facing(1) != 1) continue;
            var values = new BitSet();
            for (int i = 0; i < 16; i++) values.set(TileSnapshots.turnYaw(i, transform));
            assertEquals(16, values.cardinality());
        }
    }

    @Test
    public void overlappingStampInstancesDoNotLeaveOrphanedDevices() {
        var entries = new NBTTagList();
        entries.appendTag(row(0, 7));
        entries.appendTag(row(1, 0));
        entries.appendTag(row(2, 7));
        var index = new TileGroups(entries).index(71);
        var rows = new java.util.ArrayList<int[]>();
        rows.add(new int[] {1, 2, 3, 1, 0, 71, 0, 1});
        rows.add(new int[] {2, 2, 3, 1, 0, 72, 0, 1});
        rows.add(new int[] {3, 2, 3, 1, 0, 71, 0, 2});
        rows.add(new int[] {4, 2, 3, 1, 0, 73, 0, 2});
        index.keepComplete(rows);
        assertEquals(3, rows.size());
        assertEquals(72, rows.get(0)[5]);
    }
}

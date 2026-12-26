/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class GridLinksTest {

    private static NBTTagCompound tunnel(GridLinks group, boolean output, int origin, int target) {
        var tag = new NBTTagCompound();
        tag.setString("id", "cable");
        var extra = new NBTTagCompound();
        extra.setLong("freq", 1492);
        extra.setBoolean("output", output);
        tag.setTag("def:4", new NBTTagCompound());
        tag.setTag("extra:4", extra);
        var copy = MachineSnapshot.capture(tag, GridSnapshot.CABLE);
        assertTrue(MachineSnapshot.validArchive(copy, GridSnapshot.CABLE));
        group.add(
                GridSnapshot.CABLE,
                Vec3DInt.from(origin, 0, 0),
                Vec3DInt.from(target, 2, 3),
                new TileTransform(1),
                copy);
        return copy.getCompoundTag("extra:4");
    }

    @Test
    public void stackedPairsGetDistinctFrequenciesAndAllOutputsFollowTheirInput() {
        var links = new GridLinks();
        var out = tunnel(links, true, 3, 7);
        assertFalse(links.resolve(false));
        var input = tunnel(links, false, 1, 9);
        var extra = tunnel(links, true, 4, 6);
        var input2 = tunnel(links, false, 1, 19);
        var out2 = tunnel(links, true, 3, 17);
        assertTrue(links.resolve(false));
        assertEquals(1492, input.getLong("freq"));
        assertTrue(links.resolve(true));
        assertEquals(input.getLong("freq"), out.getLong("freq"));
        assertEquals(input.getLong("freq"), extra.getLong("freq"));
        assertEquals(input2.getLong("freq"), out2.getLong("freq"));
        assertNotEquals(input.getLong("freq"), out2.getLong("freq"));
        assertNotEquals(1492, input.getLong("freq"));
    }

    private static NBTTagCompound radio(int x, int other, int dimension) {
        var tag = new NBTTagCompound();
        tag.setString("id", "radio");
        MachineLinks.write(tag, Vec3DInt.from(x, 8, 2));
        var point = new NBTTagCompound();
        MachineLinks.write(point, Vec3DInt.from(other, 8, 2));
        point.setInteger("dim", dimension);
        var list = new NBTTagCompound();
        list.setTag("pos#0", point);
        tag.setTag("connectedTargets", list);
        return tag;
    }

    @Test
    public void linksUseActualPositionsAndDestinationDimension() {
        var a = MachineSnapshot.capture(radio(4, 8, -2), GridSnapshot.CONNECTOR, -2, false);
        var b = MachineSnapshot.capture(radio(8, 4, -2), GridSnapshot.HUB, -2, false);
        assertTrue(MachineSnapshot.validArchive(a, GridSnapshot.CONNECTOR));
        var links = new GridLinks();
        var p = Vec3DInt.from(100, 31, -44);
        var q = Vec3DInt.from(103, 31, -47);
        links.add(GridSnapshot.CONNECTOR, Vec3DInt.ZERO, p, new TileTransform(0), a);
        assertFalse(links.resolve(false));
        links.add(GridSnapshot.HUB, Vec3DInt.from(4, 0, 0), q, new TileTransform(0), b);
        assertTrue(links.resolve(true));
        GridLinks.absolute(a, p, 7);
        GridLinks.absolute(b, q, 7);
        var target = a.getCompoundTag("connectedTargets").getCompoundTag("pos#0");
        assertEquals(q, MachineLinks.read(target));
        assertEquals(7, target.getInteger("dim"));
        assertEquals(p, MachineLinks.read(b.getCompoundTag("connectedTargets").getCompoundTag("pos#0")));
        assertNull(MachineSnapshot.capture(radio(4, 8, 17), GridSnapshot.CONNECTOR, -2, false));
    }

    public static final class Station {

        public long getSecurityKey() {
            return 587;
        }
    }

    @Test
    public void newStationUsesItsOwnKeyAndRollbackKeepsTheOriginal() {
        var tag = new NBTTagCompound();
        tag.setString("id", "station");
        tag.setLong("securityKey", 1950);
        tag.setTag("storedItems", new NBTTagCompound());
        var copy = MachineSnapshot.capture(tag, GridSnapshot.SECURITY);
        assertFalse(copy.hasKey("securityKey"));
        assertTrue(MachineSnapshot.validArchive(copy, GridSnapshot.SECURITY));
        assertFalse(GridSnapshot.owned(GridSnapshot.SECURITY, copy, null));
        GridSnapshot.identity(GridSnapshot.SECURITY, copy, new Station());
        assertEquals(587, copy.getLong("securityKey"));
        var rollback = MachineSnapshot.capture(tag, GridSnapshot.SECURITY, 0, true);
        GridSnapshot.identity(GridSnapshot.SECURITY, rollback, new Station());
        assertEquals(1950, rollback.getLong("securityKey"));
        assertFalse(MachineSnapshot.validArchive(rollback, GridSnapshot.SECURITY));
        copy.removeTag("storedItems");
        assertFalse(MachineSnapshot.retained(tag, copy));
    }

    @Test
    public void securityStationChecksPermissionsAndOwnerWithTheNewIdentity() {
        var station = new NBTTagCompound();
        station.setLong("securityKey", 451L);
        var owner = new NBTTagCompound();
        owner.setInteger("p", 12);
        station.setTag("proxy", owner);
        station.setTag("config", new NBTTagCompound());
        var saved = (NBTTagCompound) station.copy();
        assertTrue(GridSnapshot.restored(station, saved));
        saved.removeTag("config");
        assertFalse(GridSnapshot.restored(station, saved));
        saved.setTag("config", new NBTTagCompound());
        saved.getCompoundTag("proxy").setInteger("p", 42);
        assertFalse(GridSnapshot.restored(station, saved));
    }

    @Test
    public void wirelessHatchesRequireMatchingAccount() {
        var player = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "owner");
        var data = new NBTTagCompound();
        var type = MachineSnapshot.GT + "#WIRELESS:example";
        assertFalse(GridSnapshot.owned(type, data, player));
        data.setString("mOwnerUuid", player.getId().toString());
        assertTrue(GridSnapshot.owned(type, data, player));
        assertFalse(GridSnapshot.owned(
                type, data, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "owner")));
    }

    @Test
    public void archiveAndPreviewCrossBothLegacySizeLimits() throws Exception {
        var root = new NBTTagCompound();
        root.setInteger("version", 1);
        var tags = new net.minecraft.nbt.NBTTagList();
        var first = new NBTTagCompound();
        byte[] binary = new byte[9 * 1024 * 1024];
        new java.util.Random(99).nextBytes(binary);
        first.setByteArray("payload", binary);
        tags.appendTag(first);
        for (int i = 1; i <= 16384; i++) tags.appendTag(new NBTTagCompound());
        root.setTag("tiles", tags);
        byte[] key = new byte[32];
        var encoded = TileArchive.seal(root, key);
        assertTrue(encoded.length > 8 * 1024 * 1024);
        assertArrayEquals(
                binary,
                TileArchive.open(encoded, key)
                        .getTagList("tiles", 10)
                        .getCompoundTagAt(0)
                        .getByteArray("payload"));
        assertEquals(16385, TileVisuals.entries(encoded, 16385).tagCount());
    }
}

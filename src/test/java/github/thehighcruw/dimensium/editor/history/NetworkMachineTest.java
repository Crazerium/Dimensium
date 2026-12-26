/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Test;

public class NetworkMachineTest {

    private static final String GT = MachineSnapshot.GT;
    private static final String MULTI = GT + "#MULTI:example.Controller";
    private static final String MASTER = GT + "#MASTER:example.Bus";
    private static final String SLAVE = GT + "#SLAVE:example.Slave";

    private static NBTTagCompound machine() {
        var tag = point(-40, 61, 93);
        tag.setString("id", "GT_TileEntity");
        tag.setShort("mID", (short) 42);
        tag.setShort("mFacing", (short) 5);
        tag.setLong("mStoredEnergy", 1234567L);
        tag.setString("mOwnerUuid", "test");
        return tag;
    }

    private static NBTTagCompound point(int x, int y, int z) {
        var tag = new NBTTagCompound();
        tag.setInteger("x", x);
        tag.setInteger("y", y);
        tag.setInteger("z", z);
        return tag;
    }

    private static NBTTagCompound node() {
        var n = new NBTTagCompound();
        n.setLong("g", 117);
        n.setLong("k", 843);
        n.setInteger("p", 8);
        return n;
    }

    @Test
    public void verifiesKindsAndExactPerMachineAdmission() {
        String block = "gregtech:gt.blockmachines";
        assertFalse(MachineSnapshot.allowed(block, block, MULTI, machine()));
        assertFalse(MachineSnapshot.allowed(block + "@420", block, MULTI, machine()));
        assertTrue(MachineSnapshot.allowed(block + "@42", block, MULTI, machine()));
        assertTrue(MachineSnapshot.matches(MULTI, GT));
        assertFalse(MachineSnapshot.matches(MULTI, GregTechParts.PIPE));
        assertTrue(MachineSnapshot.allowed("ae:bus", "ae:bus", GridSnapshot.CABLE, node()));
        assertFalse(MachineSnapshot.allowed("ae:bus", "ae:bus", "appeng.tile.security.TileSecurity", node()));
        assertEquals(
                GregTechParts.Kind.MULTI,
                GregTechParts.known("gregtech.api.metatileentity.implementations.MTEMultiBlockBase"));
        assertEquals(
                GregTechParts.Kind.ME_HATCH,
                GregTechParts.known("gregtech.common.tileentities.machines.outputme.MTEHatchOutputME"));
    }

    @Test
    public void transformsControllerFrontLeftAndUpAcrossAllAlignments() {
        for (int front = 0; front < 6; front++)
            for (int rot = 0; rot < 4; rot++)
                for (int flip = 0; flip < 4; flip++) {
                    int basis = ControllerFacing.basis(front, rot, flip);
                    for (int code = 0; code < 48; code++) {
                        var tag = machine();
                        tag.setShort("mFacing", (short) front);
                        tag.setByte("eRotation", (byte) rot);
                        tag.setByte("eFlip", (byte) flip);
                        var transform = new TileTransform(code);
                        GregTechParts.turn(tag, transform, GregTechParts.Kind.MULTI);
                        assertEquals(transform.facing(front), tag.getShort("mFacing"));
                        assertEquals(
                                8 * transform.facing(basis / 8) + transform.facing(basis % 8),
                                ControllerFacing.basis(
                                        tag.getShort("mFacing"), tag.getByte("eRotation"), tag.getByte("eFlip")));
                    }
                }
    }

    @Test
    public void detectsIncorrectControllerOrientationAndMissingResources() {
        var tag = machine();
        tag.setByte("eRotation", (byte) 2);
        tag.setByte("eFlip", (byte) 1);
        tag.setBoolean("mMachine", true);
        var copy = MachineSnapshot.capture(tag, MULTI);
        assertFalse(copy.hasKey("mMachine"));
        assertTrue(MachineSnapshot.validArchive(copy, MULTI));
        assertTrue(MachineSnapshot.sameOrientation(MULTI, tag, copy));
        copy.setByte("eRotation", (byte) 1);
        assertFalse(MachineSnapshot.sameOrientation(MULTI, tag, copy));
        copy.setLong("mStoredEnergy", 0);
        assertFalse(MachineSnapshot.retained(tag, copy));
    }

    @Test
    public void movesLatestControllerClockButRejectsChangedProduction() {
        var tag = machine();
        tag.setLong("mTotalRunTime", 328);
        var live = (NBTTagCompound) tag.copy();
        live.setLong("mTotalRunTime", 428);
        var batch = new TileSnapshots.Batch();
        var pos = Vec3DInt.from(4, 5, 6);
        String type = MachineSnapshot.PREFIX + MULTI;
        var source = new TileSnapshots.State(null, 0, type, tag, pos);
        var current = new TileSnapshots.State(null, 0, type, live, pos);
        var target = (NBTTagCompound) tag.copy();
        batch.transformed.put(new int[] {3, 4, 5, 6, 0, 20}, target);
        assertTrue(batch.sourceMatches(20, source, current));
        assertTrue(batch.complete());
        assertEquals(428, target.getLong("mTotalRunTime"));
        assertEquals(328, tag.getLong("mTotalRunTime"));
        live.setInteger("mProgresstime", 1);
        assertFalse(batch.sourceMatches(20, source, current));
        live.removeTag("mProgresstime");
        live.setLong("mStoredEnergy", 456);
        assertFalse(batch.sourceMatches(20, source, current));
        live.setLong("mStoredEnergy", 1234567L);
        live.setLong("mTotalRunTime", 1);
        assertFalse(batch.sourceMatches(20, source, current));
    }

    @Test
    public void permutesCoversMasksAndIndividualPipeSides() {
        var tag = machine();
        var t = new TileTransform(1);
        tag.setByte("mConnections", (byte) 0x91);
        tag.setByte("mDisableInput", (byte) 16);
        tag.setByte("mLastReceivedFrom", (byte) 16);
        tag.setByteArray("mRedstoneSided", new byte[] {1, 2, 3, 4, 5, 6, 7});
        var list = new NBTTagList();
        var cover = new NBTTagCompound();
        cover.setByte("s", (byte) 4);
        list.appendTag(cover);
        tag.setTag("gt.covers", list);
        GregTechParts.turn(tag, t, GregTechParts.Kind.FLUID_PIPE);
        assertEquals(0xa1, tag.getByte("mConnections") & 255);
        assertEquals(32, tag.getByte("mDisableInput"));
        assertEquals(32, tag.getByte("mLastReceivedFrom"));
        assertEquals(5, cover.getByte("s"));
        assertArrayEquals(new byte[] {1, 2, 3, 4, 6, 5, 7}, tag.getByteArray("mRedstoneSided"));
        tag.setByte("mLastReceivedFrom", (byte) 4);
        GregTechParts.turn(tag, t, GregTechParts.Kind.ITEM_PIPE);
        assertEquals(5, tag.getByte("mLastReceivedFrom"));
    }

    @Test
    public void reconstructsGridIdsOnlyAtPlacementAndLeavesTheOriginalAlone() {
        var tag = machine();
        tag.setTag("proxy", node());
        tag.setTag("internalInventory", point(1, 2, 3));
        var archived = MachineSnapshot.capture(tag, MASTER);
        assertTrue(MachineSnapshot.validArchive(archived, MASTER));
        var proxy = archived.getCompoundTag("proxy");
        assertFalse(proxy.hasKey("g"));
        assertFalse(proxy.hasKey("k"));
        assertEquals(8, proxy.getInteger("p"));
        assertEquals(117, tag.getCompoundTag("proxy").getLong("g"));
        GridSnapshot.nodes(MASTER, archived, () -> 628L);
        assertEquals(628, archived.getCompoundTag("proxy").getLong("g"));
        assertEquals(-1, archived.getCompoundTag("proxy").getLong("k"));
        assertFalse(MachineSnapshot.validArchive(archived, MASTER));
        assertTrue(MachineSnapshot.retained(tag, archived));
    }

    private static NBTTagCompound bus() {
        var bus = new NBTTagCompound();
        bus.setString("id", "bus");
        for (int i = 4; i <= 6; i++) {
            var extra = new NBTTagCompound();
            extra.setTag("part", node());
            extra.setInteger("slot", i);
            if (i == 4) extra.setTag("outer", node());
            bus.setTag("def:" + i, point(i, i, i));
            bus.setTag("extra:" + i, extra);
        }
        bus.setTag("facade:4", point(10, 20, 30));
        return bus;
    }

    @Test
    public void rotatesCablePartsWithoutLosingCenterOrOuterProxy() {
        var tag = MachineSnapshot.capture(bus(), GridSnapshot.CABLE);
        GridSnapshot.turn(tag, new TileTransform(1));
        assertEquals(5, tag.getCompoundTag("def:4").getInteger("x"));
        assertEquals(4, tag.getCompoundTag("extra:5").getInteger("slot"));
        assertEquals(6, tag.getCompoundTag("extra:6").getInteger("slot"));
        assertFalse(tag.hasKey("facade:4"));
        assertTrue(tag.hasKey("facade:5"));
        assertTrue(MachineSnapshot.validArchive(tag, GridSnapshot.CABLE));
        var id = new AtomicLong(1000);
        GridSnapshot.nodes(GridSnapshot.CABLE, tag, id::incrementAndGet);
        assertEquals(1004, id.get());
        var changed = tag.getCompoundTag("extra:5");
        assertNotEquals(
                changed.getCompoundTag("part").getLong("g"),
                changed.getCompoundTag("outer").getLong("g"));
    }

    @Test
    public void verifiesCableFacesAndPartInventoryWithoutComparingTransientNodes() {
        var tag = bus();
        tag.getCompoundTag("extra:5").setTag("inv", point(1, 2, 3));
        var actual = (NBTTagCompound) tag.copy();
        actual.getCompoundTag("extra:5").removeTag("part");
        assertTrue(MachineSnapshot.sameOrientation(GridSnapshot.CABLE, tag, actual));
        actual.getCompoundTag("extra:5").removeTag("inv");
        assertFalse(MachineSnapshot.sameOrientation(GridSnapshot.CABLE, tag, actual));
        actual = (NBTTagCompound) tag.copy();
        actual.removeTag("def:6");
        assertFalse(MachineSnapshot.sameOrientation(GridSnapshot.CABLE, tag, actual));
    }

    @Test
    public void rejectsUnknownLiveLinksAndBoundTunnels() {
        var tag = bus();
        tag.getCompoundTag("extra:4").setLong("freq", 35L);
        assertNull(MachineSnapshot.capture(tag, GridSnapshot.CABLE));
        var unknown = machine();
        unknown.setTag("coverData", node());
        assertNull(MachineSnapshot.capture(unknown, MULTI));
        unknown.removeTag("coverData");
        unknown.setTag("proxy", node());
        assertNull(MachineSnapshot.capture(unknown, MULTI));
        unknown.getCompoundTag("proxy").setString("unknown", "test");
        assertNull(MachineSnapshot.capture(unknown, MASTER));
    }

    @Test
    public void refusesIncompleteCraftingBusCutsAndArchivesBeforeWriting() {
        var tag = machine();
        tag.setTag("master", point(-44, 61, 90));
        var copy = MachineSnapshot.capture(tag, SLAVE);
        var links = new MachineLinks();
        links.include(MachineSnapshot.PREFIX + SLAVE, Vec3DInt.ZERO, copy);
        assertFalse(links.complete());
        links.include(MachineSnapshot.PREFIX + MASTER, Vec3DInt.from(4, 0, 3), machine());
        assertFalse(links.complete());
        links.include(MachineSnapshot.PREFIX + MASTER, Vec3DInt.from(-4, 0, -3), machine());
        assertTrue(links.complete());
        assertEquals(point(-4, 0, -3), copy.getCompoundTag("master"));
    }

    @Test
    public void usesActualPastedMasterAndRejectsAnOrphan() {
        var tag = machine();
        tag.setTag("master", point(-44, 61, 90));
        var copy = MachineSnapshot.capture(tag, SLAVE);
        assertEquals(point(-4, 0, -3), copy.getCompoundTag("master"));
        assertTrue(MachineSnapshot.validArchive(copy, SLAVE));
        var links = new MachineLinks();
        var position = Vec3DInt.from(255, 60, 8);
        var t = new TileTransform(1);
        links.add(GregTechParts.Kind.SLAVE, Vec3DInt.from(0, 0, 0), position, t, copy);
        assertFalse(links.resolve());
        links.add(GregTechParts.Kind.MASTER, Vec3DInt.from(-4, 0, -3), Vec3DInt.from(259, 60, 4), t, machine());
        assertTrue(links.resolve());
        MachineLinks.restore(copy, position);
        assertEquals(point(259, 60, 4), copy.getCompoundTag("master"));
        assertEquals(point(-44, 61, 90), tag.getCompoundTag("master"));
    }

    @Test
    public void rotatesAeForwardUpAndOutput() {
        var tag = new NBTTagCompound();
        tag.setString("orientation_forward", "EAST");
        tag.setString("orientation_up", "UP");
        tag.setInteger("pointAt", 4);
        tag.setByte("pushDirection", (byte) 6);
        GridSnapshot.turn(tag, new TileTransform(1));
        assertEquals("WEST", tag.getString("orientation_forward"));
        assertEquals("UP", tag.getString("orientation_up"));
        assertEquals(5, tag.getInteger("pointAt"));
        assertEquals(6, tag.getByte("pushDirection"));
    }
}

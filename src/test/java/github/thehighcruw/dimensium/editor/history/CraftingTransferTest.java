/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Test;

public class CraftingTransferTest {

    private static final Vec3DInt A = Vec3DInt.from(4, 6, 9), B = Vec3DInt.from(-12, 10, 5);
    private static final String CPU = CraftingTransfer.STORAGE;

    private static NBTTagCompound order() {
        var job = new NBTTagCompound();
        var link = new NBTTagCompound();
        link.setString("CraftID", "grid-123");
        link.setBoolean("req", false);
        link.setBoolean("standalone", false);
        job.setTag("link", link);
        job.setBoolean("suspended", true);
        job.setLong("remainingItemCount", 8765432100L);
        for (String field : new String[] {"tasks", "inventory", "waitingFor", "waitingForMissing"}) {
            var list = new NBTTagList();
            var item = new NBTTagCompound();
            item.setLong("craftingProgress", 77);
            item.setString("id", field);
            list.appendTag(item);
            job.setTag(field, list);
        }
        return job;
    }

    @Test
    public void cpuSnapshotsAndHistoryContainOnlyHardware() {
        var raw = order();
        raw.setString("id", "crafting");
        raw.setString("customName", "CPU 7");
        raw.setBoolean("core", true);
        assertTrue(CraftingTransfer.hasWork(raw));
        for (var type : new String[] {CPU, CraftingTransfer.UNIT, CraftingTransfer.MONITOR}) {
            assertTrue(GridSnapshot.supported(type));
            assertTrue(MachineSnapshot.allowed("ae:cpu", "ae:cpu", type, raw));
            for (boolean rollback : new boolean[] {false, true}) {
                var shell = MachineSnapshot.capture(raw, type, 0, rollback);
                assertNotNull(shell);
                assertFalse(shell.getBoolean("core"));
                assertFalse(CraftingTransfer.hasWork(shell));
                assertEquals("CPU 7", shell.getString("customName"));
                assertTrue(MachineSnapshot.validArchive(shell, type));
                for (String key : new String[] {
                    "link", "inventory", "tasks", "waitingFor", "waitingForMissing", "remainingItemCount"
                }) assertFalse(shell.hasKey(key));
                shell.setTag("link", raw.getTag("link"));
                assertFalse(MachineSnapshot.validArchive(shell, type));
            }
        }
        assertTrue(raw.getBoolean("core"));
        assertTrue(CraftingTransfer.hasWork(raw));
        assertNull(MachineSnapshot.capture(raw, "appeng.tile.misc.TileInterface"));
    }

    @Test
    public void onlyOneDestinationWithMatchingSourceHandleCanReceiveAJob() {
        var plan = new CraftingTransfer();
        var history = new HashMap<Integer, CraftingTransfer.Route>();
        plan.target(41, A, B, CPU);
        assertTrue(plan.match(2, false, history).isEmpty());
        plan.source(A, 41, -5, CPU);
        assertEquals(B, plan.match(2, false, history).get(A));
        plan.target(41, A, A, CPU);
        assertTrue(plan.match(2, false, history).isEmpty());
        var wrong = new CraftingTransfer();
        wrong.source(A, 42, -5, CPU);
        wrong.target(41, A, B, CPU);
        assertTrue(wrong.match(2, false, history).isEmpty());
        var cut = new CraftingTransfer();
        cut.source(A, 0, -6, CPU);
        assertTrue(cut.match(2, false, history).isEmpty());
    }

    @Test
    public void historyRestoresTheLiveOrderOnlyOnTheOriginalRoute() {
        var history = new HashMap<Integer, CraftingTransfer.Route>();
        var move = new CraftingTransfer();
        move.target(41, A, B, CPU);
        move.source(A, 41, -9, CPU);
        assertEquals(B, move.match(-2, false, history).get(A));
        assertFalse(move.trackOrder(A, B, "", false, history));
        assertTrue(move.trackOrder(A, B, "order-1", false, history));
        assertTrue(history.isEmpty());
        assertTrue(move.resume(null, false, history));
        var undo = new CraftingTransfer();
        undo.target(-9, A, A, CPU);
        undo.source(B, 0, -11, CPU);
        assertTrue(undo.match(0, true, history).isEmpty());
        assertEquals(A, undo.match(-2, true, history).get(B));
        assertFalse(undo.trackOrder(B, A, "another-order", true, history));
        assertTrue(undo.trackOrder(B, A, "order-1", true, history));
        var redo = new CraftingTransfer();
        redo.source(A, 0, -12, CPU);
        redo.target(41, A, B, CPU);
        assertEquals(B, redo.match(-2, true, history).get(A));
        assertTrue(redo.trackOrder(A, B, "order-1", true, history));
        var other = new CraftingTransfer();
        other.source(B, 0, -13, CPU);
        other.target(-9, A, Vec3DInt.ZERO, CPU);
        assertTrue(other.match(-2, true, history).isEmpty());
    }

    @Test
    public void enforcesAE2DimensionsAndRejectsHoles() {
        var cells = new HashSet<Vec3DInt>();
        assertFalse(CraftingTransfer.solid(cells));
        for (int i = 0; i < 17; i++) cells.add(Vec3DInt.from(i, 5, 4));
        assertTrue(CraftingTransfer.solid(cells));
        cells.add(Vec3DInt.from(17, 5, 4));
        assertFalse(CraftingTransfer.solid(cells));
        cells.remove(Vec3DInt.from(17, 5, 4));
        cells.remove(Vec3DInt.from(3, 5, 4));
        assertFalse(CraftingTransfer.solid(cells));
    }

    public static final class Core {

        NBTTagCompound pending;
        Cluster cluster;
        boolean core;

        public Cluster getCluster() {
            return cluster;
        }

        public NBTTagCompound getPreviousState() {
            return pending;
        }

        public void setPreviousState(NBTTagCompound tag) {
            pending = tag;
        }

        public boolean isCoreBlock() {
            return core;
        }

        public void setCoreBlock(boolean flag) {
            core = flag;
        }
    }

    public static final class Cluster {

        NBTTagCompound job;

        public boolean isBusy() {
            return job != null;
        }

        boolean discardTasks;
        NBTTagCompound reserved;

        public void readFromNBT(NBTTagCompound data) {
            job = data;
            if (discardTasks) job.removeTag("tasks");
        }

        public void writeToNBT(NBTTagCompound out) {
            var state = job == null ? reserved : job;
            if (state == null) return;
            for (var key : state.func_150296_c())
                out.setTag((String) key, state.getTag((String) key).copy());
        }
    }

    @Test
    public void rehydratesOneJobBeforeOrAfterFormationAndCannotOverwriteIt() throws Exception {
        for (boolean formed : new boolean[] {false, true}) {
            var core = new Core();
            if (formed) core.cluster = new Cluster();
            var saved = order();
            CraftingTransfer.restoreJob(core, saved);
            var active = formed ? core.cluster.job : core.pending;
            assertEquals(saved, active);
            assertNotSame(saved, active);
            if (!formed) assertTrue(core.core);
            active.setLong("remainingItemCount", 1);
            assertEquals(8765432100L, saved.getLong("remainingItemCount"));
            try {
                CraftingTransfer.restoreJob(core, saved);
                fail("An existing reservation must not be overwritten");
            } catch (IllegalStateException expected) {
                assertEquals(1, active.getLong("remainingItemCount"));
            }
        }
    }

    @Test
    public void checksInventoryMultiplicityAndOrderIdentityWithoutDependingOnIterationOrder() {
        var before = order();
        var stacks = before.getTagList("inventory", 10);
        var a = stacks.getCompoundTagAt(0);
        var b = (NBTTagCompound) a.copy();
        b.setString("id", "other");
        stacks.appendTag(b);
        stacks.appendTag(a.copy());
        var after = (NBTTagCompound) before.copy();
        var reordered = after.getTagList("inventory", 10);
        reordered.appendTag(reordered.removeTag(0));
        assertTrue(CraftingTransfer.retained(before, after));
        reordered.removeTag(2);
        reordered.appendTag(b.copy());
        assertFalse(CraftingTransfer.retained(before, after));
        after = (NBTTagCompound) before.copy();
        after.getCompoundTag("link").setString("CraftID", "another");
        assertFalse(CraftingTransfer.retained(before, after));
        for (String key :
                new String[] {"tasks", "inventory", "waitingFor", "waitingForMissing", "remainingItemCount", "suspended"
                }) {
            after = (NBTTagCompound) before.copy();
            after.removeTag(key);
            assertFalse(CraftingTransfer.retained(before, after));
        }
    }

    @Test
    public void protectsReservedInventoryEvenIfTheClusterClaimsItIsIdle() throws Exception {
        var core = new Core();
        core.cluster = new Cluster();
        core.cluster.reserved = TileSnapshots.fields(order(), "inventory");
        assertFalse(core.cluster.isBusy());
        try {
            CraftingTransfer.restoreJob(core, order());
            fail("A pending inventory must not be overwritten");
        } catch (IllegalStateException expected) {
            assertNull(core.cluster.job);
            assertTrue(core.cluster.reserved.hasKey("inventory"));
        }
    }

    @Test
    public void rejectsSilentLossOfPatternsDuringFormation() throws Exception {
        var core = new Core();
        core.cluster = new Cluster();
        core.cluster.discardTasks = true;
        var saved = order();
        try {
            CraftingTransfer.restoreJob(core, saved);
            fail("AE2 silently skipped a pattern");
        } catch (IllegalStateException expected) {
            assertTrue(saved.hasKey("tasks"));
            assertFalse(core.cluster.job.hasKey("tasks"));
        }
    }

    @Test
    public void waitingOrReservedItemsAlsoProtectASuspendedProcessor() {
        for (String key : new String[] {"inventory", "waitingFor", "waitingForMissing", "tasks", "link"}) {
            var state = TileSnapshots.fields(order(), key);
            assertTrue(CraftingTransfer.hasWork(state));
        }
        var done = TileSnapshots.fields(order(), "link");
        done.getCompoundTag("link").setBoolean("done", true);
        assertFalse(CraftingTransfer.hasWork(done));
    }
}

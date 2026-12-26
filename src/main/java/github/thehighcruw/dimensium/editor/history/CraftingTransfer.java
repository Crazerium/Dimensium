/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * An AE2 job is a live reservation, not clipboard data. Only the server can move it,
 * from a complete guarded CPU to one destination, in the same atomic machine write.
 * Neither history nor blueprints retain a replayable copy of the job.
 */
final class CraftingTransfer {

    static final String UNIT = "appeng.tile.crafting.TileCraftingTile";
    static final String STORAGE = "appeng.tile.crafting.TileCraftingStorageTile";
    static final String MONITOR = "appeng.tile.crafting.TileCraftingMonitorTile";

    static boolean cpu(String type) {
        return UNIT.equals(type) || STORAGE.equals(type) || MONITOR.equals(type);
    }

    static NBTTagCompound hardware(NBTTagCompound tag) {
        var result = TileSnapshots.fields(
                tag, "id", "customName", "orientation_forward", "orientation_up", "paintedColor", "proxy");
        result.setBoolean("core", false);
        return result;
    }

    private static final String[] RESERVATIONS = {"tasks", "waitingFor", "waitingForMissing", "inventory"};

    static boolean hasWork(NBTTagCompound job) {
        if (job == null) return false;
        for (String k : RESERVATIONS)
            if (job.hasKey(k) && (!job.hasKey(k, 9) || ((NBTTagList) job.getTag(k)).tagCount() > 0)) return true;
        var link = job.getCompoundTag("link");
        return job.hasKey("link")
                && !link.getBoolean("canceled")
                && !link.getBoolean("done")
                && !job.getBoolean("isComplete");
    }

    // AE2 writes maps and item lists in iteration order. Duplicate stacks must still balance exactly.
    static boolean retained(NBTTagCompound expected, NBTTagCompound actual) {
        for (String key : new String[] {
            "link",
            "suspended",
            "remainingItemCount",
            "startItemCount",
            "usedStorage",
            "waiting",
            "isComplete",
            "isMissingMode",
            "finalOutput",
            "sourcePlayer"
        }) if (expected.hasKey(key) && !expected.getTag(key).equals(actual.getTag(key))) return false;
        for (var key : RESERVATIONS) {
            var a = expected.getTagList(key, 10);
            var b = actual.getTagList(key, 10);
            if (a.tagCount() != b.tagCount()) return false;
            if (a.equals(b)) continue;
            var counts = new HashMap<NBTTagCompound, Integer>();
            for (int i = 0; i < a.tagCount(); i++) counts.merge(a.getCompoundTagAt(i), 1, Integer::sum);
            for (int i = 0; i < b.tagCount(); i++) {
                var tag = b.getCompoundTagAt(i);
                int n = counts.getOrDefault(tag, 0);
                if (n <= 0) return false;
                counts.put(tag, n - 1);
            }
        }
        return true;
    }

    // CraftingCPUCluster.readFromNBT silently skips missing and unrecognizable patterns.
    // Check them while the original CPU is still running, including when assembly will happen next tick.
    private static boolean readablePatterns(World world, NBTTagCompound job) throws ReflectiveOperationException {
        var tasks = job.getTagList("tasks", 10);
        if (tasks.tagCount() == 0) return true;
        var decode =
                Class.forName("appeng.util.item.AEItemStack").getMethod("loadItemStackFromNBT", NBTTagCompound.class);
        var stack = Class.forName("appeng.api.storage.data.IAEItemStack");
        var item = stack.getMethod("getItem");
        var contents = stack.getMethod("getItemStack");
        var pattern = Class.forName("appeng.api.implementations.ICraftingPatternItem");
        var read = pattern.getMethod("getPatternForItem", ItemStack.class, World.class);
        for (int i = 0; i < tasks.tagCount(); i++) {
            var encoded = decode.invoke(null, tasks.getCompoundTagAt(i).copy());
            if (encoded == null) return false;
            var type = item.invoke(encoded);
            if (!pattern.isInstance(type) || read.invoke(type, contents.invoke(encoded), world) == null) return false;
        }
        return true;
    }

    @Desugar
    record Route(int dimension, Vec3DInt from, Vec3DInt to, String order) {}

    @Desugar
    private record Source(int handle, int undo, String type) {}

    @Desugar
    private record Placement(int handle, Vec3DInt original, Vec3DInt destination, String type) {}

    private final Map<Vec3DInt, Source> sources = new HashMap<>();
    private final Map<Vec3DInt, Placement> targets = new HashMap<>();
    private final Map<Integer, Route> routes = new HashMap<>();
    private final List<Flight> jobs = new ArrayList<>();
    private final Set<Vec3DInt> detached = new HashSet<>();
    private int bytes;
    Vec3DInt failure;

    void source(Vec3DInt from, int handle, int undo, String type) {
        if (sources.put(from, new Source(handle, undo, type)) != null)
            throw new IllegalArgumentException("Duplicate CPU source");
    }

    void target(int handle, Vec3DInt original, Vec3DInt dest, String type) {
        if (targets.put(dest, new Placement(handle, original, dest, type)) != null)
            throw new IllegalArgumentException("Duplicate CPU target");
    }

    Map<Vec3DInt, Vec3DInt> match(int dimension, boolean replay, Map<Integer, Route> history) {
        var moves = new HashMap<Vec3DInt, Vec3DInt>();
        var ambiguous = new HashSet<Vec3DInt>();
        for (var target : targets.values()) {
            Vec3DInt from = target.original;
            if (replay) {
                var route = history.get(target.handle);
                if (route == null || route.dimension != dimension || !route.to.equals(target.destination)) continue;
                from = route.from;
            }
            var source = sources.get(from);
            if (source == null || !source.type.equals(target.type)) continue;
            if (!replay && (source.handle <= 0 || source.handle != target.handle)) continue;
            if (moves.put(from, target.destination) != null) ambiguous.add(from);
        }
        for (var p : ambiguous) moves.remove(p);
        if (!replay)
            moves.forEach((from, to) -> {
                var s = sources.get(from);
                routes.put(s.handle, new Route(dimension, from, to, ""));
                routes.put(s.undo, new Route(dimension, to, from, ""));
            });
        return moves;
    }

    /** History knows the original order ID and direction, never its inventory or progress. */
    boolean trackOrder(Vec3DInt from, Vec3DInt to, String id, boolean replay, Map<Integer, Route> history) {
        if (id.isEmpty()) return false;
        if (replay) {
            var route = history.get(targets.get(to).handle);
            return route != null && route.order.equals(id);
        }
        var s = sources.get(from);
        for (int handle : new int[] {s.handle, s.undo}) {
            var route = routes.get(handle);
            if (route == null) return false;
            routes.put(handle, new Route(route.dimension, route.from, route.to, id));
        }
        return true;
    }

    private static Vec3DInt position(TileEntity t) {
        return Vec3DInt.from(t.xCoord, t.yCoord, t.zCoord);
    }

    private static TileEntity tile(World w, Vec3DInt p) {
        if (!w.blockExists(p.x(), p.y(), p.z())) throw new IllegalStateException("Unloaded CPU position");
        return w.getTileEntity(p.x(), p.y(), p.z());
    }

    private static Object get(Object instance, String method) throws ReflectiveOperationException {
        return instance.getClass().getMethod(method).invoke(instance);
    }

    private static boolean isCpu(TileEntity tile) {
        return tile != null && cpu(tile.getClass().getName());
    }

    boolean prepare(World world, List<int[]> ops, boolean replay, Map<Integer, Route> history) {
        if (sources.isEmpty() && targets.isEmpty()) return true;
        var moves = match(world.provider.dimensionId, replay, history);
        var visited = java.util.Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        // Only retain CPU cells and their immediate neighbors, even for a million-block move.
        var nearby = new HashSet<>(sources.keySet());
        nearby.addAll(targets.keySet());
        for (var p : targets.keySet()) for (var side : ForgeDirection.VALID_DIRECTIONS) nearby.add(offset(p, side));
        var edited = new HashSet<Vec3DInt>();
        for (var op : ops) {
            var p = Vec3DInt.from(op[0], op[1], op[2]);
            if (nearby.contains(p) && !edited.add(p) && (sources.containsKey(p) || targets.containsKey(p))) {
                failure = p;
                return false;
            }
        }
        try {
            for (var p : sources.keySet()) {
                failure = p;
                var member = tile(world, p);
                if (!isCpu(member)) return false;
                var cluster = get(member, "getCluster");
                if (cluster == null) {
                    if (hasWork((NBTTagCompound) get(member, "getPreviousState"))) return false;
                    continue;
                }
                if (!visited.add(cluster)) continue;
                var state = snapshot(cluster);
                if (!(boolean) get(cluster, "isBusy") && !hasWork(state)) continue;
                int size = SnapshotStore.encodedSize(state);
                if (size > TileArchive.MAX_PAYLOAD - bytes) return false;
                bytes += size;
                if (!plan(world, cluster, state, moves, edited)) return false;
                for (var from : jobs.get(jobs.size() - 1).members)
                    if (!trackOrder(
                            from, moves.get(from), state.getCompoundTag("link").getString("CraftID"), replay, history))
                        return false;
            }
            // Even adding a block next to an untouched live CPU can force AE2 to tear it down.
            for (var p : targets.keySet()) {
                failure = p;
                for (var side : ForgeDirection.VALID_DIRECTIONS) {
                    var q = offset(p, side);
                    if (q.y() < 0 || q.y() > 255 || sources.containsKey(q) || targets.containsKey(q)) continue;
                    if (isCpu(tile(world, q))) return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError failure) {
            Dimensium.logger.warn("Cannot inspect AE2 crafting CPU", failure);
            return false;
        }
    }

    private static Vec3DInt offset(Vec3DInt p, ForgeDirection side) {
        return Vec3DInt.from(p.x() + side.offsetX, p.y() + side.offsetY, p.z() + side.offsetZ);
    }

    static boolean solid(Set<Vec3DInt> positions) {
        if (positions.isEmpty()) return false;
        Vec3DInt lo = positions.iterator().next(), hi = lo;
        for (var p : positions) {
            lo = lo.min(p);
            hi = hi.max(p);
        }
        // CraftingCPUCalculator.checkMultiblockScale limits each inclusive span to 17 blocks.
        if (hi.x() - lo.x() > 16 || hi.y() - lo.y() > 16 || hi.z() - lo.z() > 16) return false;
        return (long) (hi.x() - lo.x() + 1) * (hi.y() - lo.y() + 1) * (hi.z() - lo.z() + 1) == positions.size();
    }

    private boolean plan(
            World world, Object cluster, NBTTagCompound state, Map<Vec3DInt, Vec3DInt> moves, Set<Vec3DInt> edited)
            throws ReflectiveOperationException {
        var members = new HashSet<Vec3DInt>();
        var dest = new HashSet<Vec3DInt>();
        TileEntity core = null;
        var it = (Iterator<?>) get(cluster, "getTiles");
        while (it.hasNext()) {
            var member = (TileEntity) it.next();
            var pos = position(member);
            var to = moves.get(pos);
            if (to == null || tile(world, pos) != member || !members.add(pos) || !dest.add(to)) return false;
            if ((boolean) get(member, "isCoreBlock")) {
                if (core != null) return false;
                core = member;
            }
        }
        if (core == null || !solid(dest) || !readablePatterns(world, state)) return false;
        for (var p : dest)
            for (var side : ForgeDirection.VALID_DIRECTIONS) {
                var q = offset(p, side);
                if (targets.containsKey(q) && !dest.contains(q)) return false;
            }
        var link = state.getCompoundTag("link");
        boolean linked = state.hasKey("link")
                && !link.getBoolean("standalone")
                && !link.getBoolean("done")
                && !link.getBoolean("canceled");
        if (link.getString("CraftID").isEmpty()
                || link.getBoolean("req")
                || link.getBoolean("canceled")
                || link.getBoolean("done")) return false;
        Object activeLink = linked ? get(cluster, "getLastCraftingLink") : null;
        if (linked) {
            if (activeLink == null) return false;
            activeLink.getClass().getMethod("setNexus", Class.forName("appeng.crafting.CraftingLinkNexus"));
        }
        core.getClass().getMethod("setPreviousState", NBTTagCompound.class);
        core.getClass().getMethod("setCoreBlock", boolean.class);
        cluster.getClass().getMethod("readFromNBT", NBTTagCompound.class);
        cluster.getClass().getMethod("destroy");
        cluster.getClass().getMethod("isDestroyed");
        var grid = get(cluster, "getGrid");
        if (!sameNetwork(world, dest, edited, grid, linked)) return false;
        jobs.add(new Flight(core, cluster, state, members, dest, moves.get(position(core)), activeLink));
        return true;
    }

    private static boolean sameNetwork(
            World world, Set<Vec3DInt> dest, Set<Vec3DInt> edited, Object grid, boolean linked)
            throws ReflectiveOperationException {
        var host = Class.forName("appeng.api.networking.IGridHost");
        var node = host.getMethod("getGridNode", ForgeDirection.class);
        var network = Class.forName("appeng.api.networking.IGridNode").getMethod("getGrid");
        boolean connected = false;
        for (var pos : dest)
            for (var side : ForgeDirection.VALID_DIRECTIONS) {
                var q = offset(pos, side);
                if (q.y() < 0 || q.y() > 255 || dest.contains(q) || edited.contains(q)) continue;
                var neighbor = tile(world, q);
                if (!host.isInstance(neighbor)) continue;
                var n = node.invoke(neighbor, side.getOpposite());
                if (n == null) continue;
                if (grid == null || network.invoke(n) != grid) return false;
                connected = true;
            }
        return !linked || connected;
    }

    private static final class Flight {

        final TileEntity core;
        final Object cluster, link;
        final NBTTagCompound job;
        final Set<Vec3DInt> members, destinations;
        final Vec3DInt destination;
        boolean removed;
        TileEntity replacement;

        Flight(
                TileEntity core,
                Object cluster,
                NBTTagCompound job,
                Set<Vec3DInt> members,
                Set<Vec3DInt> destinations,
                Vec3DInt destination,
                Object link) {
            this.core = core;
            this.cluster = cluster;
            this.job = job;
            this.members = members;
            this.destinations = destinations;
            this.destination = destination;
            this.link = link;
        }

        void detach(World w) throws ReflectiveOperationException {
            // Invalidate the core first. AE2 then takes its chunk-unload path instead of cancelling and spilling.
            try {
                w.removeTileEntity(core.xCoord, core.yCoord, core.zCoord);
            } finally {
                removed = core.isInvalid();
            }
            if (!removed) throw new IllegalStateException("Cannot invalidate CPU core");
            disconnect(cluster, link);
        }

        private static void disconnect(Object cluster, Object link) throws ReflectiveOperationException {
            if (!(boolean) get(cluster, "isDestroyed")) get(cluster, "destroy");
            if (link != null)
                link.getClass()
                        .getMethod("setNexus", Class.forName("appeng.crafting.CraftingLinkNexus"))
                        .invoke(link, new Object[] {null});
        }

        TileEntity target(World w, boolean rollback) {
            var next = tile(w, rollback ? position(core) : destination);
            if (!isCpu(next) || next.getClass() != core.getClass())
                throw new IllegalStateException("Missing replacement CPU");
            return next;
        }

        void validateDestination(World w) throws ReflectiveOperationException {
            var next = target(w, false);
            checkReady(next);
            var formed = get(next, "getCluster");
            for (var p : destinations) {
                var part = tile(w, p);
                if (!isCpu(part) || part.isInvalid() || get(part, "getCluster") != formed)
                    throw new IllegalStateException("Split or missing replacement CPU");
            }
            if (formed == null) return;
            var expected = new HashSet<>(destinations);
            var it = (Iterator<?>) get(formed, "getTiles");
            while (it.hasNext()) {
                var member = (TileEntity) it.next();
                var p = position(member);
                if (!expected.remove(p) || tile(w, p) != member)
                    throw new IllegalStateException("Unexpected member of replacement CPU");
            }
            if (!expected.isEmpty()) throw new IllegalStateException("Incomplete replacement CPU");
        }

        void resume(World w, boolean rollback) throws ReflectiveOperationException {
            var next = target(w, rollback);
            if (rollback) restoreJob(next, job);
            else {
                // All destinations passed checkReady together, before installing the first order.
                replacement = next;
                install(next, job);
            }
            next.markDirty();
        }

        // A later processor failed. Withdraw an already installed order before reverting the blocks.
        void withdraw(World w) throws ReflectiveOperationException {
            if (replacement == null) return;
            var formed = get(replacement, "getCluster");
            if (formed == null) {
                replacement
                        .getClass()
                        .getMethod("setPreviousState", NBTTagCompound.class)
                        .invoke(replacement, new Object[] {null});
                replacement.getClass().getMethod("setCoreBlock", boolean.class).invoke(replacement, false);
                return;
            }
            var newLink = get(formed, "getLastCraftingLink");
            var it = (Iterator<?>) get(formed, "getTiles");
            while (it.hasNext()) {
                var part = (TileEntity) it.next();
                if (!(boolean) get(part, "isCoreBlock")) continue;
                w.removeTileEntity(part.xCoord, part.yCoord, part.zCoord);
                if (!part.isInvalid()) throw new IllegalStateException("Cannot withdraw CPU order");
                disconnect(formed, newLink);
                return;
            }
            throw new IllegalStateException("Cannot find replacement CPU core");
        }
    }

    private static NBTTagCompound snapshot(Object cluster) throws ReflectiveOperationException {
        var state = new NBTTagCompound();
        cluster.getClass().getMethod("writeToNBT", NBTTagCompound.class).invoke(cluster, state);
        return state;
    }

    private static void checkReady(Object next) throws ReflectiveOperationException {
        if (hasWork((NBTTagCompound) get(next, "getPreviousState")))
            throw new IllegalStateException("CPU has a pending order");
        var formed = get(next, "getCluster");
        if (formed != null && ((boolean) get(formed, "isBusy") || hasWork(snapshot(formed))))
            throw new IllegalStateException("Destination CPU is already busy");
    }

    static void restoreJob(Object next, NBTTagCompound job) throws ReflectiveOperationException {
        checkReady(next);
        install(next, job);
    }

    private static void install(Object next, NBTTagCompound job) throws ReflectiveOperationException {
        var formed = get(next, "getCluster");
        if (formed == null) {
            next.getClass().getMethod("setPreviousState", NBTTagCompound.class).invoke(next, job.copy());
            next.getClass().getMethod("setCoreBlock", boolean.class).invoke(next, true);
            if (!job.equals(get(next, "getPreviousState")) || !(boolean) get(next, "isCoreBlock"))
                throw new IllegalStateException("CPU did not retain the order");
        } else {
            formed.getClass().getMethod("readFromNBT", NBTTagCompound.class).invoke(formed, job.copy());
            if (!retained(job, snapshot(formed))) throw new IllegalStateException("CPU order incomplete after restore");
        }
    }

    boolean detach(World world) {
        try {
            for (var job : jobs) {
                job.detach(world);
                detached.addAll(job.members);
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            for (var job : jobs) if (job.removed) detached.addAll(job.members);
            Dimensium.logger.error("Could not detach crafting CPU", failure);
            return false;
        }
    }

    boolean restoreSource(int[] op) {
        return !detached.isEmpty() && detached.contains(Vec3DInt.from(op[0], op[1], op[2]));
    }

    boolean resume(World world, boolean rollback, Map<Integer, Route> history) {
        if (rollback) {
            boolean ok = true;
            for (var job : jobs) {
                if (!job.removed) continue;
                try {
                    job.resume(world, true);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                    Dimensium.logger.error("Failed to restore original AE2 CPU at {}", position(job.core), failure);
                    ok = false;
                }
            }
            return ok;
        }
        try {
            for (var job : jobs) job.validateDestination(world);
            for (var job : jobs) job.resume(world, false);
            // An idle CPU needs no replay permission. Do not retain live clusters for the rest of a large edit.
            routes.forEach((key, route) -> {
                if (!route.order.isEmpty()) history.put(key, route);
            });
            jobs.clear();
            detached.clear();
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            Dimensium.logger.error("Failed to move AE2 crafting CPU", failure);
            for (var job : jobs) {
                try {
                    job.withdraw(world);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                    Dimensium.logger.error("Failed to withdraw AE2 order at {}", job.destination, error);
                }
            }
            return false;
        }
    }
}

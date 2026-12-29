/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.network.PacketEditProgress;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketHistoryEntry;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.PerfTrace;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

/**
 * Drains large block edits across multiple server ticks to avoid stalling the
 * main thread (which is also the render thread in single-player).
 *
 * Flow per edit:
 * Tick 0 (capture): before-state is read from the world, PacketHistoryEntry sent to client.
 * Drain section runs, then spread lighting updates and client notifications across ticks.
 *
 * drainPlayer() forces a full synchronous flush before undo/redo.
 */
public class ServerEditQueue {

    public static final ServerEditQueue INSTANCE = new ServerEditQueue();

    // Sparse and special edits retain their original per-tick budget.
    private static final int BLOCKS_PER_TICK = 2000;
    // Let PlayerManager coalesce dense edits into section updates. Budget notifications
    // across the entire edit, not separately for every affected chunk.
    private static final int NOTIFY_BUDGET = 4096;

    private static final Map<UUID, Queue<PendingEdit>> queues = new HashMap<>();

    private static final class PendingEdit {

        final TileSnapshots tiles;
        TileSnapshots.Batch batch = new TileSnapshots.Batch();
        final World world;
        final EntityPlayerMP player;
        final int txId;
        final String action;
        int linkedCount;
        List<int[]> ops;
        final boolean report;
        final boolean supportsProgress;
        boolean cancelRequested, placement;
        PlacementUndo undo;
        Vec3DInt nbtFailure;
        int originalSize;
        final Map<int[], net.minecraft.tileentity.TileEntity> placedTiles = new java.util.IdentityHashMap<>();

        void rememberTile(int[] row) {
            if (!placement || row.length <= 5) return;
            var tile = world.getTileEntity(row[0], row[1], row[2]);
            if (tile != null) placedTiles.put(row, tile);
        }

        void finish(int count) {
            if (undo == null) report(PacketEditProgress.DONE, count);
            else
                PacketHandler.CHANNEL.sendTo(
                        PacketEditProgress.rollback(txId, undo.conflict, undo.remaining, originalSize, nbtFailure),
                        player);
        }

        int notified, notifyTicks, writeTicks;
        java.util.Iterator<Long> lighting;
        int lightIndex, litChunks;

        void reportUpdates() {
            if (!report || undo != null) return;
            int done = litChunks + lightIndex + notified;
            int total = affectedChunks.size() + 2 * ops.size();
            PacketHandler.CHANNEL.sendTo(
                    new PacketEditProgress(txId, PacketEditProgress.UPDATING, done, total), player);
        }

        void report(int phase, int completed) {
            if (report
                    || (supportsProgress
                            && (phase == PacketEditProgress.DONE || phase == PacketEditProgress.CANCELLED)))
                PacketHandler.CHANNEL.sendTo(new PacketEditProgress(txId, phase, completed, ops.size()), player);
        }

        boolean capturedBefore = false;
        int[][] before;
        int cursor = 0;
        // Chunk columns touched during drain; populated lazily via WorldUtils.packChunkKey.
        final Set<Long> affectedChunks = new HashSet<>();
        // Ops grouped by chunk section for the notification phase (populated when drain completes).
        // null = notify phase not started yet.
        Map<Long, Deque<int[]>> pendingNotify = null;

        PendingEdit(
                TileSnapshots tiles,
                World world,
                EntityPlayerMP player,
                int txId,
                String action,
                List<int[]> ops,
                boolean supportsProgress) {
            this.tiles = tiles;
            this.world = world;
            this.player = player;
            this.txId = txId;
            this.action = action;
            this.ops = ops;
            this.supportsProgress = supportsProgress;
            this.report = supportsProgress && ops.size() > BLOCKS_PER_TICK;
        }
    }

    /**
     * Enqueue a client-originated edit for deferred processing.
     * No world access happens here — executeServer() returns immediately.
     */
    public static void enqueue(
            UUID playerId,
            World world,
            EntityPlayerMP player,
            int txId,
            String action,
            List<int[]> ops,
            boolean supportsProgress) {
        enqueue(playerId, world, player, txId, action, ops, supportsProgress, false);
    }

    public static void enqueue(
            UUID playerId,
            World world,
            EntityPlayerMP player,
            int txId,
            String action,
            List<int[]> ops,
            boolean supportsProgress,
            boolean placement) {
        if (ops.isEmpty()) return;
        Queue<PendingEdit> queue = queues.computeIfAbsent(playerId, k -> new LinkedList<>());
        PendingEdit edit =
                new PendingEdit(TileSnapshots.forPlayer(player), world, player, txId, action, ops, supportsProgress);
        edit.placement = placement && supportsProgress;
        edit.originalSize = ops.size();
        edit.batch.verifyWrites = edit.placement;
        queue.add(edit);
    }

    /** Stop only the sender's active transaction and only while there are still blocks left to write. */
    static boolean hasPending(UUID id) {
        var queue = queues.get(id);
        return queue != null && !queue.isEmpty();
    }

    public static void requestCancel(EntityPlayerMP player, int txId) {
        Queue<PendingEdit> queue = queues.get(player.getUniqueID());
        PendingEdit edit = queue == null ? null : queue.peek();
        if (edit != null
                && edit.player == player
                && edit.world == player.worldObj
                && edit.report
                && edit.undo == null
                && edit.txId == txId
                && edit.capturedBefore
                && edit.cursor < edit.ops.size()) {
            edit.cancelRequested = true;
        }
    }

    private static void stopAtCursor(PendingEdit edit) {
        if (!edit.cancelRequested) return;
        edit.cancelRequested = false;
        edit.report(PacketEditProgress.CANCELLED, edit.cursor);
        edit.ops = edit.ops.subList(0, edit.cursor);
    }

    /**
     * Synchronously flush all pending ops for a player.
     * Must be called before undo/redo to prevent in-flight edits from
     * overwriting the restored before-state.
     */
    public static void drainPlayer(UUID playerId) {
        Queue<PendingEdit> q = queues.remove(playerId);
        if (q == null) return;
        for (PendingEdit edit : q) {
            if (!edit.capturedBefore && !captureAndSend(edit)) continue;
            stopAtCursor(edit);
            while (edit.cursor < edit.ops.size()) {
                if (!applyNext(edit)) break;
            }
            // Synchronous finalize: sky light + notifications all at once (undo/redo path, player-triggered).
            if (edit.undo != null && edit.batch != null) while (!rollbackStep(edit, Long.MAX_VALUE)) {}
            if (edit.batch != null) edit.batch.neighbors.finish(edit.world);
            EditHistory.finalizeChunks(edit.world, edit.affectedChunks, edit.ops);
            edit.finish(edit.cursor);
        }
    }

    /** Remove pending ops for a player without applying (on logout). */
    public static void clearPlayer(UUID playerId) {
        var q = queues.remove(playerId);
        if (q == null) return;
        for (var edit : q) {
            if (edit.batch == null) continue;
            if (edit.undo != null) {
                // Session snapshots are closed immediately after logout. Finish recovery while they're still valid.
                while (!rollbackStep(edit, Long.MAX_VALUE)) {}
                edit.batch.neighbors.finish(edit.world);
                EditHistory.finalizeChunks(edit.world, edit.affectedChunks, edit.ops);
            } else if (edit.cursor > 0) edit.batch.neighbors.finish(edit.world);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        TerrainQueue.tick();
        for (Queue<PendingEdit> q : queues.values()) {
            PendingEdit edit = q.peek();
            if (edit == null) continue;

            // Phase 0: capture before-state and send history packet.
            if (!edit.capturedBefore) {
                PerfTrace.begin("[SERVER] captureAndSend ops=" + edit.ops.size());
                PerfTrace.push("captureBeforeState");
                boolean ready = captureAndSend(edit);
                PerfTrace.pop();
                PerfTrace.end(0);
                if (!ready) {
                    q.poll();
                    continue;
                }
                // Small edits should reach the authoritative world and its watchers this tick.
                if (edit.ops.size() <= BLOCKS_PER_TICK) {
                    boolean ok = applyImmediately(edit.world, edit.tiles, edit.ops, edit.before, edit.batch);
                    if (!ok && edit.placement) {
                        edit.nbtFailure = edit.batch.nbtFailure;
                        edit.undo = new PlacementUndo(0, 0, !edit.batch.restoreFailed);
                        edit.finish(0);
                        q.poll();
                        continue;
                    }
                    if (!ok) {
                        edit.report(PacketEditProgress.CANCELLED, 0);
                        reject(edit.player, edit.txId, edit.supportsProgress);
                    }
                    edit.report(PacketEditProgress.DONE, ok ? edit.ops.size() : 0);
                    q.poll();
                    continue;
                }
                // A running machine can consume input between ticks. Apply its atomic group in the capture tick.
                if (!edit.batch.machines.isEmpty() && !applyNext(edit)) {
                    edit.finish(0);
                    q.poll();
                    continue;
                }
                if (edit.cursor == edit.ops.size()) {
                    edit.batch.neighbors.finish(edit.world);
                    EditHistory.finalizeChunks(edit.world, edit.affectedChunks, edit.ops);
                    edit.finish(edit.cursor);
                    q.poll();
                }
                continue;
            }

            // Dense sections use a separate budget. Keep linked tiles in their atomic group.
            if (edit.undo != null && edit.batch != null) {
                if (!rollbackStep(edit, System.nanoTime() + 4000000L)) continue;
                edit.batch.neighbors.finish(edit.world);
                edit.batch = null;
                edit.before = null;
                if (edit.ops.isEmpty()) {
                    edit.finish(0);
                    q.poll();
                } else {
                    edit.lighting = edit.affectedChunks.iterator();
                    edit.pendingNotify = new HashMap<>();
                }
                continue;
            }
            if (edit.cancelRequested && edit.cursor == 0) {
                edit.report(PacketEditProgress.CANCELLED, 0);
                edit.report(PacketEditProgress.DONE, 0);
                q.poll();
                continue;
            }
            if (edit.cursor < edit.ops.size()) {
                PerfTrace.begin("[SERVER] drainEdit cursor=" + edit.cursor + "/" + edit.ops.size());
                stopAtCursor(edit);
                PerfTrace.push("applyBlocks");
                edit.batch.live = new ChunkTileUsage();
                int start = edit.cursor;
                long deadline = System.nanoTime() + 4000000L;
                while (edit.cursor < edit.ops.size() && edit.cursor - start < 8192) {
                    int end = Math.min(start + 8192, denseEnd(edit.ops, edit.before, edit.cursor));
                    if (end - edit.cursor >= 128) {
                        if (!writeSection(edit, end)) break;
                    } else {
                        int limit = Math.min(end, start + BLOCKS_PER_TICK);
                        if (limit <= edit.cursor) break;
                        while (edit.cursor < limit) if (!applyNext(edit)) break;
                    }
                    if (System.nanoTime() >= deadline) break;
                }
                PerfTrace.pop();
                if (edit.undo != null) {
                    PerfTrace.end(10);
                    continue;
                }
                if (edit.cursor < edit.ops.size() && (edit.writeTicks++ % 5 == 0)) {
                    edit.report(PacketEditProgress.WRITING, edit.cursor);
                }
                if (edit.cursor >= edit.ops.size()) {
                    edit.batch.neighbors.finish(edit.world);
                    edit.before = null;
                    edit.batch = null;
                    if (edit.ops.isEmpty()) {
                        edit.report(PacketEditProgress.DONE, 0);
                        q.poll();
                        PerfTrace.end(10);
                        continue;
                    }
                    edit.lighting = edit.affectedChunks.iterator();
                    edit.reportUpdates();
                    edit.pendingNotify = new HashMap<>();
                }
                PerfTrace.end(10);
                continue;
            }

            // Send whole sections together whenever they fit in the remaining budget.
            if (edit.lighting != null && !finishLighting(edit)) {
                if (++edit.notifyTicks % 5 == 0) edit.reportUpdates();
                continue;
            }
            if (edit.pendingNotify != null && !edit.pendingNotify.isEmpty()) {
                PerfTrace.begin("[SERVER] notifyBlocks sections=" + edit.pendingNotify.size());
                PerfTrace.push("markBlockForUpdate");
                edit.notified += drainNotifications(
                        edit.pendingNotify,
                        op -> edit.world.markBlockForUpdate(op[0], op[1], op[2]),
                        net.minecraftforge.common.ForgeModContainer.clumpingThreshold,
                        op -> op.length > 5 || edit.world.getTileEntity(op[0], op[1], op[2]) != null);
                PerfTrace.pop();
                PerfTrace.end(10);
                if (edit.pendingNotify.isEmpty()) {
                    edit.finish(edit.notified);
                    q.poll();
                } else if (++edit.notifyTicks % 5 == 0) {
                    edit.reportUpdates();
                }
            }
        }
    }

    public static long sectionKey(int[] op) {
        // Chunk coordinates inside the world border fit in 22 bits each.
        return ((long) (op[0] >> 4) << 26) | (((op[2] >> 4) & 0x3fffffL) << 4) | (op[1] >> 4);
    }

    static int drainNotifications(Map<Long, Deque<int[]>> sections, java.util.function.Consumer<int[]> notify) {
        return drainNotifications(sections, notify, Integer.MAX_VALUE, op -> false);
    }

    // Forge 1.7.10 sends a section packet at clumpingThreshold, but sends tile descriptions
    // only for explicitly flagged positions. Count distinct positions within this tick.
    static int drainNotifications(
            Map<Long, Deque<int[]>> sections,
            java.util.function.Consumer<int[]> notify,
            int clumpingThreshold,
            java.util.function.Predicate<int[]> needsDescription) {
        int sent = 0;
        int threshold = Math.max(2, clumpingThreshold);
        var it = sections.values().iterator();
        while (it.hasNext() && sent < NOTIFY_BUDGET) {
            var ops = it.next();
            if (sent != 0 && ops.size() > NOTIFY_BUDGET - sent) break;
            java.util.BitSet seen = ops.size() > threshold ? new java.util.BitSet(4096) : null;
            int unique = 0;
            while (!ops.isEmpty() && sent < NOTIFY_BUDGET) {
                var op = ops.removeFirst();
                if (seen == null || unique < threshold || needsDescription.test(op)) {
                    notify.accept(op);
                    if (seen != null && unique < threshold) {
                        int key = ((op[0] & 15) << 8) | ((op[1] & 15) << 4) | (op[2] & 15);
                        if (!seen.get(key)) {
                            seen.set(key);
                            unique++;
                        }
                    }
                }
                sent++;
            }
            if (ops.isEmpty()) it.remove();
        }
        return sent;
    }

    private static boolean captureAndSend(PendingEdit edit) {
        int[][] before = edit.tiles.prepare(edit.world, edit.ops, edit.batch);
        if (before == null) {
            rejectInvalidData(edit.player, edit.txId, edit.supportsProgress);
            return false;
        }
        if (edit.ops.size() > BLOCKS_PER_TICK && edit.batch.linked()) {
            edit.linkedCount = edit.batch.groupLinked(edit.ops, before);
            PacketHistoryEntry.sendReordered(
                    edit.player, edit.txId, edit.action, before, edit.ops.toArray(new int[0][]));
        } else {
            PacketHistoryEntry.sendChunked(edit.player, edit.txId, edit.action, before, null);
        }
        edit.before = before;
        edit.capturedBefore = true;
        edit.report(PacketEditProgress.WRITING, 0);
        return true;
    }

    public static void rejectInvalidData(EntityPlayerMP player, int txId, boolean supportsProgress) {
        var tiles = TileSnapshots.forPlayer(player);
        if (supportsProgress && tiles.budgetFailure) {
            PacketHandler.CHANNEL.sendTo(PacketEditProgress.nbtRejected(txId, tiles.failurePosition()), player);
            return;
        }
        if (supportsProgress && tiles.missingSnapshot > 0) {
            PacketHandler.CHANNEL.sendTo(
                    PacketEditProgress.missing(txId, tiles.failurePosition(), tiles.missingSnapshot), player);
            return;
        }
        if (supportsProgress && tiles.deviceFailure) {
            PacketHandler.CHANNEL.sendTo(PacketEditProgress.deviceRejected(txId, tiles.failurePosition()), player);
            return;
        }
        if (supportsProgress && tiles.cpuFailure) {
            PacketHandler.CHANNEL.sendTo(PacketEditProgress.craftingRejected(txId, tiles.failurePosition()), player);
            return;
        }
        reject(player, txId, supportsProgress, tiles.failurePosition());
    }

    public static void reject(EntityPlayerMP player, int txId, boolean supportsProgress) {
        reject(player, txId, supportsProgress, null);
    }

    private static void reject(EntityPlayerMP player, int txId, boolean supportsProgress, Vec3DInt failure) {
        if (supportsProgress) PacketHandler.CHANNEL.sendTo(PacketEditProgress.rejected(txId, failure), player);
        else
            player.addChatMessage(new net.minecraft.util.ChatComponentText(
                    "Dimensium: unsupported block data. Edit cancelled." + (failure == null ? "" : " " + failure)));
    }

    static boolean applyImmediately(
            World world, TileSnapshots tiles, List<int[]> ops, int[][] before, TileSnapshots.Batch batch) {
        // BlockTile.breakBlock removes the other members of the old structure. Finish that
        // cascade before placing any new member (especially for an overlapping move).
        int last = -1;
        if (batch.crafting.detach(world) && clearStructures(world, ops, batch.sources)) {
            for (int i = 0; i < ops.size(); i++) {
                if (!batch.canPlace(world, i, ops.get(i))) break;
                last = i;
                if (!place(world, tiles, ops.get(i), before[i][3], false, batch)) break;
                if (i == ops.size() - 1) {
                    if (!verifyGrouped(world, tiles, ops, batch)) break;
                    if (!batch.crafting.resume(world, false, tiles.cpuHistory)) break;
                    if (ops.size() == before.length) batch.neighbors.finish(world);
                    return true;
                }
            }
            if (ops.isEmpty()) return true;
        }
        // A single break can have changed source rows beyond the cursor as well.
        if (last >= 0 && !clearStructures(world, ops.subList(0, last + 1), batch.destinations))
            batch.restoreFailed = true;
        for (int i = ops.size() - 1; i >= 0; i--) {
            int[] old = before[i];
            if (i <= last
                    || batch.crafting.restoreSource(old)
                    || (batch.sources.linked() && batch.sources.contains(Vec3DInt.from(old[0], old[1], old[2])))) {
                if (!write(world, tiles, old, ops.get(i)[3], false, batch)) batch.restoreFailed = true;
            }
        }
        if (!batch.crafting.resume(world, true, tiles.cpuHistory)) batch.restoreFailed = true;
        batch.neighbors.finish(world);
        return false;
    }

    private static boolean clearStructures(World world, List<int[]> rows, LittleTileLinks links) {
        if (!links.linked()) return true;
        for (int[] row : rows) {
            Vec3DInt pos = Vec3DInt.from(row[0], row[1], row[2]);
            if (!links.contains(pos)) continue;
            try {
                WorldUtils.setBlock(world, pos, Blocks.air, 0, 2);
                if (WorldUtils.getBlock(world, pos) != Blocks.air) return false;
            } catch (RuntimeException e) {
                Dimensium.logger.error("Failed to clear linked structure at {}", pos, e);
                return false;
            }
        }
        return true;
    }

    public static boolean replay(EntityPlayerMP player, List<int[]> ops) {
        return TileSnapshots.forPlayer(player).replay(player.worldObj, ops);
    }

    // A move can place its destinations before vacating its sources. Only the final state
    // of a group written in the same tick can reach disk. A failed check rolls back the group.
    private static boolean verifyGrouped(World world, TileSnapshots tiles, List<int[]> ops, TileSnapshots.Batch batch) {
        if (batch.groupedChunks.isEmpty()) return true;
        var seen = new HashSet<Long>();
        for (int[] op : ops) {
            if (!batch.grouped(op) || !seen.add(ChunkTileUsage.key(op[0], op[2]))) continue;
            try {
                if (batch.live.verify(world, op, batch.budget.limit)) continue;
            } catch (RuntimeException | LinkageError error) {
                Dimensium.logger.warn("Cannot verify moved tiles at {}, {}, {}", op[0], op[1], op[2], error);
            }
            tiles.rejectBudget(op);
            batch.nbtFailure = tiles.failurePosition();
            return false;
        }
        return true;
    }

    private static boolean place(
            World world, TileSnapshots tiles, int[] op, int priorId, boolean fast, TileSnapshots.Batch batch) {
        if (!write(world, tiles, op, priorId, fast, batch)) return false;
        if (batch.rollingBack || batch.grouped(op)) return true;
        if (op.length <= 5 || op[3] == 0 || TileSnapshots.forceReplace(op)) {
            batch.live.removed(op);
            return true;
        }
        try {
            if (batch.live.placed(world, op, batch.budget.limit)) return true;
        } catch (RuntimeException | LinkageError error) {
            Dimensium.logger.warn("Cannot measure placed tile at {}, {}, {}", op[0], op[1], op[2], error);
        }
        tiles.rejectBudget(op);
        batch.nbtFailure = tiles.failurePosition();
        return false;
    }

    private static boolean write(
            World world, TileSnapshots tiles, int[] op, int priorId, boolean fast, TileSnapshots.Batch batch) {
        try {
            Vec3DInt pos = Vec3DInt.from(op[0], op[1], op[2]);
            Block block = Block.getBlockById(op[3]);
            batch.neighbors.record(pos, Block.getBlockById(priorId), block);
            if (batch.lightSources.contains(pos)
                    && LampFixture.directional(TileMaterial.defaultTile(
                            world.getBlock(op[0], op[1], op[2]).getClass().getName()))) {
                // Even a replacement by an identical lamp must run breakBlock and invalidate
                // its old temporary light nodes before the new tile is initialized.
                WorldUtils.setBlock(world, pos, Blocks.air, 0, 2);
                if (WorldUtils.getBlock(world, pos) != Blocks.air)
                    throw new IllegalStateException("Light could not be detached");
            } else if (batch.machines.contains(pos) && world.getTileEntity(pos.x(), pos.y(), pos.z()) != null) {
                // The old TE was captured before the first write. Detach it before breakBlock can spill
                // inventory on the floor, then force a fresh instance even for equal block and metadata.
                world.removeTileEntity(pos.x(), pos.y(), pos.z());
                WorldUtils.setBlock(world, pos, Blocks.air, 0, 2);
                if (WorldUtils.getBlock(world, pos) != Blocks.air)
                    throw new IllegalStateException("Machine could not be detached");
            }
            int meta = batch.mounts.isEmpty() ? op[4] : batch.mounts.getOrDefault(op, op[4]);
            if (fast) EditHistory.applyBlockFast(world, pos, block, meta);
            else EditHistory.applyBlock(world, pos, block, meta);
            if (batch.verifyWrites && !matches(world, op, meta))
                throw new IllegalStateException("World rejected placement");
            if (op.length > 5 && op[3] != 0) tiles.restore(world, op, batch);
            if (!fast) world.markBlockForUpdate(op[0], op[1], op[2]);
            return true;
        } catch (RuntimeException | LinkageError e) {
            Dimensium.logger.error("Edit failed at {}, {}, {} for block {}", op[0], op[1], op[2], op[3], e);
            return false;
        }
    }

    private static boolean finishLighting(PendingEdit edit) {
        long deadline = System.nanoTime() + 4000000L;
        while (edit.lighting.hasNext()) {
            long key = edit.lighting.next();
            edit.litChunks++;
            var chunk = edit.world.getChunkFromChunkCoords((int) (key >> 32), (int) key);
            if (chunk != null) chunk.generateSkylightMap();
            if (System.nanoTime() >= deadline) return false;
        }
        while (edit.lightIndex < edit.ops.size()) {
            var op = edit.ops.get(edit.lightIndex++);
            edit.world.func_147451_t(op[0], op[1], op[2]);
            edit.pendingNotify
                    .computeIfAbsent(sectionKey(op), k -> new ArrayDeque<>())
                    .add(op);
            if ((edit.lightIndex & 63) == 0 && System.nanoTime() >= deadline) return false;
        }
        edit.lighting = null;
        return true;
    }

    static int denseEnd(List<int[]> ops, int[][] before, int start) {
        long section = sectionKey(ops.get(start));
        int end = start;
        while (end < ops.size() && end - start < 4096) {
            int[] op = ops.get(end);
            if (op.length != 5 || op[4] > 15 || before[end].length != 5 || sectionKey(op) != section) break;
            end++;
        }
        return Math.max(start + 1, end);
    }

    // One chunk lookup per dense run. Use the modded Chunk setter for lighting hooks and extended IDs.
    // A previous tick may have observed air here. Leave a newly occupied cell untouched
    // and retain only the completed prefix for undo. Never roll the new block back to air.
    private static boolean matches(World world, int[] op, int meta) {
        Block target = Block.getBlockById(op[3]);
        return world.getBlock(op[0], op[1], op[2]) == target
                && (target == Blocks.air
                        || meta > 15
                        || world.getBlockMetadata(op[0], op[1], op[2])
                                == WorldUtils.adjustMetaForPlacement(target, meta));
    }

    private static boolean stillPlaced(PendingEdit edit, int index) {
        var row = edit.ops.get(index);
        if (!matches(edit.world, row, edit.batch.mounts.getOrDefault(row, row[4]))) return false;
        var expected = edit.placedTiles.get(row);
        return expected == edit.world.getTileEntity(row[0], row[1], row[2]);
    }

    private static boolean rollbackStep(PendingEdit edit, long deadline) {
        var undo = edit.undo;
        boolean done;
        try {
            done = undo.step(
                    BLOCKS_PER_TICK,
                    deadline,
                    i -> stillPlaced(edit, i)
                            && write(
                                    edit.world,
                                    edit.tiles,
                                    edit.before[i],
                                    edit.ops.get(i)[3],
                                    false,
                                    edit.batch),
                    () -> {
                        var group = new ArrayList<int[]>(undo.linked);
                        for (int i = 0; i < undo.linked; i++) {
                            if (!stillPlaced(edit, i)) return false;
                            group.add(edit.before[i]);
                        }
                        return edit.tiles.replay(edit.world, group, null, true);
                    });
        } catch (RuntimeException | LinkageError failure) {
            Dimensium.logger.error("Placement rollback failed at {}", undo.remaining, failure);
            undo.conflict = true;
            return true;
        }
        if (!done && deadline != Long.MAX_VALUE && edit.writeTicks++ % 5 == 0)
            PacketHandler.CHANNEL.sendTo(
                    new PacketEditProgress(
                            edit.txId, PacketEditProgress.REVERTING, undo.written - undo.remaining, undo.written),
                    edit.player);
        if (undo.conflict && done)
            Dimensium.logger.warn(
                    "Incomplete placement rollback for transaction {}, remaining prefix {}", edit.txId, undo.remaining);
        return done;
    }

    private static void failed(PendingEdit edit, boolean restoredCell) {
        if (edit.placement) {
            edit.nbtFailure = edit.batch.nbtFailure;
            edit.undo = new PlacementUndo(edit.cursor, edit.linkedCount, restoredCell);
            edit.ops = edit.ops.subList(0, edit.cursor);
            edit.cancelRequested = false;
        } else {
            edit.cancelRequested = true;
            stopAtCursor(edit);
        }
    }

    private static boolean canContinue(PendingEdit edit, int[] op) {
        if (edit.batch.canPlace(edit.world, edit.cursor, op)) return true;
        failed(edit, true);
        return false;
    }

    private static boolean writeSection(PendingEdit edit, int end) {
        var first = edit.ops.get(edit.cursor);
        int x = first[0] >> 4, z = first[2] >> 4;
        var chunk = edit.world.getChunkFromChunkCoords(x, z);
        edit.affectedChunks.add(WorldUtils.packChunkKey(x, z));
        while (edit.cursor < end) {
            int i = edit.cursor;
            var op = edit.ops.get(i);
            if (!canContinue(edit, op)) {
                chunk.setChunkModified();
                return false;
            }
            var pos = Vec3DInt.from(op[0], op[1], op[2]);
            var target = Block.getBlockById(op[3]);
            try {
                edit.batch.neighbors.record(pos, Block.getBlockById(edit.before[i][3]), target);
                int meta = WorldUtils.adjustMetaForPlacement(target, op[4]);
                if (!chunk.func_150807_a(op[0] & 15, op[1], op[2] & 15, target, meta)
                        && (chunk.getBlock(op[0] & 15, op[1], op[2] & 15) != target
                                || chunk.getBlockMetadata(op[0] & 15, op[1], op[2] & 15) != meta))
                    throw new IllegalStateException("Chunk rejected block");
                edit.cursor++;
            } catch (RuntimeException | LinkageError error) {
                Dimensium.logger.error("Section write failed at {}", pos, error);
                failed(edit, write(edit.world, edit.tiles, edit.before[i], op[3], false, edit.batch));
                chunk.setChunkModified();
                return false;
            }
        }
        chunk.setChunkModified();
        return true;
    }

    private static boolean applyNext(PendingEdit edit) {
        if (edit.cursor == 0 && edit.linkedCount > 0) {
            List<int[]> linked = edit.ops.subList(0, edit.linkedCount);
            if (!applyImmediately(edit.world, edit.tiles, linked, edit.before, edit.batch)) {
                failed(edit, !edit.batch.restoreFailed);
                return false;
            }
            for (int[] row : linked) edit.rememberTile(row);
            for (int[] row : linked) edit.affectedChunks.add(WorldUtils.packChunkKey(row[0] >> 4, row[2] >> 4));
            edit.cursor = edit.linkedCount;
            return true;
        }
        int[] op = edit.ops.get(edit.cursor);
        if (!canContinue(edit, op)) return false;
        edit.affectedChunks.add(WorldUtils.packChunkKey(op[0] >> 4, op[2] >> 4));
        if (!place(edit.world, edit.tiles, op, edit.before[edit.cursor][3], true, edit.batch)) {
            // Previous ticks may already be visible. Retain the completed prefix in history.
            failed(edit, write(edit.world, edit.tiles, edit.before[edit.cursor], op[3], false, edit.batch));
            return false;
        }
        edit.rememberTile(op);
        edit.cursor++;
        return true;
    }
}

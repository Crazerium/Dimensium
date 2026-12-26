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
 * Tick 1..N (drain): BLOCKS_PER_TICK blocks written via chunk internals (no per-block lighting).
 * Tick N+1 (finalize): sky light recalculated per affected chunk; clients notified.
 *
 * drainPlayer() forces a full synchronous flush before undo/redo.
 */
public class ServerEditQueue {

    public static final ServerEditQueue INSTANCE = new ServerEditQueue();

    /**
     * Blocks applied per server tick. Lighting is deferred to finalize, so this
     * can be much higher than the old 300. At 20 TPS = 40,000 blocks/sec.
     */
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
        boolean cancelRequested;
        int notified, notifyTicks;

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
                World world,
                EntityPlayerMP player,
                int txId,
                String action,
                List<int[]> ops,
                boolean supportsProgress) {
            this.tiles = TileSnapshots.forPlayer(player);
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
        if (ops.isEmpty()) return;
        Queue<PendingEdit> queue = queues.computeIfAbsent(playerId, k -> new LinkedList<>());
        PendingEdit edit = new PendingEdit(world, player, txId, action, ops, supportsProgress);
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
            if (edit.batch != null) edit.batch.neighbors.finish(edit.world);
            EditHistory.finalizeChunks(edit.world, edit.affectedChunks, edit.ops);
            edit.report(PacketEditProgress.DONE, edit.cursor);
        }
    }

    /** Remove pending ops for a player without applying (on logout). */
    public static void clearPlayer(UUID playerId) {
        queues.remove(playerId);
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
                    if (!ok) {
                        edit.report(PacketEditProgress.CANCELLED, 0);
                        reject(edit.player, edit.txId, edit.supportsProgress);
                    }
                    edit.report(PacketEditProgress.DONE, ok ? edit.ops.size() : 0);
                    q.poll();
                    continue;
                }
                continue;
            }

            // Phase 1: apply blocks at BLOCKS_PER_TICK rate.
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
                int start = edit.cursor;
                while (edit.cursor < edit.ops.size() && edit.cursor - start < BLOCKS_PER_TICK) {
                    if (!applyNext(edit)) break;
                }
                PerfTrace.pop();
                if (edit.cursor < edit.ops.size()
                        && (edit.cursor == BLOCKS_PER_TICK || edit.cursor % (5 * BLOCKS_PER_TICK) == 0)) {
                    edit.report(PacketEditProgress.WRITING, edit.cursor);
                }
                // When drain completes, do skylight + light recalc in the same tick
                // (cheap), then build pendingNotify for the throttled notify phase.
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
                    PerfTrace.push("skylightAndLightRecalc chunks=" + edit.affectedChunks.size());
                    EditHistory.skylightAndLightRecalc(edit.world, edit.affectedChunks, edit.ops);
                    PerfTrace.pop();
                    PerfTrace.push("buildPendingNotify ops=" + edit.ops.size());
                    edit.report(PacketEditProgress.UPDATING, 0);
                    edit.pendingNotify = new HashMap<>();
                    for (int[] op : edit.ops) {
                        long ck = sectionKey(op);
                        edit.pendingNotify
                                .computeIfAbsent(ck, k -> new ArrayDeque<>())
                                .add(op);
                    }
                    PerfTrace.pop();
                }
                PerfTrace.end(10);
                continue;
            }

            // Send whole sections together whenever they fit in the remaining budget.
            if (edit.pendingNotify != null && !edit.pendingNotify.isEmpty()) {
                PerfTrace.begin("[SERVER] notifyBlocks sections=" + edit.pendingNotify.size());
                PerfTrace.push("markBlockForUpdate");
                edit.notified += drainNotifications(
                        edit.pendingNotify, op -> edit.world.markBlockForUpdate(op[0], op[1], op[2]));
                PerfTrace.pop();
                PerfTrace.end(10);
                if (edit.pendingNotify.isEmpty()) {
                    edit.report(PacketEditProgress.DONE, edit.notified);
                    q.poll();
                } else if (++edit.notifyTicks % 5 == 0) {
                    edit.report(PacketEditProgress.UPDATING, edit.notified);
                }
            }
        }
    }

    static long sectionKey(int[] op) {
        // Chunk coordinates inside the world border fit in 22 bits each.
        return ((long) (op[0] >> 4) << 26) | (((op[2] >> 4) & 0x3fffffL) << 4) | (op[1] >> 4);
    }

    static int drainNotifications(Map<Long, Deque<int[]>> sections, java.util.function.Consumer<int[]> notify) {
        int sent = 0;
        var it = sections.values().iterator();
        while (it.hasNext() && sent < NOTIFY_BUDGET) {
            var ops = it.next();
            if (sent != 0 && ops.size() > NOTIFY_BUDGET - sent) break;
            while (!ops.isEmpty() && sent < NOTIFY_BUDGET) {
                notify.accept(ops.removeFirst());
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
        reject(player, txId, supportsProgress, TileSnapshots.forPlayer(player).failurePosition());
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
        if (clearStructures(world, ops, batch.sources)) {
            for (int i = 0; i < ops.size(); i++) {
                last = i;
                if (!write(world, tiles, ops.get(i), before[i][3], false, batch)) break;
                if (i == ops.size() - 1) {
                    batch.neighbors.finish(world);
                    return true;
                }
            }
            if (ops.isEmpty()) return true;
        }
        // A single break can have changed source rows beyond the cursor as well.
        if (last >= 0) clearStructures(world, ops.subList(0, last + 1), batch.destinations);
        for (int i = ops.size() - 1; i >= 0; i--) {
            int[] old = before[i];
            if (i <= last
                    || (batch.sources.linked() && batch.sources.contains(Vec3DInt.from(old[0], old[1], old[2])))) {
                write(world, tiles, old, ops.get(i)[3], false, batch);
            }
        }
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

    private static boolean write(
            World world, TileSnapshots tiles, int[] op, int priorId, boolean fast, TileSnapshots.Batch batch) {
        try {
            Vec3DInt pos = Vec3DInt.from(op[0], op[1], op[2]);
            Block block = Block.getBlockById(op[3]);
            batch.neighbors.record(pos, Block.getBlockById(priorId), block);
            if (fast) EditHistory.applyBlockFast(world, pos, block, op[4]);
            else EditHistory.applyBlock(world, pos, block, op[4]);
            if (op.length > 5 && op[3] != 0) tiles.restore(world, op, batch);
            if (!fast) world.markBlockForUpdate(op[0], op[1], op[2]);
            return true;
        } catch (RuntimeException e) {
            Dimensium.logger.error("Edit failed at {}, {}, {} for block {}", op[0], op[1], op[2], op[3], e);
            return false;
        }
    }

    private static boolean applyNext(PendingEdit edit) {
        if (edit.cursor == 0 && edit.linkedCount > 0) {
            List<int[]> linked = edit.ops.subList(0, edit.linkedCount);
            if (!applyImmediately(edit.world, edit.tiles, linked, edit.before, edit.batch)) {
                edit.cancelRequested = true;
                stopAtCursor(edit);
                return false;
            }
            for (int[] row : linked) edit.affectedChunks.add(WorldUtils.packChunkKey(row[0] >> 4, row[2] >> 4));
            edit.cursor = edit.linkedCount;
            return true;
        }
        int[] op = edit.ops.get(edit.cursor);
        edit.affectedChunks.add(WorldUtils.packChunkKey(op[0] >> 4, op[2] >> 4));
        if (!write(edit.world, edit.tiles, op, edit.before[edit.cursor][3], true, edit.batch)) {
            // Previous ticks may already be visible. Retain the completed prefix in history.
            write(edit.world, edit.tiles, edit.before[edit.cursor], op[3], false, edit.batch);
            edit.cancelRequested = true;
            stopAtCursor(edit);
            return false;
        }
        edit.cursor++;
        return true;
    }
}

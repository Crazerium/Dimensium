/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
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
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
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
    // Keep markBlockForUpdate calls per chunk per tick below PlayerManager's S21 threshold (64).
    // Above 64 the manager sends S21PacketChunkData (full chunk resend) instead of S22
    // (multi-block-change), which forces the client to rebuild all 16 section renderers.
    private static final int NOTIFY_PER_CHUNK_PER_TICK = 60;

    private static final Map<UUID, Queue<PendingEdit>> queues = new HashMap<>();

    private static final class PendingEdit {

        final World world;
        final EntityPlayerMP player;
        final int txId;
        final String action;
        // null for client-originated ops (client holds after-state via pendingAfterOps)
        final int[][] after;
        List<int[]> ops;
        final boolean report;
        boolean cancelRequested;
        int notified, notifyTicks;

        void report(int phase, int completed) {
            if (report)
                PacketHandler.CHANNEL.sendTo(new PacketEditProgress(txId, phase, completed, ops.size()), player);
        }

        boolean capturedBefore = false;
        int cursor = 0;
        // Chunk columns touched during drain; populated lazily via WorldUtils.packChunkKey.
        final Set<Long> affectedChunks = new HashSet<>();
        // Ops grouped by chunk key for throttled notification phase (populated when drain completes).
        // null = notify phase not started yet.
        Map<Long, Deque<int[]>> pendingNotify = null;

        PendingEdit(
                World world,
                EntityPlayerMP player,
                int txId,
                String action,
                List<int[]> ops,
                boolean supportsProgress) {
            this.world = world;
            this.player = player;
            this.txId = txId;
            this.action = action;
            this.after = null;
            this.ops = ops;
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
        queues.computeIfAbsent(playerId, k -> new LinkedList<>())
                .add(new PendingEdit(world, player, txId, action, ops, supportsProgress));
    }

    /** Stop only the sender's active transaction and only while there are still blocks left to write. */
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
            if (!edit.capturedBefore) captureAndSend(edit);
            stopAtCursor(edit);
            while (edit.cursor < edit.ops.size()) {
                applyOpFast(edit.world, edit.ops.get(edit.cursor), edit.affectedChunks);
                edit.cursor++;
            }
            // Synchronous finalize: sky light + notifications all at once (undo/redo path, player-triggered).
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
        for (Queue<PendingEdit> q : queues.values()) {
            PendingEdit edit = q.peek();
            if (edit == null) continue;

            // Phase 0: capture before-state and send history packet.
            if (!edit.capturedBefore) {
                PerfTrace.begin("[SERVER] captureAndSend ops=" + edit.ops.size());
                PerfTrace.push("captureBeforeState");
                captureAndSend(edit);
                PerfTrace.pop();
                PerfTrace.end(0);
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
                int applied = 0;
                PerfTrace.push("applyBlocks");
                while (edit.cursor < edit.ops.size() && applied < BLOCKS_PER_TICK) {
                    applyOpFast(edit.world, edit.ops.get(edit.cursor), edit.affectedChunks);
                    edit.cursor++;
                    applied++;
                }
                PerfTrace.pop();
                if (edit.cursor < edit.ops.size()
                        && (edit.cursor == BLOCKS_PER_TICK || edit.cursor % (5 * BLOCKS_PER_TICK) == 0)) {
                    edit.report(PacketEditProgress.WRITING, edit.cursor);
                }
                // When drain completes, do skylight + light recalc in the same tick
                // (cheap), then build pendingNotify for the throttled notify phase.
                if (edit.cursor >= edit.ops.size()) {
                    PerfTrace.push("skylightAndLightRecalc chunks=" + edit.affectedChunks.size());
                    EditHistory.skylightAndLightRecalc(edit.world, edit.affectedChunks, edit.ops);
                    PerfTrace.pop();
                    PerfTrace.push("buildPendingNotify ops=" + edit.ops.size());
                    edit.report(PacketEditProgress.UPDATING, 0);
                    edit.pendingNotify = new HashMap<>();
                    for (int[] op : edit.ops) {
                        long ck = WorldUtils.packChunkKey(op[0] >> 4, op[2] >> 4);
                        edit.pendingNotify
                                .computeIfAbsent(ck, k -> new ArrayDeque<>())
                                .add(op);
                    }
                    PerfTrace.pop();
                }
                PerfTrace.end(10);
                continue;
            }

            // Phase 2: drip-feed markBlockForUpdate at NOTIFY_PER_CHUNK_PER_TICK per chunk.
            // Staying below PlayerManager's threshold of 64 keeps it sending S22PacketMultiBlockChange
            // (lightweight) instead of S21PacketChunkData (full chunk resend + client rebuild of
            // all 16 section renderers).
            if (edit.pendingNotify != null && !edit.pendingNotify.isEmpty()) {
                PerfTrace.begin("[SERVER] notifyBlocks chunks=" + edit.pendingNotify.size());
                PerfTrace.push("markBlockForUpdate");
                Iterator<Map.Entry<Long, Deque<int[]>>> it =
                        edit.pendingNotify.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<Long, Deque<int[]>> entry = it.next();
                    Deque<int[]> ops = entry.getValue();
                    int sent = 0;
                    while (!ops.isEmpty() && sent < NOTIFY_PER_CHUNK_PER_TICK) {
                        int[] op = ops.poll();
                        edit.world.markBlockForUpdate(op[0], op[1], op[2]);
                        sent++;
                        edit.notified++;
                    }
                    if (ops.isEmpty()) it.remove();
                }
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

    private static void captureAndSend(PendingEdit edit) {
        int[][] before = new int[edit.ops.size()][5];
        for (int i = 0; i < edit.ops.size(); i++) {
            int[] op = edit.ops.get(i);
            Vec3DInt pos = Vec3DInt.from(op[0], op[1], op[2]);
            before[i] = new int[] {
                op[0],
                op[1],
                op[2],
                Block.getIdFromBlock(WorldUtils.getBlock(edit.world, pos)),
                EditHistory.getEffectiveMeta(edit.world, pos)
            };
        }
        PacketHistoryEntry.sendChunked(edit.player, edit.txId, edit.action, before, edit.after);
        edit.capturedBefore = true;
        edit.report(PacketEditProgress.WRITING, 0);
    }

    private static void applyOpFast(World world, int[] op, Set<Long> affectedChunks) {
        affectedChunks.add(WorldUtils.packChunkKey(op[0] >> 4, op[2] >> 4));
        EditHistory.applyBlockFast(world, Vec3DInt.from(op[0], op[1], op[2]), Block.getBlockById(op[3]), op[4]);
    }
}

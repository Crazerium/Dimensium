/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.network.PacketBlockList;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

@SideOnly(Side.CLIENT)
public class BlockSender {

    private static final int CHUNK_SIZE = 1500;
    private static final AtomicInteger TRANSACTION_ID_GEN = new AtomicInteger(1);

    // Background jobs retain the connection they were submitted for. Swapping the entire
    // queue on disconnect prevents a late chunk from a previous world reaching a new server.
    private static volatile Session session = new Session();

    static final class Session {

        final Map<Integer, List<int[]>> pendingAfterOps = new ConcurrentHashMap<>();
        final ConcurrentLinkedQueue<PacketBlockList> packets = new ConcurrentLinkedQueue<>();

        void stageChunks(List<int[]> ops, String action, int txId, boolean skipHistory) {
            if (ops.isEmpty()) return;
            if (!skipHistory) pendingAfterOps.put(txId, ops);
            for (int start = 0; start < ops.size(); start += CHUNK_SIZE) {
                int end = Math.min(start + CHUNK_SIZE, ops.size());
                packets.add(new PacketBlockList(
                        new ArrayList<>(ops.subList(start, end)), action, txId, end == ops.size(), skipHistory));
            }
        }
    }

    public static void reset() {
        session = new Session();
    }

    public static List<int[]> takeAfterOps(int txId) {
        return session.pendingAfterOps.remove(txId);
    }

    // Background thread builds and stages PacketBlockList objects.
    // Main thread drains and sends them each client tick (see flushSendQueue()).
    // This keeps sendToServer on the game thread (safe for MC's loopback connection)
    // while moving all allocation and encoding off the render thread.
    private static final ExecutorService SEND_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dimensium-build");
        t.setDaemon(true);
        return t;
    });

    /**
     * Called from TickHandler.onClientTick — drains staged packets on the game thread.
     */
    public static void flushSendQueue() {
        PacketBlockList packet;
        while ((packet = session.packets.poll()) != null) {
            PacketHandler.CHANNEL.sendToServer(packet);
        }
    }

    public static void sendChunked(final List<int[]> ops, final String action) {
        long t0 = System.nanoTime();
        List<Vec3DInt> coords = new ArrayList<>(ops.size());
        for (int[] op : ops) coords.add(Vec3DInt.from(op[0], op[1], op[2]));
        List<Vec3DInt> filteredCoords = ToolMaskRegistry.INSTANCE.filter(coords);
        long filterMs = (System.nanoTime() - t0) / 1_000_000;
        if (filterMs > 5)
            Dimensium.logger.info(
                    "[DIMTIMER] BlockSender filter={}ms in={} out={}", filterMs, ops.size(), filteredCoords.size());
        if (filteredCoords.isEmpty()) return;
        // Rebuild filtered ops list preserving block data
        if (filteredCoords.size() == ops.size()) {
            sendChunkedUnmasked(ops, action);
        } else {
            Set<Long> keep = new HashSet<>(filteredCoords.size());
            for (Vec3DInt c : filteredCoords) keep.add(ChangeProposal.packKey(c));
            List<int[]> filtered = new ArrayList<>(filteredCoords.size());
            for (int[] op : ops)
                if (keep.contains(ChangeProposal.packKey(Vec3DInt.from(op[0], op[1], op[2])))) filtered.add(op);
            sendChunkedUnmasked(filtered, action);
        }
    }

    /**
     * Lazy variant: supplier builds the ops list on the background thread so large
     * allocations (clipboardToPlacements, selectionToAirOps) don't block the render thread.
     * Callers must snapshot any mutable state as finals before calling.
     */
    public static void sendChunkedLazy(final Supplier<List<int[]>> opsBuilder, final String action) {
        final int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        SEND_EXECUTOR.submit(() -> {
            if (target == session) target.stageChunks(opsBuilder.get(), action, txId, false);
        });
    }

    /**
     * Sends blocks without applying the active toolmask filter — used for paste operations
     * where the user explicitly placed content and masking would silently discard blocks.
     */
    public static void sendChunkedUnmasked(final List<int[]> ops, final String action) {
        if (ops.isEmpty()) return;
        sendChunkedLazy(() -> ops, action);
    }

    /**
     * Sends blocks to server for undo/redo replay — no history entry is created.
     */
    public static void sendChunkedSkipHistory(final List<int[]> ops) {
        if (ops.isEmpty()) return;
        final int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        SEND_EXECUTOR.submit(() -> target.stageChunks(ops, "", txId, true));
    }
}

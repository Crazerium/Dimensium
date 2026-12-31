/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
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

    // Keep insertion order inside each section, including duplicate positions and guarded rows.
    // The server splits dense runs at individual tiles. Partial undo uses this same order.
    static List<int[]> forcePlainEdits(List<int[]> ops) {
        if (ops.stream().anyMatch(SourceGuard::guarded)) return ops;
        var result = new ArrayList<int[]>(ops.size());
        for (var row : ops) {
            if (row.length != 5 || row[4] < 0 || row[4] > 15 || row[3] == 0 && row[4] != 0) result.add(row);
            else
                result.add(new int[] {
                    row[0],
                    row[1],
                    row[2],
                    row[3],
                    row[4],
                    0,
                    row[3] == 0 ? TileSnapshots.FORCE_ERASE : TileSnapshots.FORCE_REPLACE
                });
        }
        return result;
    }

    static List<int[]> sectionOrder(List<int[]> ops) {
        if (ops.size() <= 2000) return ops;
        var sections = new java.util.LinkedHashMap<Long, List<int[]>>();
        for (var op : ops)
            sections.computeIfAbsent(ServerEditQueue.sectionKey(op), key -> new ArrayList<>())
                    .add(op);
        if (sections.size() == 1) return ops;
        var sorted = new ArrayList<int[]>(ops.size());
        for (var section : sections.values()) sorted.addAll(section);
        return sorted;
    }

    static final class Session {

        final Map<Integer, java.util.function.BiConsumer<Integer, List<int[]>>> onApplied = new ConcurrentHashMap<>();
        final Map<Integer, List<int[]>> awaitingCompletion = new ConcurrentHashMap<>();
        final Map<Integer, java.util.function.Consumer<Boolean>> placements = new ConcurrentHashMap<>();
        final Map<Integer, Runnable> replayed = new ConcurrentHashMap<>();
        final Map<Integer, List<int[]>> pendingAfterOps = new ConcurrentHashMap<>();
        // History only keeps placements. Retain the guarded source rows until preflight
        // finishes so a missing source reference can be verified as well.
        final Map<Integer, List<int[]>> pendingSources = new ConcurrentHashMap<>();
        final ConcurrentLinkedQueue<PacketBlockList> packets = new ConcurrentLinkedQueue<>();

        boolean references(int txId, int handle, Vec3DInt at) {
            var rows = pendingAfterOps.get(txId);
            if (at == null || handle <= 0 || rows == null) return false;
            for (int[] row : rows) {
                if (row.length >= 6
                        && row[5] == handle
                        && atPosition(row, at)
                        && (row.length == 6 || !TileMaterial.generated(row[6]))) return true;
            }
            var sources = pendingSources.get(txId);
            if (sources != null) {
                for (int[] source : sources)
                    if (atPosition(source, at) && SourceGuard.sourceTile(source) == handle) return true;
            }
            return false;
        }

        private static boolean atPosition(int[] row, Vec3DInt at) {
            return row[0] == at.x() && row[1] == at.y() && row[2] == at.z();
        }

        List<int[]> finishPreflight(int txId) {
            pendingSources.remove(txId);
            return pendingAfterOps.remove(txId);
        }

        void stageChunks(List<int[]> ops, String action, int txId, boolean skipHistory) {
            if (ops.isEmpty()) return;
            if (!skipHistory) {
                if (DimensiumConfig.forceErase) ops = forcePlainEdits(ops);
                ops = sectionOrder(ops);
                if (ops.stream().anyMatch(SourceGuard::guarded)) {
                    var placements = new ArrayList<int[]>(ops.size());
                    var sources = new ArrayList<int[]>();
                    for (int[] op : ops) {
                        if (SourceGuard.sourceTile(op) > 0) sources.add(op);
                        placements.add(SourceGuard.placement(op));
                    }
                    if (!sources.isEmpty()) pendingSources.put(txId, sources);
                    pendingAfterOps.put(txId, placements);
                } else pendingAfterOps.put(txId, ops);
            }
            for (int start = 0; start < ops.size(); ) {
                int end = Math.min(start + CHUNK_SIZE, ops.size());
                // Include the optional 32-bit orientation and leave room for the action label.
                int bytes = 0;
                for (int i = start; i < end; i++) {
                    var row = ops.get(i);
                    bytes += row.length == 10
                            ? 35
                            : row.length == 9
                                    ? 31
                                    : row.length == 8
                                            ? 30
                                            : row.length < 6
                                                    ? 18
                                                    : row.length > 6 && TileTransform.detailed(row[6]) ? 26 : 22;
                    if (bytes > 30800) {
                        end = i;
                        break;
                    }
                }
                var packet = new PacketBlockList(
                        new ArrayList<>(ops.subList(start, end)), action, txId, end == ops.size(), skipHistory);
                packet.placement = placements.containsKey(txId);
                packets.add(packet);
                start = end;
            }
        }
    }

    public static void reset() {
        session = new Session();
    }

    public static List<int[]> takeAfterOps(int txId) {
        List<int[]> ops = session.finishPreflight(txId);
        if (ops != null && (session.onApplied.containsKey(txId) || session.placements.containsKey(txId)))
            session.awaitingCompletion.put(txId, ops);
        return ops;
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

    public static boolean sendFiltered(
            List<int[]> ops,
            boolean keep,
            String action,
            java.util.function.BiConsumer<Integer, List<int[]>> onApplied) {
        return RemoteSelection.filterDestinations(ops, keep, filtered -> {
            if (filtered.isEmpty()) StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
            else sendChunkedLazy(() -> filtered, action, onApplied);
        });
    }

    public static void sendChunked(final List<int[]> ops, final String action) {
        sendChunked(ops, action, null);
    }

    public static void sendChunked(
            final List<int[]> ops, final String action, java.util.function.BiConsumer<Integer, List<int[]>> onApplied) {
        queueChunked(ops, action, onApplied);
    }

    /** A chained operation can advance only after the server accepts all unmasked rows. */
    public static boolean submitOperator(List<int[]> ops, String action, Runnable after) {
        return !ops.isEmpty() && queueChunked(ops, action, after == null ? null : (tx, rows) -> after.run());
    }

    private static boolean queueChunked(
            List<int[]> ops, String action, java.util.function.BiConsumer<Integer, List<int[]>> onApplied) {
        long t0 = System.nanoTime();
        List<Vec3DInt> coords = new ArrayList<>(ops.size());
        for (int[] op : ops) coords.add(Vec3DInt.from(op[0], op[1], op[2]));
        List<Vec3DInt> filteredCoords = ToolMaskRegistry.INSTANCE.filter(coords);
        long filterMs = (System.nanoTime() - t0) / 1_000_000;
        if (filterMs > 5)
            Dimensium.logger.info(
                    "[DIMTIMER] BlockSender filter={}ms in={} out={}", filterMs, ops.size(), filteredCoords.size());
        if (filteredCoords.isEmpty()) return false;
        // Rebuild filtered ops list preserving block data
        if (filteredCoords.size() == ops.size()) {
            sendChunkedLazy(() -> ops, action, onApplied);
        } else {
            Set<Long> keep = new HashSet<>(filteredCoords.size());
            for (Vec3DInt c : filteredCoords) keep.add(ChangeProposal.packKey(c));
            List<int[]> filtered = new ArrayList<>(filteredCoords.size());
            for (int[] op : ops)
                if (keep.contains(ChangeProposal.packKey(Vec3DInt.from(op[0], op[1], op[2])))) filtered.add(op);
            sendChunkedLazy(() -> filtered, action, onApplied);
        }
        return true;
    }

    /**
     * Lazy variant: supplier builds the ops list on the background thread so large
     * allocations (clipboardToPlacements, selectionToAirOps) don't block the render thread.
     * Callers must snapshot any mutable state as finals before calling.
     */
    public static void sendChunkedLazy(final Supplier<List<int[]>> opsBuilder, final String action) {
        sendChunkedLazy(opsBuilder, action, null);
    }

    public static void sendChunkedLazy(
            final Supplier<List<int[]>> opsBuilder,
            final String action,
            java.util.function.BiConsumer<Integer, List<int[]>> onApplied) {
        final int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        SEND_EXECUTOR.submit(() -> {
            if (target != session) return;
            List<int[]> ops = opsBuilder.get();
            if (ops.isEmpty()) return;
            if (onApplied != null) target.onApplied.put(txId, onApplied);
            target.stageChunks(ops, action, txId, false);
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
    public static java.util.function.BiConsumer<Integer, List<int[]>> selectAfter(boolean add) {
        SelectionState sel = SelectionState.INSTANCE;
        long version = sel.renderVersion;
        return (tx, ops) -> {
            if (sel.renderVersion != version) return;
            Set<Long> keys = new HashSet<>();
            for (int[] op : ops) if (op[3] != 0) keys.add(SelectionState.pack(Vec3DInt.from(op[0], op[1], op[2])));
            if (!keys.isEmpty()) sel.applyOp(keys, add ? BooleanOp.ADD : BooleanOp.REPLACE);
        };
    }

    /** Report success only after the server has applied every row of a Move or Paste. */
    public static void sendPathPlacement(
            List<int[]> ops, String action, java.util.function.BiConsumer<Integer, Boolean> finished) {
        int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        target.placements.put(txId, success -> {
            finished.accept(txId, success);
        });
        SEND_EXECUTOR.submit(() -> target.stageChunks(ops, action, txId, false));
    }

    public static void sendPlacement(List<int[]> ops, String action, java.util.function.Consumer<Boolean> finished) {
        sendPlacement(ops, action, (tx, ok) -> finished.accept(ok));
    }

    public static void sendPlacement(
            List<int[]> ops, String action, java.util.function.BiConsumer<Integer, Boolean> finished) {
        int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        target.placements.put(txId, ok -> finished.accept(txId, ok));
        SEND_EXECUTOR.submit(() -> target.stageChunks(ops, action, txId, false));
    }

    public static void applied(int txId, int count) {
        var callback = session.onApplied.remove(txId);
        var ops = session.awaitingCompletion.remove(txId);
        var placement = session.placements.remove(txId);
        if (placement != null) placement.accept(ops != null && count == ops.size());
        else if (callback != null && ops != null && count == ops.size()) callback.accept(txId, ops);
    }

    public static boolean references(int txId, int handle, Vec3DInt at) {
        return session.references(txId, handle, at);
    }

    public static void complete(int txId, boolean accepted) {
        applied(txId, 0);
        session.finishPreflight(txId);
        Runnable callback = session.replayed.remove(txId);
        if (accepted && callback != null) callback.run();
    }

    /** Operations awaiting their server-side history snapshot. */
    public static int pendingCount() {
        int total = 0;
        for (var ops : session.pendingAfterOps.values()) total += ops.size();
        return total;
    }

    public static boolean replayPending() {
        return !session.replayed.isEmpty();
    }

    public static void sendChunkedSkipHistory(final List<int[]> ops, Runnable onSuccess) {
        if (ops.isEmpty()) return;
        final int txId = TRANSACTION_ID_GEN.incrementAndGet();
        Session target = session;
        target.replayed.put(txId, onSuccess);
        SEND_EXECUTOR.submit(() -> target.stageChunks(ops, "", txId, true));
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import github.thehighcruw.dimensium.editor.history.TerrainQueue;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.shared.util.PerfTrace;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

/** Arbitrary list of (x, y, z, blockId, meta) placements executed server-side. */
public class PacketBlockList implements IPacket {

    public List<int[]> blocks; // each int[5]: {x, y, z, blockId, meta}
    public String action = "Edit";
    public int transactionId = 0;
    public boolean isFinalChunk = true;
    public boolean skipHistory = false;
    private boolean supportsProgress = true;
    public boolean placement;

    // ── Server-side transaction accumulator ───────────────────────────────────
    // Keyed by player UUID → (transactionId → accumulated ops/action/skipHistory).
    private static final Map<UUID, Map<Integer, List<int[]>>> pendingOps = new HashMap<>();
    private static final Map<UUID, Map<Integer, String>> pendingActions = new HashMap<>();
    private static final Map<UUID, Map<Integer, Boolean>> pendingSkip = new HashMap<>();

    /** Called on player logout to prevent memory leaks from incomplete transactions. */
    public static void clearPending(UUID playerId) {
        pendingOps.remove(playerId);
        pendingActions.remove(playerId);
        pendingSkip.remove(playerId);
    }

    // ── Constructors ──────────────────────────────────────────────────────────

    public PacketBlockList() {
        blocks = new ArrayList<>();
    }

    public PacketBlockList(List<int[]> blocks, String action, int transactionId, boolean isFinalChunk) {
        this.blocks = blocks;
        this.action = action;
        this.transactionId = transactionId;
        this.isFinalChunk = isFinalChunk;
    }

    public PacketBlockList(
            List<int[]> blocks, String action, int transactionId, boolean isFinalChunk, boolean skipHistory) {
        this(blocks, action, transactionId, isFinalChunk);
        this.skipHistory = skipHistory;
    }

    // ── Wire format ───────────────────────────────────────────────────────────

    @Override
    public void encode(PacketBuffer buf) throws IOException {
        PacketUtils.writeString(buf, action);
        buf.writeInt(transactionId);
        buf.writeBoolean(isFinalChunk);
        buf.writeBoolean(skipHistory);
        encodeBlocks(buf, blocks);
        // Only report progress to clients advertising support on the final chunk.
        if (isFinalChunk) {
            buf.writeBoolean(supportsProgress);
            if (placement) buf.writeBoolean(true);
        }
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        action = PacketUtils.readString(buf);
        transactionId = buf.readInt();
        isFinalChunk = buf.readBoolean();
        skipHistory = buf.readBoolean();
        blocks = decodeBlocks(buf);
        supportsProgress = buf.isReadable() && buf.readBoolean();
        placement = isFinalChunk && supportsProgress && buf.isReadable() && buf.readBoolean();
    }

    static void encodeBlocks(PacketBuffer buf, List<int[]> blocks) throws IOException {
        buf.writeInt(blocks.size());
        for (int[] b : blocks) {
            buf.writeInt(b[0]);
            buf.writeInt(b[1]);
            buf.writeInt(b[2]);
            // Negative wire IDs flag an additional server-side snapshot handle.
            // The upper byte of an extended record carries its signed axis permutation.
            boolean wide = b.length > 6 && TileTransform.detailed(b[6]);
            int extended = b.length > 6
                    ? ((b.length == 10 ? 124 : b.length == 9 ? 126 : b.length == 8 ? 125 : wide ? 127 : b[6]) << 24)
                            | b[3]
                    : b[3];
            buf.writeInt(b.length > 5 ? ~extended : b[3]);
            buf.writeShort(b[4]);
            if (b.length > 5) buf.writeInt(b[5]);
            if (b.length == 10) buf.writeInt(b[6]).writeInt(b[7]).writeInt(b[8]).writeByte(b[9]);
            else if (b.length == 9) buf.writeInt(b[6]).writeInt(b[7]).writeByte(b[8]);
            else if (b.length == 8) buf.writeInt(b[6]).writeInt(b[7]);
            else if (wide) buf.writeInt(b[6]);
        }
    }

    static List<int[]> decodeBlocks(PacketBuffer buf) throws IOException {
        int count = buf.readInt();
        if (count < 0 || count > buf.readableBytes() / 18) throw new IOException("Invalid block count");
        List<int[]> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int x = buf.readInt(),
                    y = buf.readInt(),
                    z = buf.readInt(),
                    id = buf.readInt(),
                    meta = buf.readUnsignedShort();
            if (id >= 0) list.add(new int[] {x, y, z, id, meta});
            else {
                int code = (~id) >>> 24;
                int block = (~id) & 0xffffff;
                int handle = buf.readInt();
                if (code == 124 || code == 125) {
                    if (buf.readableBytes() < 8) throw new IOException("Missing stamp group");
                    int transform = buf.readInt(), group = buf.readInt();
                    if (group <= 0
                            || handle <= 0
                            || transform < 0
                            || transform >= 48 && !TileTransform.detailed(transform))
                        throw new IOException("Invalid stamp group");
                    if (code == 124) {
                        if (buf.readableBytes() < 5) throw new IOException("Missing mirrored source guard");
                        int expected = buf.readInt(), tile = buf.readUnsignedByte();
                        if (tile > 1 || tile == 1 && expected <= 0)
                            throw new IOException("Invalid mirrored source guard");
                        list.add(new int[] {x, y, z, block, meta, handle, transform, group, expected, tile});
                    } else list.add(new int[] {x, y, z, block, meta, handle, transform, group});
                    continue;
                }
                if (code == 126) {
                    if (buf.readableBytes() < 9) throw new IOException("Missing source guard");
                    int transform = buf.readInt(), expected = buf.readInt(), flags = buf.readUnsignedByte();
                    if (flags > 15 || (flags & 7) < 5 || (flags >= 8 && expected <= 0))
                        throw new IOException("Invalid source guard");
                    list.add(new int[] {x, y, z, block, meta, handle, transform, expected, flags});
                    continue;
                }
                if (code == 127) {
                    if (buf.readableBytes() < 4 || !TileTransform.detailed(code = buf.readInt()))
                        throw new IOException("Invalid tile orientation");
                }
                list.add(
                        code == 0
                                ? new int[] {x, y, z, block, meta, handle}
                                : new int[] {x, y, z, block, meta, handle, code});
            }
        }
        return list;
    }

    // ── Server execution ──────────────────────────────────────────────────────

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (!handler.playerEntity.capabilities.isCreativeMode) {
            Dimensium.logger.warn(
                    "[Dimensium] Rejected PacketBlockList from non-creative player {}",
                    handler.playerEntity.getCommandSenderName());
            return null;
        }

        UUID pid = handler.playerEntity.getUniqueID();

        if (!isFinalChunk) {
            pendingOps
                    .computeIfAbsent(pid, k -> new HashMap<>())
                    .computeIfAbsent(transactionId, k -> new ArrayList<>())
                    .addAll(blocks);
            pendingActions.computeIfAbsent(pid, k -> new HashMap<>()).putIfAbsent(transactionId, action);
            pendingSkip.computeIfAbsent(pid, k -> new HashMap<>()).putIfAbsent(transactionId, skipHistory);
            return null;
        }

        // Final chunk: merge all accumulated chunks, then apply/record as one operation.
        Map<Integer, List<int[]>> playerOps = pendingOps.getOrDefault(pid, Collections.emptyMap());
        Map<Integer, String> playerActions = pendingActions.getOrDefault(pid, Collections.emptyMap());
        Map<Integer, Boolean> playerSkip = pendingSkip.getOrDefault(pid, Collections.emptyMap());

        List<int[]> accumulated = playerOps.remove(transactionId);
        String fullAction = playerActions.remove(transactionId);
        Boolean shouldSkip = playerSkip.remove(transactionId);

        if (accumulated == null) accumulated = new ArrayList<>(blocks.size());
        if (fullAction == null) fullAction = action;
        if (shouldSkip == null) shouldSkip = skipHistory;
        accumulated.addAll(blocks);

        if (TerrainQueue.busy(pid)) {
            ServerEditQueue.reject(handler.playerEntity, transactionId, supportsProgress);
            return null;
        }
        if (shouldSkip) {
            // Flush any still-draining edit before applying undo/redo so the
            // before-state isn't overwritten by ops that haven't landed yet.
            PerfTrace.begin("[SERVER] PacketBlockList skipHistory ops=" + accumulated.size());
            PerfTrace.push("drainPlayer");
            ServerEditQueue.drainPlayer(pid);
            PerfTrace.pop();
            PerfTrace.push("applyBlocks");
            if (!ServerEditQueue.replay(handler.playerEntity, accumulated))
                ServerEditQueue.rejectInvalidData(handler.playerEntity, transactionId, supportsProgress);
            else if (supportsProgress)
                PacketHandler.CHANNEL.sendTo(
                        new PacketEditProgress(transactionId, PacketEditProgress.REPLAYED, 0, 0), handler.playerEntity);
        } else {
            // Enqueue for deferred processing — no world access here so executeServer()
            // returns immediately without stalling the main thread.
            PerfTrace.begin("[SERVER] PacketBlockList enqueue ops=" + accumulated.size());
            PerfTrace.push("enqueue");
            ServerEditQueue.enqueue(
                    pid,
                    handler.playerEntity.worldObj,
                    handler.playerEntity,
                    transactionId,
                    fullAction,
                    accumulated,
                    supportsProgress,
                    placement);
        }
        PerfTrace.pop();
        PerfTrace.end(0);
        return null;
    }
}

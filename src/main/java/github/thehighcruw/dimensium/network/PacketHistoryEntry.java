/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.shared.BlockSender;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

/**
 * Server → client. Carries one history entry (before + after block states).
 * Large entries are chunked; the client reassembles via txId.
 *
 * For ops that originated from the client (sendChunked), the after-state is
 * already buffered in BlockSender and is not sent over the wire.
 * For server-originated ops (e.g. PacketShapePlacement), after-state is included.
 */
public class PacketHistoryEntry implements IPacket {

    private static final int CHUNK_SIZE = 680; // two sets of extended rows fit below 32 KiB

    // ── Fields (per packet) ───────────────────────────────────────────────────

    private int txId;
    private boolean isFinalChunk;
    private boolean includesAfter; // true when server sends after-state explicitly
    private boolean reordered;
    private String action = "";
    private List<int[]> beforeChunk = new ArrayList<>(); // {x,y,z,id,meta}
    private List<int[]> afterChunk = new ArrayList<>(); // {x,y,z,id,meta} — only when includesAfter

    public PacketHistoryEntry() {}

    private PacketHistoryEntry(
            int txId,
            boolean isFinalChunk,
            boolean includesAfter,
            String action,
            List<int[]> before,
            List<int[]> after) {
        this.txId = txId;
        this.isFinalChunk = isFinalChunk;
        this.includesAfter = includesAfter;
        this.action = action;
        this.beforeChunk = before;
        this.afterChunk = after;
    }

    /**
     * Used by server-originated ops (PacketShapePlacement): after-state is unknown
     * to the client, so it must be included.
     */
    public static void sendChunked(EntityPlayerMP player, int txId, String action, int[][] before, int[][] after) {
        send(player, txId, action, before, after, false);
    }

    /** Large edits with linked structures may be reordered to make cancellation safe. */
    public static void sendReordered(EntityPlayerMP player, int txId, String action, int[][] before, int[][] after) {
        send(player, txId, action, before, after, true);
    }

    private static void send(
            EntityPlayerMP player, int txId, String action, int[][] before, int[][] after, boolean reordered) {
        boolean hasAfter = (after != null && after.length > 0);
        int total = before.length;
        for (int start = 0; start < total; start += CHUNK_SIZE) {
            int end = Math.min(start + CHUNK_SIZE, total);
            boolean fin = (end == total);

            List<int[]> bChunk = new ArrayList<>(end - start);
            for (int i = start; i < end; i++) bChunk.add(before[i]);

            List<int[]> aChunk = new ArrayList<>();
            if (hasAfter) {
                int aEnd = Math.min(start + CHUNK_SIZE, after.length);
                for (int i = start; i < aEnd; i++) aChunk.add(after[i]);
            }

            PacketHistoryEntry packet = new PacketHistoryEntry(txId, fin, hasAfter, action, bChunk, aChunk);
            packet.reordered = reordered;
            PacketHandler.CHANNEL.sendTo(packet, player);
        }
    }

    // ── Wire format ───────────────────────────────────────────────────────────

    @Override
    public void encode(PacketBuffer buf) throws IOException {
        buf.writeInt(txId);
        buf.writeBoolean(isFinalChunk);
        buf.writeByte(reordered ? 2 : includesAfter ? 1 : 0);
        PacketUtils.writeString(buf, action);
        PacketBlockList.encodeBlocks(buf, beforeChunk);
        if (includesAfter) PacketBlockList.encodeBlocks(buf, afterChunk);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        txId = buf.readInt();
        isFinalChunk = buf.readBoolean();
        int mode = buf.readUnsignedByte();
        includesAfter = mode != 0;
        reordered = mode == 2;
        action = PacketUtils.readString(buf);
        beforeChunk = PacketBlockList.decodeBlocks(buf);
        afterChunk = includesAfter ? PacketBlockList.decodeBlocks(buf) : new ArrayList<>();
    }

    // ── Client execution ──────────────────────────────────────────────────────

    private static final Map<Integer, List<int[]>> pendingBefore = new HashMap<>();
    private static final Map<Integer, List<int[]>> pendingAfter = new HashMap<>();
    private static final Map<Integer, String> pendingAction = new HashMap<>();

    @SideOnly(Side.CLIENT)
    public static void clearPending() {
        pendingBefore.clear();
        pendingAfter.clear();
        pendingAction.clear();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IPacket executeClient(NetHandlerPlayClient handler) {
        pendingBefore.computeIfAbsent(txId, k -> new ArrayList<>()).addAll(beforeChunk);
        pendingAction.putIfAbsent(txId, action);
        if (includesAfter) {
            pendingAfter.computeIfAbsent(txId, k -> new ArrayList<>()).addAll(afterChunk);
        }

        if (!isFinalChunk) return null;

        List<int[]> allBefore = pendingBefore.remove(txId);
        String act = pendingAction.remove(txId);
        if (allBefore == null) return null;

        // After-state: prefer explicitly sent (server-originated); fall back to client buffer.
        List<int[]> allAfter = pendingAfter.remove(txId);
        if (reordered) BlockSender.takeAfterOps(txId);
        else if (allAfter == null) allAfter = BlockSender.takeAfterOps(txId);
        if (allAfter == null) return null;

        ClientEditHistory.INSTANCE.addEntry(
                includesAfter && !reordered ? 0 : txId,
                act,
                allBefore.toArray(new int[0][]),
                allAfter.toArray(new int[0][]));
        return null;
    }
}

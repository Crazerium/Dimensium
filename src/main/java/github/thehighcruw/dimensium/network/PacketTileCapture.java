/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

/** A batch of loaded source positions, sent before the edit that uses them. */
public final class PacketTileCapture implements IPacket {

    private static final AtomicInteger NEXT = new AtomicInteger();
    private final List<int[]> entries = new ArrayList<>();

    private int exportCount, exportFirst;

    private boolean partial;

    public static void requestArchive(int first, int count) {
        requestArchive(first, count, false);
    }

    public static void requestArchive(int first, int count, boolean partial) {
        var packet = new PacketTileCapture();
        packet.exportCount = count;
        packet.exportFirst = first;
        packet.partial = partial;
        PacketHandler.CHANNEL.sendToServer(packet);
    }

    private boolean trusted;

    public static int reserve(int count) {
        return NEXT.getAndAdd(count) + 1;
    }

    public int first() {
        return entries.isEmpty() ? 0 : entries.get(0)[0];
    }

    public int size() {
        return entries.size();
    }

    public int add(Vec3DInt pos) {
        int key = NEXT.incrementAndGet();
        entries.add(new int[] {key, pos.x(), pos.y(), pos.z()});
        return key;
    }

    public void send(boolean archive) {
        for (int i = 0; i < entries.size(); i += 1024) {
            PacketTileCapture packet = new PacketTileCapture();
            packet.trusted = DimensiumConfig.trustedTileNbt;
            packet.entries.addAll(entries.subList(i, Math.min(i + 1024, entries.size())));
            if (archive && i + 1024 >= entries.size()) packet.exportCount = entries.size();
            PacketHandler.CHANNEL.sendToServer(packet);
        }
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeShort(entries.size());
        buf.writeInt(exportCount);
        if (entries.isEmpty()) {
            buf.writeInt(exportFirst);
            if (partial) buf.writeBoolean(true);
        }
        for (int[] row : entries) for (int value : row) buf.writeInt(value);
        if (trusted) buf.writeBoolean(true);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        int n = buf.readUnsignedShort();
        exportCount = buf.readInt();
        if (n == 0) {
            if ((buf.readableBytes() != 4 && buf.readableBytes() != 5) || exportCount <= 0)
                throw new IOException("Invalid archive request");
            exportFirst = buf.readInt();
            partial = buf.isReadable() && buf.readBoolean();
            if (exportFirst <= 0 || exportFirst > Integer.MAX_VALUE - exportCount)
                throw new IOException("Invalid archive handle");
        }
        if (exportCount < 0 || exportCount > TileArchive.MAX_TILES || n > 1024)
            throw new IOException("Tile capture too large");
        for (int i = 0; i < n; i++) entries.add(new int[] {buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()});
        trusted = buf.isReadable() && buf.readBoolean();
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (!PacketUtils.requireCreative(handler, "PacketTileCapture")) return null;
        var player = handler.playerEntity;
        TileSnapshots snapshots = TileSnapshots.forPlayer(player);
        for (int[] row : entries)
            if (row[0] > 0) snapshots.captureRequested(player.worldObj, row[0], row[1], row[2], row[3], trusted);
        if (exportCount > 0) {
            int first = entries.isEmpty() ? exportFirst : entries.get(entries.size() - 1)[0] - exportCount + 1;
            if (first > 0)
                PacketTileArchive.download(
                        player, first, exportCount, snapshots.exportTiles(first, exportCount, partial));
        }
        return null;
    }
}

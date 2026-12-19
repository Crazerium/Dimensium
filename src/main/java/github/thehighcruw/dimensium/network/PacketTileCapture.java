/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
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

    public int add(Vec3DInt pos) {
        int key = NEXT.incrementAndGet();
        entries.add(new int[] {key, pos.x(), pos.y(), pos.z()});
        return key;
    }

    public void send() {
        for (int i = 0; i < entries.size(); i += 1024) {
            PacketTileCapture packet = new PacketTileCapture();
            packet.entries.addAll(entries.subList(i, Math.min(i + 1024, entries.size())));
            PacketHandler.CHANNEL.sendToServer(packet);
        }
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeShort(entries.size());
        for (int[] row : entries) for (int value : row) buf.writeInt(value);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        int n = buf.readUnsignedShort();
        if (n > 1024) throw new IOException("Tile capture too large");
        for (int i = 0; i < n; i++) entries.add(new int[] {buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()});
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (!PacketUtils.requireCreative(handler, "PacketTileCapture")) return null;
        var player = handler.playerEntity;
        TileSnapshots snapshots = TileSnapshots.forPlayer(player);
        for (int[] row : entries) if (row[0] > 0) snapshots.capture(player.worldObj, row[0], row[1], row[2], row[3]);
        return null;
    }
}

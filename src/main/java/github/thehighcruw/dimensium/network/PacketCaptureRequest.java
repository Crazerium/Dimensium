/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.editor.history.ServerCaptureQueue;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

/** Client → server: request a world-state capture for the given AABB. */
public class PacketCaptureRequest implements IPacket {

    public int txId;
    public Vec3DInt min = Vec3DInt.ZERO;
    public Vec3DInt max = Vec3DInt.ZERO;

    public java.util.BitSet cells;
    public int first, remaining;
    public boolean trusted;
    public boolean partial;
    // Keep the trust byte strictly boolean. An older peer must reject the unfamiliar
    // handle budget instead of interpreting partial capture as a request for trusted NBT.
    private static final int PARTIAL_FLAG = 1 << 30;

    public PacketCaptureRequest() {}

    // A zero handle range is reserved for source mask samples. The response carries block flags,
    // never a reusable snapshot. Normal capture ranges still start at one.
    public boolean sampling() {
        return cells != null && first == 0 && remaining == 0 && !trusted;
    }

    public static final int AIR = 1, LIQUID = 2, SKY = 4;

    public static PacketCaptureRequest slice(
            int id, Vec3DInt corner, java.util.BitSet cells, int first, int remaining, boolean trusted) {
        var packet = new PacketCaptureRequest(id, corner, corner.plus(Vec3DInt.from(15, 255, 15)));
        packet.cells = cells;
        packet.first = first;
        packet.remaining = remaining;
        packet.trusted = trusted;
        return packet;
    }

    public PacketCaptureRequest(int txId, Vec3DInt min, Vec3DInt max) {
        this.txId = txId;
        this.min = min;
        this.max = max;
    }

    @Override
    public void encode(PacketBuffer buf) throws IOException {
        buf.writeInt(txId);
        PacketUtils.writeCoords(buf, min);
        PacketUtils.writeCoords(buf, max);
        if (cells != null) {
            buf.writeInt(first)
                    .writeInt(partial ? remaining | PARTIAL_FLAG : remaining)
                    .writeBoolean(trusted)
                    .writeBytes(cells.toByteArray());
        }
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        txId = buf.readInt();
        min = PacketUtils.readCoords(buf);
        max = PacketUtils.readCoords(buf);
        if (buf.isReadable()) {
            if (txId >= 0
                    || buf.readableBytes() < 10
                    || buf.readableBytes() > 8201
                    || min.y() != 0
                    || (min.x() & 15) != 0
                    || (min.z() & 15) != 0
                    || !validRegion(min, max)
                    || !max.equals(min.plus(Vec3DInt.from(15, 255, 15))))
                throw new IOException("Invalid capture slice");
            first = buf.readInt();
            remaining = buf.readInt();
            partial = (remaining & PARTIAL_FLAG) != 0;
            remaining &= ~PARTIAL_FLAG;
            trusted = buf.readBoolean();
            if (first < 0
                    || first == 0 && (remaining != 0 || trusted || partial)
                    || remaining < 0
                    || remaining > TileArchive.MAX_TILES
                    || first > Integer.MAX_VALUE - remaining) throw new IOException("Invalid capture handles");
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            cells = java.util.BitSet.valueOf(data);
            if (cells.isEmpty()) throw new IOException("Empty selection mask");
        }
    }

    public static boolean validRegion(Vec3DInt min, Vec3DInt max) {
        if (min.y() < 0
                || max.y() > 255
                || min.x() < -30000000
                || min.z() < -30000000
                || max.x() >= 30000000
                || max.z() >= 30000000) return false;
        if (max.x() < min.x() || max.y() < min.y() || max.z() < min.z()) return false;
        long chunks = (long) ((max.x() >> 4) - (min.x() >> 4) + 1) * ((max.z() >> 4) - (min.z() >> 4) + 1);
        return chunks <= 256 && max.minus(min).plus(1).longProduct() <= 1000000;
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (!PacketUtils.requireCreative(handler, "PacketCaptureRequest")) return null;
        if (txId < 0 && !validRegion(min, max)) return null;
        if (!PacketUtils.checkVolume(handler, "PacketCaptureRequest", min, max)) return null;
        ServerCaptureQueue.enqueue(handler.playerEntity, this);
        return null;
    }
}

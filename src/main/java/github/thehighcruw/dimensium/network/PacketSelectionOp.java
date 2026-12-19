/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

public class PacketSelectionOp implements IPacket {

    public enum Op {
        FILL,
        DELETE
    }

    public Op op;
    public Vec3DInt p1 = Vec3DInt.ZERO;
    public Vec3DInt p2 = Vec3DInt.ZERO;
    public int blockId, blockMeta;

    public PacketSelectionOp() {}

    @Override
    public void encode(PacketBuffer buf) throws IOException {
        buf.writeByte(op.ordinal());
        PacketUtils.writeCoords(buf, p1);
        PacketUtils.writeCoords(buf, p2);
        buf.writeInt(blockId);
        buf.writeInt(blockMeta);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        op = Op.values()[buf.readByte() & 0xFF];
        p1 = PacketUtils.readCoords(buf);
        p2 = PacketUtils.readCoords(buf);
        blockId = buf.readInt();
        blockMeta = buf.readInt();
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (!PacketUtils.requireCreative(handler, "PacketSelectionOp")) return null;
        Vec3DInt mn = p1.min(p2), mx = p1.max(p2);
        if (!PacketUtils.checkVolume(handler, "PacketSelectionOp", mn, mx)) return null;

        int id = op == Op.DELETE ? 0 : blockId;
        int meta = op == Op.DELETE ? 0 : blockMeta;
        List<int[]> ops = new ArrayList<>();
        Vec3DInt.forEachInclusive(mn, mx, coord -> ops.add(coord.toBlockOp(id, meta)));
        if (!ServerEditQueue.replay(handler.playerEntity, ops)) ServerEditQueue.reject(handler.playerEntity, 0, false);

        return null;
    }
}

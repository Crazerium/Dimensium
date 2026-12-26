/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.editor.history.TerrainPlan;
import github.thehighcruw.dimensium.editor.history.TerrainQueue;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

/** A transfer starts with the bounds and palette. Monotonic offsets prevent mixed or partial uploads. */
public final class PacketTerrain implements IPacket {

    public static final int PART = 24000;
    public static final int DATA = 0, UNDO = 1, REDO = 2, CANCEL = 3, FORGET = 4;
    private int action, offset;
    private long id;
    private TerrainPlan plan;
    private byte[] piece;

    public PacketTerrain() {}

    public PacketTerrain(long id, int action) {
        this.id = id;
        this.action = action;
    }

    public PacketTerrain(long id, TerrainPlan plan, int offset) {
        this(id, DATA);
        this.offset = offset;
        this.plan = offset == 0 ? plan : null;
        piece = Arrays.copyOfRange(plan.levels, offset, Math.min(offset + PART, plan.levels.length));
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeLong(id).writeByte(action);
        if (action != DATA) return;
        buf.writeInt(offset);
        if (offset == 0) {
            buf.writeInt(plan.x).writeInt(plan.y).writeInt(plan.z);
            buf.writeInt(plan.width).writeInt(plan.depth).writeInt(plan.height);
            buf.writeBoolean(plan.fill).writeBoolean(plan.generate);
            boolean tiles = plan.hasTiles();
            buf.writeShort(plan.materials.length | (tiles ? 0x8000 : 0));
            for (int i = 0; i < plan.materials.length; i++) {
                buf.writeInt(plan.materials[i]).writeByte(plan.weights[i]);
                if (tiles) buf.writeByte(plan.kind[i]).writeInt(plan.detail[i]);
            }
        }
        buf.writeBytes(piece);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        id = buf.readLong();
        action = buf.readUnsignedByte();
        if (action > FORGET || id == 0) throw new IOException("Invalid terrain command");
        if (action != DATA) return;
        offset = buf.readInt();
        if (offset < 0 || offset >= TerrainPlan.SIDE * TerrainPlan.SIDE || offset % PART != 0)
            throw new IOException("Invalid terrain offset");
        if (offset == 0) {
            int x = buf.readInt(),
                    y = buf.readInt(),
                    z = buf.readInt(),
                    width = buf.readInt(),
                    depth = buf.readInt(),
                    height = buf.readInt();
            boolean fill = buf.readBoolean(), generate = buf.readBoolean();
            int size = buf.readUnsignedShort();
            boolean tiles = (size & 0x8000) != 0;
            size &= 0x7fff;
            if (!TerrainPlan.valid(x, y, z, width, depth, height) || size < 1 || size > TerrainPlan.PALETTE)
                throw new IOException("Invalid terrain plan");
            int[] materials = new int[size], weights = new int[size], detail = new int[size], kind = new int[size];
            if (buf.readableBytes() <= size * (tiles ? 10 : 5)) throw new IOException("Incomplete terrain palette");
            for (int i = 0; i < size; i++) {
                materials[i] = buf.readInt();
                weights[i] = buf.readUnsignedByte();
                if (tiles) {
                    kind[i] = buf.readUnsignedByte();
                    detail[i] = buf.readInt();
                }
            }
            try {
                plan = new TerrainPlan(
                        x, y, z, width, depth, height, fill, generate, materials, weights, new byte[0], detail, kind);
            } catch (IllegalArgumentException ex) {
                throw new IOException(ex);
            }
        }
        if (buf.readableBytes() < 1 || buf.readableBytes() > PART) throw new IOException("Invalid terrain fragment");
        piece = new byte[buf.readableBytes()];
        buf.readBytes(piece);
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (PacketUtils.requireCreative(handler, "Terrain"))
            TerrainQueue.receive(handler.playerEntity, id, action, offset, plan, piece);
        else
            PacketHandler.CHANNEL.sendTo(
                    new PacketTerrainStatus(id, PacketTerrainStatus.REFUSED, 0, 0), handler.playerEntity);
        return null;
    }
}

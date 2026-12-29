/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;

public final class PacketTerrainStatus implements IPacket {

    public static final int RUNNING = 0,
            DONE = 1,
            STOPPED = 2,
            REFUSED = 3,
            BLOCKED = 4,
            MISSING = 5,
            FAILED = 6,
            FULL = 7,
            NBT_LIMIT = 8,
            CHECKING = 9;
    private long id;
    private int state, done, total;
    private int x, y, z;

    public PacketTerrainStatus() {}

    public PacketTerrainStatus(long id, int state, int done, int total) {
        this.id = id;
        this.state = state;
        this.done = done;
        this.total = total;
    }

    public PacketTerrainStatus at(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
        return this;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeLong(id)
                .writeByte(state)
                .writeInt(done)
                .writeInt(total)
                .writeInt(x)
                .writeInt(y)
                .writeInt(z);
    }

    @Override
    public void decode(PacketBuffer buf) {
        id = buf.readLong();
        state = buf.readUnsignedByte();
        done = buf.readInt();
        total = buf.readInt();
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IPacket executeClient(NetHandlerPlayClient handler) {
        TerrainClient.status(id, state, done, total, x, y, z);
        return null;
    }
}

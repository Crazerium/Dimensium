/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

public class PacketCancelEdit implements IPacket {

    private int txId;

    public PacketCancelEdit() {}

    public PacketCancelEdit(int txId) {
        this.txId = txId;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeInt(txId);
    }

    @Override
    public void decode(PacketBuffer buf) {
        txId = buf.readInt();
    }

    @Override
    public IPacket executeServer(NetHandlerPlayServer handler) {
        if (PacketUtils.requireCreative(handler, "PacketCancelEdit")) {
            ServerEditQueue.requestCancel(handler.playerEntity, txId);
        }
        return null;
    }
}

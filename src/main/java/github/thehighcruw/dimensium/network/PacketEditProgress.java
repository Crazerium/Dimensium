/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.shared.BlockSender;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;

/** A single player's current edit. Updating chunks can outlast the actual block writes. */
public class PacketEditProgress implements IPacket {

    public static final int WRITING = 0, CANCELLED = 1, UPDATING = 2, DONE = 3, REJECTED = 4, REPLAYED = 5;
    private int txId, phase, completed, total;

    public PacketEditProgress() {}

    public PacketEditProgress(int txId, int phase, int completed, int total) {
        this.txId = txId;
        this.phase = phase;
        this.completed = completed;
        this.total = total;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeInt(txId);
        buf.writeByte(phase);
        buf.writeInt(completed);
        buf.writeInt(total);
    }

    @Override
    public void decode(PacketBuffer buf) {
        txId = buf.readInt();
        phase = buf.readUnsignedByte();
        completed = buf.readInt();
        total = buf.readInt();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IPacket executeClient(NetHandlerPlayClient handler) {
        if (phase == REJECTED || phase == REPLAYED) {
            BlockSender.complete(txId, phase == REPLAYED);
            if (phase == REJECTED) StatusBar.INSTANCE.showMessage("dimensium.work.unsupported");
        } else {
            ClientEditHistory.INSTANCE.updateProgress(txId, phase, completed, total);
            if (phase == DONE) ClientEditHistory.INSTANCE.finishEdit(txId, completed);
        }
        return null;
    }
}

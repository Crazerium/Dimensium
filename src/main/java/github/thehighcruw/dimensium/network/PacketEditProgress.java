/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;

/** A single player's current edit. Updating chunks can outlast the actual block writes. */
public class PacketEditProgress implements IPacket {

    public static final int WRITING = 0, CANCELLED = 1, UPDATING = 2, DONE = 3, REJECTED = 4, REPLAYED = 5;
    public static final int REVERTING = 6, ROLLED_BACK = 7, ROLLBACK_CONFLICT = 8;
    private int txId, phase, completed, total;
    private Vec3DInt failure;

    public static PacketEditProgress rejected(int txId, Vec3DInt failure) {
        var packet = new PacketEditProgress(txId, REJECTED, 0, 0);
        packet.failure = failure;
        return packet;
    }

    // The total field was unused on rejections. Older clients still display the coordinate.
    public static PacketEditProgress craftingRejected(int txId, Vec3DInt failure) {
        var packet = rejected(txId, failure);
        packet.total = 1;
        return packet;
    }

    public static PacketEditProgress deviceRejected(int txId, Vec3DInt failure) {
        var packet = rejected(txId, failure);
        packet.total = 2;
        return packet;
    }

    public static PacketEditProgress rollback(
            int txId, boolean conflict, int remaining, int total, Vec3DInt nbtFailure) {
        var packet = new PacketEditProgress(txId, conflict ? ROLLBACK_CONFLICT : ROLLED_BACK, remaining, total);
        if (!conflict) packet.failure = nbtFailure;
        return packet;
    }

    public static PacketEditProgress nbtRejected(int txId, Vec3DInt failure) {
        var packet = rejected(txId, failure);
        packet.total = 4;
        return packet;
    }

    public static PacketEditProgress missing(int txId, Vec3DInt failure, int handle) {
        var packet = rejected(txId, failure);
        packet.total = 3;
        packet.completed = handle;
        return packet;
    }

    int missingHandle() {
        return phase == REJECTED && total == 3 && completed > 0 ? completed : 0;
    }

    String rejectionKey() {
        if (total == 4) return "dimensium.work.nbt_limit_at";
        if (craftingFailure()) return "dimensium.work.cpu_at";
        return total == 2 ? "dimensium.work.bound_device_at" : "dimensium.work.unsupported_at";
    }

    boolean craftingFailure() {
        return phase == REJECTED && total == 1;
    }

    Vec3DInt failurePosition() {
        return failure;
    }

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
        if (failure != null) buf.writeInt(failure.x()).writeInt(failure.y()).writeInt(failure.z());
    }

    @Override
    public void decode(PacketBuffer buf) {
        txId = buf.readInt();
        phase = buf.readUnsignedByte();
        completed = buf.readInt();
        total = buf.readInt();
        // Clients can still read rejections from servers predating the optional position.
        failure = (phase == REJECTED || phase == ROLLED_BACK) && buf.readableBytes() >= 12
                ? Vec3DInt.from(buf.readInt(), buf.readInt(), buf.readInt())
                : null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IPacket executeClient(NetHandlerPlayClient handler) {
        if (phase == REPLAYED || phase == DONE && completed > 0) StatusBar.INSTANCE.clearWarning();
        if (phase == ROLLED_BACK || phase == ROLLBACK_CONFLICT) {
            var history = ClientEditHistory.INSTANCE;
            history.updateProgress(txId, CANCELLED, completed, total);
            history.updateProgress(txId, DONE, 0, total);
            history.finishEdit(txId, 0);
            if (phase == ROLLED_BACK && failure != null)
                StatusBar.INSTANCE.showMessage("dimensium.work.nbt_reverted", failure.x(), failure.y(), failure.z());
            else
                StatusBar.INSTANCE.showMessage(
                        phase == ROLLED_BACK ? "dimensium.work.reverted" : "dimensium.work.revert_conflict");
        } else if (phase == REJECTED || phase == REPLAYED) {
            boolean restored = missingHandle() > 0
                    && DimensiumConfig.recoverTileArchives
                    && BlockSender.references(txId, completed, failure)
                    && SnapshotRecovery.restore(completed);
            BlockSender.complete(txId, phase == REPLAYED);
            if (phase == REJECTED) {
                if (restored) StatusBar.INSTANCE.showMessage("dimensium.work.tile_retry");
                else if (failure != null)
                    StatusBar.INSTANCE.showMessage(rejectionKey(), failure.x(), failure.y(), failure.z());
                else StatusBar.INSTANCE.showMessage("dimensium.work.unsupported");
            }
        } else {
            ClientEditHistory.INSTANCE.updateProgress(txId, phase, completed, total);
            if (phase == DONE) ClientEditHistory.INSTANCE.finishEdit(txId, completed);
        }
        return null;
    }
}

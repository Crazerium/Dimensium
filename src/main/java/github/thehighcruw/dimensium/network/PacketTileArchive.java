/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.LittlePixels;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.shared.SelectionState;
import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

/** Split archives below the 1.7.10 custom payload limit. One ordered transfer per direction and player. */
public abstract class PacketTileArchive implements IPacket {

    private static final int CHUNK = 28000;
    int first, count, offset, total;
    byte[] data;

    public static void download(EntityPlayerMP player, int first, int count, byte[] archive) {
        split(first, count, archive, true, packet -> PacketHandler.CHANNEL.sendTo(packet, player));
    }

    public static void upload(int first, int count, byte[] archive) {
        SnapshotRecovery.remember(first, count, archive);
        resend(first, count, archive);
    }

    static void resend(int first, int count, byte[] archive) {
        split(first, count, archive, false, packet -> PacketHandler.CHANNEL.sendToServer(packet));
    }

    static void split(int first, int count, byte[] archive, boolean download, Consumer<PacketTileArchive> sink) {
        if (archive == null) archive = new byte[0];
        for (int start = 0; start < Math.max(1, archive.length); start += CHUNK) {
            PacketTileArchive piece = download ? new Download() : new Upload();
            piece.first = first;
            piece.count = count;
            piece.offset = start;
            piece.total = archive.length;
            piece.data = Arrays.copyOfRange(archive, start, Math.min(start + CHUNK, archive.length));
            sink.accept(piece);
        }
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeInt(first);
        buf.writeInt(count);
        buf.writeInt(offset);
        buf.writeInt(total);
        buf.writeBytes(data);
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        first = buf.readInt();
        count = buf.readInt();
        offset = buf.readInt();
        total = buf.readInt();
        if (first <= 0
                || count < 1
                || count > TileArchive.MAX_TILES
                || first > Integer.MAX_VALUE - count
                || total < 0
                || total > TileArchive.MAX_BYTES
                || offset < 0
                || offset > total
                || offset % CHUNK != 0
                || buf.readableBytes() != Math.min(CHUNK, total - offset))
            throw new IOException("Invalid tile archive fragment");
        data = new byte[buf.readableBytes()];
        buf.readBytes(data);
    }

    public static final class Receiver {

        private int first, count, cursor;
        private byte[] pending;

        public byte[] receive(PacketTileArchive packet) {
            return receive(packet, true);
        }

        public byte[] receive(PacketTileArchive packet, boolean remember) {
            if (packet.offset == 0) {
                first = packet.first;
                count = packet.count;
                cursor = 0;
                pending = new byte[packet.total];
            }
            if (pending == null
                    || cursor != packet.offset
                    || first != packet.first
                    || count != packet.count
                    || pending.length != packet.total) {
                pending = null;
                return null;
            }
            System.arraycopy(packet.data, 0, pending, cursor, packet.data.length);
            cursor += packet.data.length;
            if (cursor != pending.length) return null;
            byte[] result = pending;
            pending = null;
            if (remember && packet instanceof Download) SnapshotRecovery.remember(first, count, result);
            return result;
        }
    }

    public static final class Upload extends PacketTileArchive {

        @Override
        public IPacket executeServer(NetHandlerPlayServer handler) {
            if (!PacketUtils.requireCreative(handler, "TileArchive")) return null;
            var player = handler.playerEntity;
            TileSnapshots tiles = TileSnapshots.forPlayer(player);
            byte[] archive = tiles.transfer.receive(this);
            if (archive != null) {
                var skipped = new java.util.BitSet();
                boolean ok = LittlePixels.matches(archive)
                        ? tiles.importPixels(first, count, archive)
                        : tiles.importTiles(first, count, archive, skipped);
                if (!ok) download(player, first, count, null);
                else if (!skipped.isEmpty())
                    PacketHandler.CHANNEL.sendTo(new PacketOmittedTiles(first, count, skipped), player);
            }
            return null;
        }
    }

    public static final class Download extends PacketTileArchive {

        @Override
        @SideOnly(Side.CLIENT)
        public IPacket executeClient(NetHandlerPlayClient handler) {
            // An empty server response is an explicit refusal, including non-clipboard
            // uploads such as palettes. Never retry this handle range automatically.
            if (total == 0) SnapshotRecovery.remember(first, count, data);
            if (count == 1 && PaletteTiles.accept(first, this)) return null;
            if (RemoteSelection.archive(first, count, this)) return null;
            SelectionState sel = SelectionState.INSTANCE;
            if (first != sel.firstTile || count != sel.tileCount) return null;
            byte[] archive = sel.tileReceiver.receive(this);
            if (archive != null) {
                if (archive.length == 0) StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                sel.completeArchive(archive);
            }
            return null;
        }
    }
}

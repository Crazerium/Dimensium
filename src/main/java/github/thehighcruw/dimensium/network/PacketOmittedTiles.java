/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.IPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import java.io.IOException;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;

/** Each bit refers to the original signed archive. Handles never shift on a partial import. */
public final class PacketOmittedTiles implements IPacket {

    int first, count;
    java.util.BitSet omitted;

    public PacketOmittedTiles() {}

    PacketOmittedTiles(int first, int count, java.util.BitSet omitted) {
        this.first = first;
        this.count = count;
        this.omitted = omitted;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeInt(first).writeInt(count).writeBytes(omitted.toByteArray());
    }

    @Override
    public void decode(PacketBuffer buf) throws IOException {
        first = buf.readInt();
        count = buf.readInt();
        if (first < 1
                || count < 1
                || count > TileArchive.MAX_TILES
                || first > Integer.MAX_VALUE - count
                || buf.readableBytes() > (count + 7) / 8) throw new IOException("Invalid tile omission range");
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        omitted = java.util.BitSet.valueOf(bytes);
        if (omitted.isEmpty() || omitted.length() > count) throw new IOException("Invalid tile omissions");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IPacket executeClient(NetHandlerPlayClient handler) {
        BlueprintMaterials.reject(first, count, omitted);
        PathToolState.INSTANCE.invalidatePath();
        ClipboardPlacementState.INSTANCE.refreshOmissions();
        StatusBar.INSTANCE.showMessage("dimensium.clipboard.rejected_tiles", omitted.cardinality());
        return null;
    }
}

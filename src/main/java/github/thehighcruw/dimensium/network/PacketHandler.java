/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.gtnewhorizon.gtnhlib.network.base.NetworkChannel;

public class PacketHandler {

    public static final NetworkChannel CHANNEL = new NetworkChannel("dimensium");

    public static void init() {
        CHANNEL.toServer(new PacketSelectionOp());
        CHANNEL.toServer(new PacketPaste());
        CHANNEL.toServer(new PacketBlockList());
        CHANNEL.toServer(new PacketBrushUse());
        CHANNEL.toServer(new PacketReplaceBlock());
        CHANNEL.toServer(new PacketCaptureRequest());
        CHANNEL.toServer(new PacketOpenGradientGui());
        CHANNEL.toClient(new PacketHistoryEntry());
        CHANNEL.toClient(new PacketCaptureResponse());
        CHANNEL.toServer(new PacketCancelEdit());
        CHANNEL.toClient(new PacketEditProgress());
        CHANNEL.toServer(new PacketTileCapture());
        CHANNEL.toClient(new PacketTileArchive.Download());
        CHANNEL.toServer(new PacketTileArchive.Upload());
        CHANNEL.toServer(new PacketTerrain());
        CHANNEL.toClient(new PacketTerrainStatus());
        CHANNEL.toClient(new PacketOmittedTiles());
    }
}

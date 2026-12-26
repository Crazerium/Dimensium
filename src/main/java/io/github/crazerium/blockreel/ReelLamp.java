/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;

/**
 * A ProjectRed lamp stores its colour in metadata and inversion in its own tile.
 * Only these five bits are recorded. Power comes from the playback world.
 */
final class ReelLamp {

    private ReelLamp() {}

    static boolean supported(Block block) {
        return block != null
                && "mrtjp.projectred.illumination.BlockLamp"
                        .equals(block.getClass().getName());
    }

    static int capture(Block block, int meta, TileEntity tile) throws IOException {
        if (!supported(block)) {
            if (tile != null) throw new IOException("Unexpected tile in animation");
            return meta;
        }
        if (tile == null
                || !"mrtjp.projectred.illumination.TileLamp"
                        .equals(tile.getClass().getName())) throw new IOException("Missing ProjectRed lamp");
        try {
            return meta | ((boolean) tile.getClass().getMethod("inverted").invoke(tile) ? 16 : 0);
        } catch (ReflectiveOperationException e) {
            throw new IOException("Unsupported ProjectRed lamp", e);
        }
    }

    static void configure(Block block, int value, TileEntity tile) throws IOException {
        capture(block, value & 15, tile);
        try {
            var type = tile.getClass();
            type.getMethod("inverted_$eq", boolean.class).invoke(tile, (value & 16) != 0);
            type.getMethod("onNeighborChange", Block.class).invoke(tile, block);
            type.getMethod("updateClient").invoke(tile);
            tile.markDirty();
        } catch (ReflectiveOperationException e) {
            throw new IOException("Cannot configure ProjectRed lamp", e);
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.Dimensium;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** A server-thread view of tile bytes. Never cache across ticks, worlds or other players' edits. */
final class ChunkTileUsage {

    static final class Usage {

        private final Map<Integer, Integer> cells = new HashMap<>();
        private long total;
        private long projected;
        private final java.util.BitSet replaced = new java.util.BitSet();

        private static int index(int x, int y, int z) {
            return y << 8 | (z & 15) << 4 | (x & 15);
        }

        void set(int x, int y, int z, int bytes) {
            int key = index(x, y, z);
            Integer previous = bytes == 0 ? cells.remove(key) : cells.put(key, bytes);
            total += (long) bytes - (previous == null ? 0 : previous);
            projected = total;
            replaced.clear();
        }

        boolean plan(int[] op, int bytes, int limit) {
            int key = index(op[0], op[1], op[2]);
            projected += bytes;
            if (cells.containsKey(key) && !replaced.get(key)) {
                projected -= cells.get(key);
                replaced.set(key);
            }
            return projected <= limit;
        }

        boolean fits(int limit) {
            return total <= limit;
        }
    }

    private final Map<Long, Usage> chunks = new HashMap<>();

    private static int size(TileEntity tile) {
        var data = new NBTTagCompound();
        tile.writeToNBT(data);
        return SnapshotStore.encodedSize(data);
    }

    static long existing(World world, int x, int z) {
        long total = 0;
        try {
            for (Object item :
                    world.getChunkFromBlockCoords(x, z).chunkTileEntityMap.values()) {
                if (item instanceof TileEntity tile && !tile.isInvalid()) total += size(tile);
            }
            return total;
        } catch (RuntimeException | LinkageError failure) {
            Dimensium.logger.warn("Cannot measure tile data in chunk {}, {}", x >> 4, z >> 4, failure);
            return -1;
        }
    }

    private Usage chunk(World world, int x, int z) {
        long key = ((long) (x >> 4) << 32) | ((z >> 4) & 0xffffffffL);
        return chunks.computeIfAbsent(key, ignored -> {
            var usage = new Usage();
            for (Object item :
                    world.getChunkFromBlockCoords(x, z).chunkTileEntityMap.values()) {
                if (!(item instanceof TileEntity tile) || tile.isInvalid()) continue;
                usage.set(tile.xCoord, tile.yCoord, tile.zCoord, size(tile));
            }
            return usage;
        });
    }

    boolean plan(World world, int[] op, int bytes, int limit) {
        try {
            return chunk(world, op[0], op[2]).plan(op, bytes, limit);
        } catch (RuntimeException | LinkageError failure) {
            Dimensium.logger.warn("Cannot measure tile data in chunk {}, {}", op[0] >> 4, op[2] >> 4, failure);
            return false;
        }
    }

    // A mod can populate default fields absent from a portable snapshot. Check the actual result as well.
    boolean placed(World world, int[] op, int limit) {
        var usage = chunk(world, op[0], op[2]);
        var tile = world.getTileEntity(op[0], op[1], op[2]);
        if (tile == null || tile.isInvalid()) return false;
        usage.set(op[0], op[1], op[2], size(tile));
        return usage.fits(limit);
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;

/** Bound incoming uncompressed tile data per edit. Count placements, not distinct snapshot handles. */
final class ChunkNbtBudget {

    static final int GENERATED_BYTES = 512;
    static final int COORDINATE_BYTES = 24;

    static ChunkNbtBudget configured() {
        return new ChunkNbtBudget(Math.max(64, Math.min(16384, DimensiumConfig.editChunkNbtKiB)) * 1024);
    }

    private final Map<Long, Integer> byChunk = new HashMap<>();
    final int limit;
    private final Map<int[], Integer> transformed = new java.util.LinkedHashMap<>();
    private int remaining = TileArchive.MAX_PAYLOAD;

    ChunkNbtBudget(int limit) {
        this.limit = limit;
    }

    boolean plan(ChunkTileUsage live, net.minecraft.world.World world, int[] op, int bytes, boolean changing) {
        return reserve(op, bytes, changing)
                && reserve(op[0], op[2], COORDINATE_BYTES)
                && live.plan(world, op, bytes + COORDINATE_BYTES, limit);
    }

    boolean reserve(int[] op, int bytes, boolean changing) {
        if (!reserve(op[0], op[2], bytes)) return false;
        if (changing) transformed.put(op, bytes);
        return true;
    }

    // Linked rotations and network references are finalized after all source cells have been checked.
    int[] overflow(Map<int[], NBTTagCompound> tags) {
        return overflow(tags, null, null);
    }

    int[] overflow(Map<int[], NBTTagCompound> tags, ChunkTileUsage live, net.minecraft.world.World world) {
        for (var entry : transformed.entrySet()) {
            int[] op = entry.getKey();
            int growth = SnapshotStore.encodedSize(tags.get(op)) - entry.getValue();
            if (growth > 0 && (!reserve(op[0], op[2], growth) || live != null && !live.plan(world, op, growth, limit)))
                return op;
        }
        return null;
    }

    boolean reserve(int x, int z, int bytes) {
        return reserve(x, z, bytes, null);
    }

    boolean reserve(int x, int z, int bytes, java.util.function.LongSupplier existing) {
        if (bytes < 0 || bytes > remaining) return false;
        long key = ((long) (x >> 4) << 32) | ((z >> 4) & 0xffffffffL);
        Integer recorded = byChunk.get(key);
        long previous = recorded == null ? (existing == null ? 0 : existing.getAsLong()) : recorded;
        if (previous < 0 || previous > limit) return false;
        if (bytes > limit - previous) return false;
        byChunk.put(key, (int) previous + bytes);
        remaining -= bytes;
        return true;
    }
}

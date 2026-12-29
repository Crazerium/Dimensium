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
    private final int limit;
    private final Map<int[], Integer> transformed = new java.util.LinkedHashMap<>();
    private int remaining = TileArchive.MAX_PAYLOAD;

    ChunkNbtBudget(int limit) {
        this.limit = limit;
    }

    boolean reserve(int[] op, int bytes, boolean changing) {
        if (!reserve(op[0], op[2], bytes)) return false;
        if (changing) transformed.put(op, bytes);
        return true;
    }

    // Linked rotations and network references are finalized after all source cells have been checked.
    int[] overflow(Map<int[], NBTTagCompound> tags) {
        for (var entry : transformed.entrySet()) {
            int[] op = entry.getKey();
            int growth = SnapshotStore.encodedSize(tags.get(op)) - entry.getValue();
            if (growth > 0 && !reserve(op[0], op[2], growth)) return op;
        }
        return null;
    }

    boolean reserve(int x, int z, int bytes) {
        if (bytes < 0 || bytes > remaining) return false;
        long key = ((long) (x >> 4) << 32) | ((z >> 4) & 0xffffffffL);
        int previous = byChunk.getOrDefault(key, 0);
        if (bytes > limit - previous) return false;
        byChunk.put(key, previous + bytes);
        remaining -= bytes;
        return true;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

/** Shared resolution for Paste, Path and Stamp. Only explicit partial placement may drop rows. */
public final class BlueprintMaterials {

    private BlueprintMaterials() {}

    private static final java.util.NavigableMap<Integer, java.util.BitSet> unavailable = new java.util.TreeMap<>();

    public static synchronized void clear() {
        unavailable.clear();
    }

    public static synchronized void reject(int first, int count, java.util.BitSet omitted) {
        if (first <= 0 || count <= 0 || omitted.length() > count)
            throw new IllegalArgumentException("Invalid omitted handles");
        unavailable.put(first, (java.util.BitSet) omitted.clone());
    }

    public static synchronized boolean rejected(int handle) {
        if (handle <= 0) return false;
        var range = unavailable.floorEntry(handle);
        return range != null && range.getValue().get(handle - range.getKey());
    }

    public static List<ClipboardBlock> resolve(List<ClipboardBlock> rows, boolean partial) {
        if (rows == null) return null;
        List<ClipboardBlock> filtered = null;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (TileMaterial.auxiliaryLight(row.registryName())) {
                if (filtered == null) filtered = new java.util.ArrayList<>(rows.subList(0, i));
                continue;
            }
            if (row.kind() != 0) {
                if (filtered != null) filtered.add(row);
                continue;
            }
            var block = Block.getBlockFromName(row.registryName());
            boolean missing = block == null || block == Blocks.air && !"minecraft:air".equals(row.registryName());
            if (!missing && !rejected(row.handle()) && (row.handle() > 0 || !block.hasTileEntity(row.meta() & 15))) {
                if (filtered != null) filtered.add(row);
                continue;
            }
            if (!partial) return null;
            if (filtered == null) filtered = new java.util.ArrayList<>(rows.subList(0, i));
            if (!missing && row.handle() == 0 && TileMaterial.recoverable(block, row.meta()))
                filtered.add(new ClipboardBlock(
                        row.offset(), row.registryName(), row.meta(), 0, TileMaterial.EMPTY_FIXTURE));
            continue;
        }
        return filtered == null ? rows : filtered;
    }
}

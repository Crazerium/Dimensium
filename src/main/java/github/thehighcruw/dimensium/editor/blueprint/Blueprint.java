/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardUtils;
import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

@Desugar
public record Blueprint(
        String name,
        List<String> tags,
        Vec3DInt clipDim,
        List<ClipboardBlock> offsets,
        byte[] thumbnailPng,
        byte[] tileArchive) {

    public Blueprint(
            String name, List<String> tags, Vec3DInt clipDim, List<ClipboardBlock> offsets, byte[] thumbnailPng) {
        this(name, tags, clipDim, offsets, thumbnailPng, null);
    }

    // Each loaded archive is imported at most once per connection, even across many Stamp strokes.
    private static final Map<byte[], Integer> handles = new java.util.WeakHashMap<>();

    private static final Map<byte[], TileGroups.Index> indexes = new java.util.WeakHashMap<>();

    public TileGroups.Index placementGroups() throws java.io.IOException {
        if (tileArchive == null) return null;
        var found = indexes.get(tileArchive);
        if (found != null) return found;
        int first = firstHandle();
        if (first <= 0) return null;
        found = new TileGroups(TileVisuals.entries(tileArchive, tileCount())).index(first);
        indexes.put(tileArchive, found);
        return found;
    }

    public static void clearHandles() {
        indexes.clear();
        handles.clear();
        BlueprintMaterials.clear();
        TileVisuals.INSTANCE.clear();
    }

    /** Reissue a saved archive under fresh session handles without changing the saved blueprint. */
    public static boolean reloadClipboard(SelectionState sel) {
        if (sel.clipboard == null
                || sel.tileCount <= 0
                || sel.onArchive != null
                || sel.tileArchive == null
                || sel.tileArchive.length == 0) return false;
        int first = PacketTileCapture.reserve(sel.tileCount);
        if (!rebaseClipboard(sel, first)) return false;
        PacketTileArchive.upload(first, sel.tileCount, sel.tileArchive);
        TileVisuals.INSTANCE.load(first, sel.tileCount, sel.tileArchive);
        indexes.remove(sel.tileArchive);
        handles.put(sel.tileArchive, first);
        return true;
    }

    static boolean rebaseClipboard(SelectionState sel, int first) {
        if (first < 1 || sel.firstTile < 1 || sel.tileCount < 1 || first > Integer.MAX_VALUE - sel.tileCount)
            return false;
        var seen = new java.util.BitSet();
        for (var lost : sel.clipboardReport().omittedTiles()) {
            if (lost.snapshot() == 0) continue;
            int i = lost.snapshot() - 1;
            if (i < 0 || i >= sel.tileCount || seen.get(i)) return false;
            seen.set(i);
        }
        for (var data : sel.clipboard.values()) {
            if (data.snapshot() == 0) continue;
            int index = data.snapshot() - sel.firstTile;
            if (index < 0 || index >= sel.tileCount || seen.get(index)) return false;
            seen.set(index);
        }
        if (seen.cardinality() != sel.tileCount) return false;
        int previous = sel.firstTile;
        var rebound = new HashMap<>(sel.clipboard);
        rebound.replaceAll((key, data) -> data.snapshot() == 0
                ? data
                : new SelectionState.BlockData(data.block(), data.meta(), first + (data.snapshot() - previous)));
        var report = sel.clipboardReport();
        sel.clipboard = rebound;
        sel.beginArchive(first, sel.tileCount, sel.tileArchive);
        sel.clipboardVersion++;
        sel.markMissingBlocks(report);
        return true;
    }

    public int firstHandle() {
        if (tileArchive != null) {
            Integer cached = handles.get(tileArchive);
            if (cached != null) return cached;
        }
        int count = tileCount();
        if (count == 0) return 0;
        if (tileArchive == null || tileArchive.length == 0) return -1;
        int first = PacketTileCapture.reserve(count);
        PacketTileArchive.upload(first, count, tileArchive);
        TileVisuals.INSTANCE.load(first, count, tileArchive);
        handles.put(tileArchive, first);
        return first;
    }

    /** The renderer and server both address snapshots by session handle, never by file index. */
    public List<ClipboardBlock> placementOffsets() {
        int first = firstHandle();
        if (first < 0) return null;
        if (first == 0 || first == 1) return offsets;
        List<ClipboardBlock> result = new java.util.ArrayList<>(offsets.size());
        for (var o : offsets)
            result.add(
                    o.snapshot() == 0
                            ? o
                            : new ClipboardBlock(o.offset(), o.registryName(), o.meta(), first + o.snapshot() - 1));
        return result;
    }

    public int tileCount() {
        int n = 0;
        for (ClipboardBlock offset : offsets) if (offset.snapshot() != 0) n++;
        return n;
    }

    public static Blueprint fromClipboard(
            String name,
            List<String> tags,
            Map<Long, SelectionState.BlockData> clipboard,
            Vec3DInt clipDim,
            byte[] thumbnailPng) {
        List<ClipboardBlock> offsets = ClipboardUtils.toOffsets(clipboard);
        SelectionState sel = SelectionState.INSTANCE;
        if (clipboard == sel.clipboard
                && sel.tileCount == 0
                && !sel.clipboardReport().omittedTiles().isEmpty()) {
            offsets = new java.util.ArrayList<>(offsets);
            offsets.addAll(sel.clipboardReport().omittedTiles());
            return new Blueprint(
                    name,
                    tags,
                    clipDim,
                    offsets,
                    thumbnailPng,
                    sel.clipboardReport().retainedArchive());
        }
        if (clipboard != sel.clipboard || sel.tileCount == 0)
            return new Blueprint(name, tags, clipDim, offsets, thumbnailPng);
        // File references are one-based indices, never live session handles.
        offsets.replaceAll(o -> o.snapshot() == 0
                ? o
                : new ClipboardBlock(o.offset(), o.registryName(), o.meta(), o.snapshot() - sel.firstTile + 1));
        if (!sel.clipboardReport().omittedTiles().isEmpty()) {
            offsets = new java.util.ArrayList<>(offsets);
            offsets.addAll(sel.clipboardReport().omittedTiles());
        }
        if (sel.tileArchive != null && sel.tileArchive.length > 0) handles.put(sel.tileArchive, sel.firstTile);
        return new Blueprint(name, tags, clipDim, offsets, thumbnailPng, sel.tileArchive);
    }

    public boolean copyToClipboard(SelectionState sel) {
        return copyToClipboard(sel, null);
    }

    // Keep the real clipboard intact when only the omission report can be loaded.
    public boolean copyToClipboard(SelectionState sel, SelectionState unavailable) {
        int count = tileCount();
        var absent = new java.util.BitSet();
        if (count > 0) {
            for (var row : offsets)
                if (row.snapshot() > 0) {
                    var block = Block.getBlockFromName(row.registryName());
                    if (block == null || block == Blocks.air) absent.set(row.snapshot() - 1);
                }
            if (!absent.isEmpty()) {
                try {
                    absent = new TileGroups(TileVisuals.entries(tileArchive, count)).excluded(absent);
                } catch (java.io.IOException | RuntimeException invalid) {
                    return false;
                }
            }
        }
        int first = absent.cardinality() == count ? 0 : firstHandle();
        if (first < 0) return false;
        var missing = new ClipboardReport();
        Map<Long, SelectionState.BlockData> clipboard = new HashMap<>(offsets.size());
        for (ClipboardBlock o : offsets) {
            Block block = Block.getBlockFromName(o.registryName());
            if (block == null || block == Blocks.air || o.snapshot() > 0 && absent.get(o.snapshot() - 1)) {
                if (!"minecraft:air".equals(o.registryName()) && !TileMaterial.auxiliaryLight(o.registryName())) {
                    missing.omittedTiles().add(o);
                    missing.add(
                            o.registryName(),
                            o.meta(),
                            o.offset(),
                            block == null || block == Blocks.air
                                    ? ClipboardReport.Reason.ABSENT
                                    : ClipboardReport.Reason.LINKED);
                }
                continue;
            }
            int key = o.snapshot() == 0 ? 0 : first + o.snapshot() - 1;
            clipboard.put(SelectionState.clipboardKey(o.offset()), new SelectionState.BlockData(block, o.meta(), key));
        }
        if (clipboard.isEmpty()) {
            if (unavailable == null || missing.missing() == 0) return false;
            sel = unavailable;
        }
        if (count > 0 && first == 0) missing.retainArchive(tileArchive);
        sel.beginArchive(first, first == 0 ? 0 : count, first == 0 ? null : tileArchive);
        sel.clipboard = clipboard;
        sel.clipDim = clipDim;
        sel.clipboardVersion++;
        sel.markMissingBlocks(missing);
        sel.blueprintSource(name);
        return true;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileArchiveSet;
import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;

/** Reuse an intact clipboard archive in a new copy of an old blueprint. Never edit or re-sign NBT. */
public final class BlueprintRecovery {

    private final Vec3DInt dimensions;
    private final Vec3DInt[] positions;
    private final byte[] archive;

    private BlueprintRecovery(SelectionState source) {
        dimensions = source.clipDim;
        positions = new Vec3DInt[source.tileCount];
        archive = source.tileArchive;
    }

    /** Capture only tile coordinates on the game thread. No live block registry is needed by the worker. */
    public static BlueprintRecovery capture(SelectionState source) {
        if (source.clipboard == null
                || source.firstTile <= 0
                || source.tileCount <= 0
                || source.tileCount > TileArchive.MAX_TILES
                || source.tileArchive == null
                || source.tileArchive.length == 0
                || source.tileArchive.length > TileArchive.MAX_BYTES
                || source.onArchive != null) return null;
        var donor = new BlueprintRecovery(source);
        int found = 0;
        for (var entry : source.clipboard.entrySet()) {
            int handle = entry.getValue().snapshot();
            if (handle == 0) continue;
            if (handle < source.firstTile) return null;
            int index = handle - source.firstTile;
            if (index >= source.tileCount || donor.positions[index] != null) return null;
            donor.positions[index] = SelectionState.decodeClipboardKey(entry.getKey());
            found++;
        }
        return found == source.tileCount ? donor : null;
    }

    /** Return null on any mismatch. Splitting the archive could break doors, networks or linked tiles. */
    public String saveCopy(File file) throws IOException {
        var original = BlueprintIO.load(file, 1_000_000);
        if (!dimensions.equals(original.clipDim()) || java.util.Arrays.equals(archive, original.tileArchive()))
            return null;
        var entries = TileVisuals.entries(archive, positions.length);
        var origin = archiveOrigin(positions, entries);
        if (origin == null
                || !new TileGroups(entries).excluded(new java.util.BitSet()).isEmpty()) return null;
        var indices = new HashMap<Vec3DInt, Integer>();
        for (int i = 0; i < positions.length; i++) {
            var point = positions[i];
            for (int axis = 0; axis < 3; axis++)
                if (point.get(axis) < 0 || point.get(axis) >= dimensions.get(axis)) return null;
            if (indices.put(point, i) != null) return null;
        }
        var rows = new ArrayList<>(original.offsets());
        var previous = new Vec3DInt[original.tileCount()];
        int matched = 0;
        boolean keepOld = false;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.snapshot() > 0) previous[row.snapshot() - 1] = row.offset();
            Integer index = indices.get(row.offset());
            if (index == null) {
                if (row.snapshot() > 0) keepOld = true;
                continue;
            }
            if (index < 0) return null;
            var tile = entries.getCompoundTagAt(index);
            if (!matches(row, tile)) return null;
            rows.set(i, new ClipboardBlock(row.offset(), row.registryName(), row.meta(), index + 1));
            indices.put(row.offset(), -1);
            matched++;
        }
        if (matched != positions.length) return null;
        // A complete donor can replace even an unreadable old archive. Partial repairs retain
        // the untouched signed components and replace only entire linked groups.
        byte[] result = archive;
        if (keepOld) {
            var originalEntries = TileVisuals.entries(original.tileArchive(), previous.length);
            var base = archiveOrigin(previous, originalEntries);
            if (base == null) return null;
            result = TileArchiveSet.combine(original.tileArchive(), base, archive, origin);
            int total = 0;
            for (var row : rows) if (row.snapshot() > 0) total++;
            var repaired = TileVisuals.entries(result, total);
            indices.clear();
            for (int i = 0; i < total; i++) {
                int[] p = repaired.getCompoundTagAt(i).getIntArray("offset");
                indices.put(Vec3DInt.from(p[0], p[1], p[2]), i);
            }
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (row.snapshot() == 0) continue;
                Integer index = indices.remove(row.offset());
                if (index == null || !matches(row, repaired.getCompoundTagAt(index))) return null;
                rows.set(i, new ClipboardBlock(row.offset(), row.registryName(), row.meta(), index + 1));
            }
        }
        File folder = file.getAbsoluteFile().getParentFile();
        File preview = BlueprintIO.previewFile(file);
        if (preview.isFile() && !BlueprintPng.embedded(file) && preview.length() > BlueprintPng.MAX_PNG)
            throw new IOException("Oversized blueprint thumbnail");
        byte[] image = preview.isFile() ? BlueprintIO.previewBytes(preview) : null;
        String name = BlueprintIO.availableName(folder, original.name() + "-repaired");
        BlueprintIO.save(new Blueprint(name, original.tags(), dimensions, rows, image, result), folder);
        return name;
    }

    private static boolean matches(ClipboardBlock row, net.minecraft.nbt.NBTTagCompound tile) {
        return row.registryName().equals(tile.getString("block")) && row.meta() == tile.getInteger("meta");
    }

    private static Vec3DInt archiveOrigin(Vec3DInt[] points, net.minecraft.nbt.NBTTagList entries) {
        Vec3DInt origin = null;
        for (int i = 0; i < points.length; i++) {
            int[] offset = entries.getCompoundTagAt(i).getIntArray("offset");
            if (offset.length != 3 || points[i] == null) return null;
            var base = points[i].minus(Vec3DInt.from(offset[0], offset[1], offset[2]));
            if (origin != null && !origin.equals(base)) return null;
            origin = base;
        }
        return origin;
    }
}

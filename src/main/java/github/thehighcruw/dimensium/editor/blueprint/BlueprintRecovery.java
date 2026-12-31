/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileArchive;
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
        if (!dimensions.equals(original.clipDim()) || original.tileArchive() != null) return null;
        var entries = TileVisuals.entries(archive, positions.length);
        var indices = new HashMap<Vec3DInt, Integer>();
        Vec3DInt origin = null;
        for (int i = 0; i < positions.length; i++) {
            var point = positions[i];
            var relative = entries.getCompoundTagAt(i).getIntArray("offset");
            if (relative.length != 3 || indices.put(point, i) != null) return null;
            var base = point.minus(Vec3DInt.from(relative[0], relative[1], relative[2]));
            if (origin != null && !origin.equals(base)) return null;
            origin = base;
        }
        var rows = new ArrayList<>(original.offsets());
        int matched = 0;
        for (int i = 0; i < rows.size(); i++) {
            ClipboardBlock row = rows.get(i);
            Integer index = indices.get(row.offset());
            if (index == null) continue;
            if (index < 0) return null;
            var tile = entries.getCompoundTagAt(index);
            if (!row.registryName().equals(tile.getString("block")) || row.meta() != tile.getInteger("meta"))
                return null;
            rows.set(i, new ClipboardBlock(row.offset(), row.registryName(), row.meta(), index + 1));
            indices.put(row.offset(), -1);
            matched++;
        }
        if (matched != positions.length) return null;
        File folder = file.getAbsoluteFile().getParentFile();
        File preview = BlueprintIO.previewFile(file);
        if (preview.isFile() && !BlueprintPng.embedded(file) && preview.length() > BlueprintPng.MAX_PNG)
            throw new IOException("Oversized blueprint thumbnail");
        byte[] image = preview.isFile() ? BlueprintIO.previewBytes(preview) : null;
        String name = BlueprintIO.availableName(folder, original.name() + "-repaired");
        BlueprintIO.save(new Blueprint(name, original.tags(), dimensions, rows, image, archive), folder);
        return name;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

@Desugar
public record ClipboardBlock(Vec3DInt offset, String registryName, int meta, int snapshot, int kind) {

    public ClipboardBlock(Vec3DInt offset, String registryName, int meta, int snapshot) {
        this(offset, registryName, meta, snapshot, snapshot < 0 ? TileMaterial.RGB : 0);
    }

    public ClipboardBlock at(Vec3DInt pos) {
        return new ClipboardBlock(pos, registryName, meta, snapshot, kind);
    }

    public int handle() {
        return kind == 0 ? snapshot : 0;
    }

    public static ClipboardBlock material(Vec3DInt pos, String name, int[] data) {
        return new ClipboardBlock(pos, name, data[1], data.length > 2 ? data[2] : 0, data.length == 4 ? data[3] : 0);
    }

    public ClipboardBlock(Vec3DInt offset, String registryName, int meta) {
        this(offset, registryName, meta, 0);
    }

    public int[] blockData(int id) {
        if (kind == TileMaterial.RGB) return new int[] {id, meta, snapshot & 0xffffff, kind};
        if (TileMaterial.shapeCode(kind) || kind == TileMaterial.EMPTY_FIXTURE)
            return new int[] {id, meta, snapshot, kind};
        return snapshot == 0 ? new int[] {id, meta} : new int[] {id, meta, snapshot};
    }
}

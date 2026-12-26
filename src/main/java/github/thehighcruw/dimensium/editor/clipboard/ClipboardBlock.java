/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

@Desugar
public record ClipboardBlock(Vec3DInt offset, String registryName, int meta, int snapshot) {

    public ClipboardBlock(Vec3DInt offset, String registryName, int meta) {
        this(offset, registryName, meta, 0);
    }

    public int[] blockData(int id) {
        if (snapshot < 0) return new int[] {id, meta, snapshot & 0xffffff, TileMaterial.RGB};
        return snapshot == 0 ? new int[] {id, meta} : new int[] {id, meta, snapshot};
    }
}

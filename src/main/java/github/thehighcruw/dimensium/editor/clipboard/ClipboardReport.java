/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Coordinates are relative to the original clipboard corner, even after rotating the preview. */
public final class ClipboardReport {

    private final Map<String, List<Vec3DInt>> skipped = new TreeMap<>();
    private final Map<String, List<Vec3DInt>> defaults = new TreeMap<>();
    // Preserve original references when re-saving a blueprint on a client missing one of its mods.
    private byte[] retainedArchive;

    public void retainArchive(byte[] archive) {
        retainedArchive = archive;
    }

    public byte[] retainedArchive() {
        return retainedArchive;
    }

    private final List<ClipboardBlock> omittedTiles = new ArrayList<>();

    public List<ClipboardBlock> omittedTiles() {
        return omittedTiles;
    }

    private int missing;
    private int reset;

    public void add(String name, int meta, Vec3DInt pos, boolean recoverable) {
        (recoverable ? defaults : skipped)
                .computeIfAbsent(name + ":" + meta, k -> new ArrayList<>())
                .add(pos);
        if (recoverable) reset++;
        else missing++;
    }

    public int missing() {
        return missing;
    }

    public int reset() {
        return reset;
    }

    public Map<String, List<Vec3DInt>> groups(boolean restored) {
        return restored ? defaults : skipped;
    }

    public void merge(ClipboardReport other) {
        if (other == this) return;
        for (boolean restored : new boolean[] {false, true})
            other.groups(restored).forEach((name, positions) -> groups(restored)
                    .computeIfAbsent(name, k -> new ArrayList<>())
                    .addAll(positions));
        missing += other.missing;
        reset += other.reset;
    }
}

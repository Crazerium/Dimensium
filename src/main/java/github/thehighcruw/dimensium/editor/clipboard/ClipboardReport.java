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

    /** Preserve an ID and coordinate for a later repair, without assigning it a live tile handle. */
    public void unavailable(String name, int meta, Vec3DInt offset, boolean retain) {
        add(name, meta, offset, Reason.NO_DATA);
        if (retain) omittedTiles.add(new ClipboardBlock(offset, name, meta));
    }

    public List<ClipboardBlock> omittedTiles() {
        return omittedTiles;
    }

    public enum Reason {
        ABSENT("absent"),
        NO_DATA("noData"),
        REJECTED("rejected"),
        LINKED("linked"),
        DEFAULT("default");

        public final String key;

        Reason(String suffix) {
            key = "dimensium.clipboard.reason." + suffix;
        }
    }

    private final Map<String, java.util.EnumSet<Reason>> reasons = new TreeMap<>();

    public java.util.Set<Reason> reasons(String group) {
        var found = reasons.get(group);
        return found == null ? java.util.Collections.emptySet() : java.util.Collections.unmodifiableSet(found);
    }

    private int missing;
    private int reset;

    public void add(String name, int meta, Vec3DInt pos, boolean recoverable) {
        add(name, meta, pos, recoverable ? Reason.DEFAULT : Reason.REJECTED);
    }

    public void add(String name, int meta, Vec3DInt pos, Reason reason) {
        String group = name + ":" + meta;
        boolean recoverable = reason == Reason.DEFAULT;
        reasons.computeIfAbsent(group, k -> java.util.EnumSet.noneOf(Reason.class))
                .add(reason);
        (recoverable ? defaults : skipped)
                .computeIfAbsent(group, k -> new ArrayList<>())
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
        other.reasons.forEach(
                (name, values) -> reasons.computeIfAbsent(name, k -> java.util.EnumSet.noneOf(Reason.class))
                        .addAll(values));
        missing += other.missing;
        reset += other.reset;
    }
}

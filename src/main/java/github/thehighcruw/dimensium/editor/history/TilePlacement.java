/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Inverse sampling can omit a tile or duplicate a machine at 45 degrees. Project those
 * centers once, resolving ties against the neighboring cells closest to the true center.
 */
public final class TilePlacement {

    private final Set<Vec3DInt> occupied = new HashSet<>();
    private final Set<Integer> handles = new HashSet<>();
    private final boolean all, linked;

    public TilePlacement(int code, Vec3DFloat scale) {
        boolean scaled = scale.x() != 1 || scale.y() != 1 || scale.z() != 1;
        all = TileTransform.detailed(code)
                && Math.abs(scale.x()) == 1
                && Math.abs(scale.y()) == 1
                && Math.abs(scale.z()) == 1;
        linked = scaled || TileTransform.detailed(code);
    }

    public boolean unique(int handle) {
        return handle > 0 && (all || linked && TileVisuals.INSTANCE.linked(handle));
    }

    public void reserve(Vec3DInt pos) {
        occupied.add(pos);
    }

    public Vec3DInt place(int handle, Vec3DFloat center) {
        if (!handles.add(handle)) return null;
        return choose(center, p -> false);
    }

    public Vec3DInt choose(Vec3DFloat center, Predicate<Vec3DInt> blocked) {
        var p = center.floor();
        if (p.y() < 0 || p.y() > 255) return null;
        Vec3DInt best = null;
        float score = Float.MAX_VALUE;
        for (int dy = -1; dy <= 1; dy++)
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++) {
                    var next = p.plus(Vec3DInt.from(x, dy, z));
                    if (next.y() < 0 || next.y() > 255 || occupied.contains(next) || blocked.test(next)) continue;
                    var offset = next.toFloat().plus(.5f).minus(center);
                    if (Math.abs(offset.x()) >= 1 || Math.abs(offset.y()) >= 1 || Math.abs(offset.z()) >= 1) continue;
                    float d = offset.lengthSq();
                    if (d < score) {
                        score = d;
                        best = next;
                    }
                }
        if (best != null) occupied.add(best);
        return best;
    }
}

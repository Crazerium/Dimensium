/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

    private final java.util.function.IntPredicate linkedTile;

    public TilePlacement(int code, Vec3DFloat scale) {
        this(code, scale, handle -> TileVisuals.INSTANCE.linked(handle));
    }

    public TilePlacement(int code, Vec3DFloat scale, java.util.function.IntPredicate linkedTile) {
        this.linkedTile = linkedTile;
        boolean scaled = scale.x() != 1 || scale.y() != 1 || scale.z() != 1;
        all = Math.abs(scale.x()) < 1
                || Math.abs(scale.y()) < 1
                || Math.abs(scale.z()) < 1
                || TileTransform.detailed(code)
                        && Math.abs(scale.x()) == 1
                        && Math.abs(scale.y()) == 1
                        && Math.abs(scale.z()) == 1;
        linked = scaled || TileTransform.detailed(code);
    }

    public boolean unique(int handle) {
        return handle > 0 && (all || linked && linkedTile.test(handle));
    }

    public void reserve(Vec3DInt pos) {
        occupied.add(pos);
    }

    public Vec3DInt place(int handle, Vec3DFloat center) {
        if (!handles.add(handle)) return null;
        return choose(center, p -> false);
    }

    // Resolve conflicts before creating the preview. A rail at a half-cell boundary can
    // share two candidate cells while the next block may have only one. Reassign the
    // flexible block instead of dropping the second tile. Keep fixed blocks and layers intact.
    public Vec3DInt[] assign(List<Vec3DFloat> centers, Predicate<Vec3DInt> blocked) {
        var result = new Vec3DInt[centers.size()];
        Map<Vec3DInt, Integer> owner = new HashMap<>();
        // Bound the entire search as well as each conflict on severely compressed selections.
        int remaining = 4096 + 2 * centers.size();
        for (int i = 0; i < centers.size(); i++) {
            var next = choose(centers.get(i), blocked);
            if (next != null) {
                owner.put(next, i);
                result[i] = next;
                continue;
            }
            if (remaining <= 0) continue;
            var queue = new ArrayDeque<Integer>();
            var parent = new HashMap<Integer, Integer>();
            queue.add(i);
            parent.put(i, -1);
            while (!queue.isEmpty() && parent.size() <= 4096 && remaining-- > 0) {
                int index = queue.removeFirst();
                var free = candidate(centers.get(index), blocked, cell -> {
                    Integer other = owner.get(cell);
                    if (other != null && parent.putIfAbsent(other, index) == null) queue.addLast(other);
                });
                if (free == null) continue;
                occupied.add(free);
                for (int n = index; n >= 0; n = parent.get(n)) {
                    var previous = result[n];
                    result[n] = free;
                    owner.put(free, n);
                    free = previous;
                }
                break;
            }
        }
        return result;
    }

    private Vec3DInt choose(Vec3DFloat center, Predicate<Vec3DInt> blocked) {
        var best = candidate(center, blocked, null);
        if (best != null) occupied.add(best);
        return best;
    }

    private Vec3DInt candidate(
            Vec3DFloat center, Predicate<Vec3DInt> blocked, java.util.function.Consumer<Vec3DInt> taken) {
        var p = center.floor();
        if (p.y() < 0 || p.y() > 255) return null;
        Vec3DInt best = null;
        float score = Float.MAX_VALUE;
        for (int dy = -1; dy <= 1; dy++)
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++) {
                    var next = p.plus(Vec3DInt.from(x, dy, z));
                    if (next.y() < 0 || next.y() > 255) continue;
                    var offset = next.toFloat().plus(.5f).minus(center);
                    if (Math.abs(offset.x()) >= 1 || Math.abs(offset.y()) >= 1 || Math.abs(offset.z()) >= 1) continue;
                    if (occupied.contains(next)) {
                        if (taken != null) taken.accept(next);
                        continue;
                    }
                    if (blocked.test(next)) continue;
                    float d = offset.lengthSq();
                    if (d < score) {
                        score = d;
                        best = next;
                    }
                }
        return best;
    }
}

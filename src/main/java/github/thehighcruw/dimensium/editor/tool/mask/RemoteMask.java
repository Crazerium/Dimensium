/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.mask;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Probe the cells used by a source mask before asking the server for any tile data.
 * Both passes walk the same expressions, including operands skipped by normal short-circuit evaluation.
 */
public final class RemoteMask {

    private RemoteMask() {}

    @Desugar
    public record Cell(int id, int meta, boolean air, boolean liquid, boolean sky) {

        boolean matches(int block, int damage) {
            return id == block && (damage < 0 || meta == damage);
        }
    }

    public static boolean matches(
            MaskNode root, Vec3DInt pos, Function<Vec3DInt, Cell> read, Predicate<Vec3DInt> selected) {
        if (root == null) return true;
        if (root instanceof BlockMask b) return read.apply(pos).matches(b.blockId, b.meta);
        if (root instanceof YMask) return root.test(null, pos);
        if (root instanceof InSelectionMask) return selected.test(pos);
        if (root instanceof AboveMask a) return read.apply(pos.plus(0, 1, 0)).matches(a.blockId, a.meta);
        if (root instanceof BelowMask b) return read.apply(pos.plus(0, -1, 0)).matches(b.blockId, b.meta);
        if (root instanceof CanSeeSkyMask) return read.apply(pos).sky;
        if (root instanceof AdjacentMask a) return around(pos, read, BlockUtils.ADJACENT_OFFSETS, a.blockId, a.meta);
        if (root instanceof NeighbourMask n) return around(pos, read, BlockUtils.NEIGHBOUR_OFFSETS, n.blockId, n.meta);
        if (root instanceof SurfaceMask) {
            boolean hit = false;
            for (var d : BlockUtils.NEIGHBOUR_OFFSETS) {
                var cell = read.apply(pos.plus(d));
                hit |= cell.air || cell.liquid;
            }
            return hit;
        }
        if (root instanceof NearMask n) {
            int radius = n.radius;
            if (radius < 1 || radius > 64) throw new IllegalArgumentException("Invalid remote mask radius");
            boolean hit = false;
            for (int x = -radius; x <= radius; x++)
                for (int y = -radius; y <= radius; y++)
                    for (int z = -radius; z <= radius; z++) {
                        int length = x * x + y * y + z * z;
                        if (length > 0 && length <= radius * radius)
                            hit |= read.apply(pos.plus(x, y, z)).matches(n.blockId, n.meta);
                    }
            return hit;
        }
        if (root instanceof AngleMask a) {
            int h = top(read, pos), diff = 0;
            for (var d : BlockUtils.ADJACENT_OFFSETS) diff = Math.max(diff, Math.abs(top(read, pos.plus(d)) - h));
            return Math.abs(Math.toDegrees(Math.atan2(diff, 1)) - a.angle) <= a.range;
        }
        if (root instanceof OffsetNode offset) pos = pos.plus(offset.offset);
        else if (!(root instanceof AndNode || root instanceof OrNode || root instanceof NotNode))
            throw new IllegalArgumentException("Unknown source mask");
        boolean or = root instanceof OrNode;
        boolean result = !or;
        for (var child : root.children()) {
            boolean match = matches(child, pos, read, selected);
            if (or) result |= match;
            else result &= match;
        }
        return root instanceof NotNode ? root.children().isEmpty() || !result : result;
    }

    private static boolean around(Vec3DInt pos, Function<Vec3DInt, Cell> read, Vec3DInt[] offsets, int id, int meta) {
        boolean hit = false;
        for (var d : offsets) hit |= read.apply(pos.plus(d)).matches(id, meta);
        return hit;
    }

    private static int top(Function<Vec3DInt, Cell> read, Vec3DInt p) {
        int height = p.y();
        for (int dy = -2; dy <= 2; dy++) if (!read.apply(p.plus(0, dy, 0)).air) height = p.y() + dy;
        return height;
    }
}

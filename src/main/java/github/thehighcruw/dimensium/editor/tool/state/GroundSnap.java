/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Set;
import net.minecraft.world.World;

/** Align the lowest transformed block with the surface under the pivot. */
public final class GroundSnap {

    private GroundSnap() {}

    public static int offset(World world, Vec3DDouble pivot, int bottom, Set<Long> moving) {
        if (world == null || bottom == Integer.MAX_VALUE) return 0;
        int x = (int) Math.floor(pivot.x()), z = (int) Math.floor(pivot.z());
        if (!world.blockExists(x, 0, z)) return 0;
        int y = Math.max(0, Math.min(world.getHeight() - 1, bottom));
        // A sideways drag can put the base inside a slope. Walk up to the nearest opening in that case.
        if (solid(world, x, y, z, moving)) {
            do {
                y++;
                if (y >= world.getHeight()) return 0;
            } while (solid(world, x, y, z, moving));
            return y - bottom;
        }
        while (--y >= 0) {
            if (solid(world, x, y, z, moving)) return y + 1 - bottom;
        }
        return 0;
    }

    private static boolean solid(World world, int x, int y, int z, Set<Long> moving) {
        return world.getBlock(x, y, z).getMaterial().blocksMovement()
                && (moving.isEmpty() || !moving.contains(SelectionState.pack(Vec3DInt.from(x, y, z))));
    }
}

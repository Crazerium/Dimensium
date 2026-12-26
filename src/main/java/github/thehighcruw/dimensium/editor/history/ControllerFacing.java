/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.nbt.NBTTagCompound;

/**
 * StructureLib describes a frame with front, rotation and flip. Flip the two local
 * axes before the quarter turns. Direction pairs have adjacent opposite ordinals.
 */
final class ControllerFacing {

    private static final int[] LEFT = {4, 5, 4, 5, 3, 2}, UP = {2, 2, 1, 1, 1, 1};

    private ControllerFacing() {}

    static int basis(int face, int rotation, int flip) {
        if (face < 0 || face > 5 || rotation < 0 || rotation > 3 || flip < 0 || flip > 3)
            throw new IllegalArgumentException("Unknown alignment");
        int left = LEFT[face] ^ (flip & 1), up = UP[face] ^ ((flip >> 1) & 1);
        for (int i = 0; i < rotation; i++) {
            int old = left;
            left = up ^ 1;
            up = old;
        }
        return left * 8 + up;
    }

    static void turn(NBTTagCompound tag, TileTransform transform) {
        if (!tag.hasKey("mFacing", 99)) throw new IllegalArgumentException("Missing controller facing");
        int face = tag.getInteger("mFacing");
        int oldFlip = tag.getByte("eFlip");
        int old = basis(face, tag.getByte("eRotation"), oldFlip);
        int target = 8 * transform.facing(old / 8) + transform.facing(old % 8);
        int front = transform.facing(face);
        // Prefer the old flip, then its horizontal reflection. This also preserves noncanonical frames.
        for (int change = 0; change < 4; change++)
            for (int rotation = 0; rotation < 4; rotation++) {
                int flip = change ^ oldFlip;
                if (basis(front, rotation, flip) == target) {
                    tag.setByte("eRotation", (byte) rotation);
                    tag.setByte("eFlip", (byte) flip);
                    return;
                }
            }
        throw new IllegalArgumentException("Unsupported controller alignment");
    }
}

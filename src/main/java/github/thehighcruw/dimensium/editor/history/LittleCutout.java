/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.Arrays;
import net.minecraft.nbt.NBTTagCompound;

/**
 * LittleTiles 1.7.15 stores an oriented mesh relative to the minimum corner of its clip box.
 * Its orientation ID order differs from TileTransform. Keep this table server-safe, without loading
 * the client renderer. Entries correspond to OrientationMapper.fromId(0..47).
 */
final class LittleCutout {

    private static final int[] CODES = {
        0, 17, 3, 18, 44, 32, 42, 38, 5, 20, 6, 23, 41, 37, 47, 35, 10, 27, 15, 30, 9, 24, 12, 29, 1, 16, 2, 19, 45, 33,
        43, 39, 4, 21, 7, 22, 40, 36, 46, 34, 11, 26, 14, 31, 8, 25, 13, 28
    };
    private static final int[][] BASIS = new int[CODES.length][];
    private static final String[] AXES = {"X", "Y", "Z"};
    private static final int PILLAR = 2;

    static {
        for (int i = 0; i < CODES.length; i++) BASIS[i] = new TileTransform(CODES[i]).map(new int[] {1, 2, 3}, 0);
    }

    private LittleCutout() {}

    static TileTransform orientation(int orientation) {
        return orientation < 0 || orientation >= CODES.length ? null : new TileTransform(CODES[orientation]);
    }

    static int compose(TileTransform transform, int orientation) {
        if (orientation < 0 || orientation >= BASIS.length)
            throw new IllegalArgumentException("Invalid cutout orientation");
        int[] mapped = transform.map(BASIS[orientation], 0);
        for (int i = 0; i < BASIS.length; i++) if (Arrays.equals(mapped, BASIS[i])) return i;
        throw new IllegalArgumentException("Unknown cutout transform");
    }

    static void turn(NBTTagCompound tag, int[] min, int[] max, TileTransform transform) {
        shape(tag, min, max, transform);
        if (!tag.hasKey("cutoutFurtherShapes")) return;
        var extra = tag.getTagList("cutoutFurtherShapes", 10);
        if (!tag.hasKey("cutoutFurtherShapes", 9) || extra != tag.getTag("cutoutFurtherShapes"))
            throw new IllegalArgumentException("Invalid LittleTiles cutout list");
        for (int i = 0; i < extra.tagCount(); i++) {
            var child = extra.getCompoundTagAt(i);
            if (child.hasKey("cutoutFurtherShapes"))
                throw new IllegalArgumentException("Nested LittleTiles conditions");
            shape(child, min, max, transform);
        }
    }

    private static void shape(NBTTagCompound tag, int[] min, int[] max, TileTransform transform) {
        int type = tag.getByte("cutoutType");
        if (type <= 0 || type > 14 || !tag.hasKey("cutoutOrientation", 1))
            throw new IllegalArgumentException("Unsupported LittleTiles cutout");
        int[] size = LittleTileLinks.read(tag, "cutoutSize", AXES);
        int[] pos = LittleTileLinks.read(tag, "cutoutPos", AXES);
        boolean[] neg = new boolean[3];
        for (int i = 0; i < 3; i++) neg[i] = tag.getBoolean("cutoutNeg" + AXES[i]);
        for (int i = 0; i < 3; i++) {
            int target = transform.axis(i);
            String axis = AXES[target];
            boolean flip = transform.negative(target);
            if (size[i] <= 0) throw new IllegalArgumentException("Invalid cutout dimensions");
            tag.setInteger("cutoutSize" + axis, size[i]);
            tag.setInteger(
                    "cutoutPos" + axis,
                    flip ? Math.subtractExact(Math.subtractExact(max[i] - min[i], pos[i]), size[i]) : pos[i]);
            if (type == PILLAR) tag.setBoolean("cutoutNeg" + axis, neg[i] ^ flip);
        }
        // Pillars use two world faces. Mesh templates and deformed corners use local geometry
        // followed by a single orientation, then the per-axis scale.
        if (type == PILLAR) {
            MachineSnapshot.rotateSide(tag, "cutoutFaceStart", transform);
            MachineSnapshot.rotateSide(tag, "cutoutFaceEnd", transform);
        } else tag.setByte("cutoutOrientation", (byte) compose(transform, tag.getByte("cutoutOrientation")));
    }
}

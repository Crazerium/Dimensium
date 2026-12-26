/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;

/**
 * Rasterize ordinary parts together so that adjacent materials never claim the same cell.
 * LittleTiles 1.7.15 reads bBox0 only. Emit one independent tile for each merged box.
 */
final class MicroRotation {

    private MicroRotation() {}

    private static final String[] AXES = {"X", "Y", "Z"};

    static boolean simple(NBTTagCompound part) {
        return !part.getBoolean("isStructure") && boxOnly(part);
    }

    static boolean boxOnly(NBTTagCompound part) {
        return part.getInteger("bSize") == 1 && !part.hasKey("cutoutType");
    }

    static int[] box(NBTTagCompound part) {
        int[] box = new int[6];
        for (int i = 0; i < 3; i++) {
            box[i] = part.getInteger("bBox0min" + AXES[i]);
            box[i + 3] = part.getInteger("bBox0max" + AXES[i]);
        }
        return box;
    }

    static boolean apply(NBTTagCompound source, NBTTagCompound out, int code) {
        List<int[]> boxes = new ArrayList<>();
        int count = source.getInteger("tilesCount");
        for (int i = 0; i < count; i++) {
            var part = source.getCompoundTag("t" + i);
            if (!simple(part)) return false;
            boxes.add(box(part));
        }
        var result = rotate(boxes, code);
        if (result == null) return false;
        int n = 0;
        for (var box : result) {
            var part = (NBTTagCompound) source.getCompoundTag("t" + box[6]).copy();
            writeBox(part, box);
            out.setTag("t" + n++, part);
        }
        out.setInteger("tilesCount", n);
        return true;
    }

    static void writeBox(NBTTagCompound part, int[] box) {
        for (int i = 0; i < 3; i++) {
            part.setInteger("bBox0min" + AXES[i], box[i]);
            part.setInteger("bBox0max" + AXES[i], box[i + 3]);
            part.setInteger("cVec" + "xyz".charAt(i), box[i]);
        }
    }

    static List<int[]> rotate(List<int[]> boxes, int code) {
        if (boxes.isEmpty() || boxes.size() > 4096) return null;
        int[] source = new int[4096], grid = new int[4096];
        for (int id = 0; id < boxes.size(); id++) {
            var b = boxes.get(id);
            for (int i = 0; i < 3; i++) if (b[i] < 0 || b[i + 3] > 16 || b[i] >= b[i + 3]) return null;
            for (int z = b[2]; z < b[5]; z++)
                for (int y = b[1]; y < b[4]; y++)
                    for (int x = b[0]; x < b[3]; x++) {
                        int cell = x + 16 * y + 256 * z;
                        if (source[cell] != 0) return null;
                        source[cell] = id + 1;
                    }
        }
        var m = TileTransform.rotation(code);
        var sign = TileTransform.mirrors(code);
        boolean[] seen = new boolean[boxes.size() + 1];
        for (int i = 0; i < 4096; i++) {
            float x = (i & 15) - 7.5f, y = ((i >> 4) & 15) - 7.5f, z = (i >> 8) - 7.5f;
            int a = (int) Math.floor(8 + sign.x() * (x * m.r00() + y * m.r10() + z * m.r20()));
            int b = (int) Math.floor(8 + sign.y() * (x * m.r01() + y * m.r11() + z * m.r21()));
            int c = (int) Math.floor(8 + sign.z() * (x * m.r02() + y * m.r12() + z * m.r22()));
            if ((a | b | c) >>> 4 != 0) continue;
            grid[i] = source[a + 16 * b + 256 * c];
            seen[grid[i]] = true;
        }
        // Never silently drop a small detail. Fall back to the supported quarter turn.
        for (int i = 1; i < seen.length; i++) if (!seen[i]) return null;
        return merge(grid);
    }

    private static List<int[]> merge(int[] grid) {
        List<int[]> result = new ArrayList<>();
        for (int i = 0; i < 4096; i++) {
            int id = grid[i];
            if (id == 0) continue;
            int x = i & 15, y = (i >> 4) & 15, z = i >> 8;
            int a = x + 1, b = y + 1, c = z + 1;
            while (a < 16 && grid[i + a - x] == id) a++;
            rows:
            while (b < 16) {
                for (int dx = x; dx < a; dx++) if (grid[dx + 16 * b + 256 * z] != id) break rows;
                b++;
            }
            layers:
            while (c < 16) {
                for (int dy = y; dy < b; dy++)
                    for (int dx = x; dx < a; dx++) if (grid[dx + 16 * dy + 256 * c] != id) break layers;
                c++;
            }
            for (int dz = z; dz < c; dz++)
                for (int dy = y; dy < b; dy++)
                    java.util.Arrays.fill(grid, 256 * dz + 16 * dy + x, 256 * dz + 16 * dy + a, 0);
            result.add(new int[] {x, y, z, a, b, c, id - 1});
        }
        return result;
    }
}

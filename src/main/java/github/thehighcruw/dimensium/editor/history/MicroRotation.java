/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;

/**
 * Rasterize boxes and clipped surfaces together so that adjacent materials never claim the same cell.
 * LittleTiles 1.7.15 reads bBox0 only. Emit one independent tile for each merged box.
 */
final class MicroRotation {

    private MicroRotation() {}

    private static final String[] AXES = {"X", "Y", "Z"};

    static boolean supported(NBTTagCompound part) {
        return part.getInteger("bSize") == 1 && (!part.hasKey("cutoutType") || part.hasKey("cutoutType", 1));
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
        var result = rotate(source, code, false);
        if (result == null) return false;
        int n = 0;
        for (var box : result) {
            var part =
                    (NBTTagCompound) source.getCompoundTag("t" + box.source()).copy();
            box.write(part);
            out.setTag("t" + n++, part);
        }
        out.setInteger("tilesCount", n);
        return true;
    }

    static List<LittleDeformation> rotate(NBTTagCompound source, int code, boolean linked) {
        int count = source.getInteger("tilesCount");
        if (count < 1 || count > 4096) return null;
        List<int[]> boxes = new ArrayList<>(count);
        List<LittleMesh> cuts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            var part = source.getCompoundTag("t" + i);
            if ((!linked && part.getBoolean("isStructure")) || !supported(part)) return null;
            boxes.add(box(part));
            cuts.add(LittleMesh.read(part));
        }
        return rotate(boxes, cuts, code);
    }

    static void writeBox(NBTTagCompound part, int[] box) {
        if (part.hasKey("cutoutType")) {
            for (Object key : new ArrayList<>(part.func_150296_c()))
                if (key.toString().startsWith("cutout")) part.removeTag(key.toString());
        }
        for (int i = 0; i < 3; i++) {
            part.setInteger("bBox0min" + AXES[i], box[i]);
            part.setInteger("bBox0max" + AXES[i], box[i + 3]);
            part.setInteger("cVec" + "xyz".charAt(i), box[i]);
        }
    }

    static List<LittleDeformation> rotate(List<int[]> boxes, List<LittleMesh> cuts, int code) {
        if (boxes.isEmpty() || boxes.size() > 4096) return null;
        // A scale-only operation may carry a detailed code for an exact rotation. Keep the
        // original cutout parameters on the ordinary orthogonal placement path.
        if ((code & (127 | 127 << 9 | 127 << 18)) == 0) return null;
        var nativeParts = LittleDeformation.nativeParts(boxes, cuts, code);
        if (nativeParts != null) return nativeParts;
        int[] source = new int[4096], grid = new int[4096];
        for (int id = 0; id < boxes.size(); id++) {
            var b = boxes.get(id);
            for (int i = 0; i < 3; i++) if (b[i] < 0 || b[i + 3] > 16 || b[i] >= b[i + 3]) return null;
            if (cuts.get(id) != null) continue;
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
        for (int id = 1; id < seen.length; id++) {
            var cut = cuts.get(id - 1);
            if (cut == null) continue;
            cut.prepare(boxes.get(id - 1));
            if (!LittleMesh.rasterize(cut.triangles(), m, sign, grid, id)) return null;
            seen[id] = true;
        }
        // Inverse sampling can miss a thin strip entirely. Project just the missed parts
        // back onto the host, without overwriting any other material. Bound work to 16³ cells.
        for (int id = 1; id < seen.length; id++) {
            if (seen[id]) continue;
            int[] box = boxes.get(id - 1);
            for (int z = box[2]; z < box[5]; z++)
                for (int y = box[1]; y < box[4]; y++)
                    for (int x = box[0]; x < box[3]; x++) {
                        float a = (x - 7.5f) * sign.x(), b = (y - 7.5f) * sign.y(), c = (z - 7.5f) * sign.z();
                        int u = pixel(a * m.r00() + b * m.r01() + c * m.r02());
                        int v = pixel(a * m.r10() + b * m.r11() + c * m.r12());
                        int w = pixel(a * m.r20() + b * m.r21() + c * m.r22());
                        int cell = u + 16 * v + 256 * w;
                        if (grid[cell] != 0) continue;
                        grid[cell] = id;
                        seen[id] = true;
                    }
            if (!seen[id]) return null;
        }
        var merged = merge(grid);
        var result = new ArrayList<LittleDeformation>(merged.size());
        for (int[] b : merged) result.add(new LittleDeformation(b, null, b[6]));
        return result;
    }

    private static int pixel(float offset) {
        return Math.max(0, Math.min(15, Math.round(offset + 7.5f)));
    }

    static List<int[]> merge(int[] grid) {
        return merge(grid, 16);
    }

    static List<int[]> merge(int[] grid, int size) {
        int layer = size * size;
        List<int[]> result = new ArrayList<>();
        for (int i = 0; i < grid.length; i++) {
            int id = grid[i];
            if (id == 0) continue;
            int x = i % size, y = (i / size) % size, z = i / layer;
            int a = x + 1, b = y + 1, c = z + 1;
            while (a < size && grid[i + a - x] == id) a++;
            rows:
            while (b < size) {
                for (int dx = x; dx < a; dx++) if (grid[dx + size * b + layer * z] != id) break rows;
                b++;
            }
            layers:
            while (c < size) {
                for (int dy = y; dy < b; dy++)
                    for (int dx = x; dx < a; dx++) if (grid[dx + size * dy + layer * c] != id) break layers;
                c++;
            }
            for (int dz = z; dz < c; dz++)
                for (int dy = y; dy < b; dy++)
                    java.util.Arrays.fill(grid, layer * dz + size * dy + x, layer * dz + size * dy + a, 0);
            result.add(new int[] {x, y, z, a, b, c, id - 1});
        }
        return result;
    }
}

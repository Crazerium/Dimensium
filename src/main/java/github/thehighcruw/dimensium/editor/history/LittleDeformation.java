/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;

/** Native LittleTiles 1.7.15 deformed boxes keep flat, oblique faces instead of a staircase of cubes. */
@Desugar
record LittleDeformation(int[] bounds, NBTTagCompound shape, int source) {

    private static final String[] AXES = {"X", "Y", "Z"};
    private static final byte DEFORMED = 12;

    // Clip boxes can collide even where the visible surfaces do not. In this case the whole
    // host must go through the shared occupancy grid so that different materials never overlap.
    static List<LittleDeformation> nativeParts(List<int[]> boxes, List<LittleMesh> meshes, int code) {
        var occupied = new java.util.BitSet();
        List<LittleDeformation> result = new ArrayList<>(boxes.size());
        for (int i = 0; i < boxes.size(); i++) {
            var part = rotate(boxes.get(i), meshes.get(i), code, i);
            if (part == null) return null;
            int[] p = part.bounds;
            for (int z = p[2]; z < p[5]; z++)
                for (int y = p[1]; y < p[4]; y++) {
                    int offset = z * 256 + y * 16;
                    int next = occupied.nextSetBit(offset + p[0]);
                    if (next >= 0 && next < offset + p[3]) return null;
                    occupied.set(offset + p[0], offset + p[3]);
                }
            result.add(part);
        }
        return result;
    }

    // The native renderer normalizes the original corners before applying orientation and size.
    private static double[][] oriented(NBTTagCompound tag, int[] box) {
        var transform = LittleCutout.orientation(tag.getByte("cutoutOrientation"));
        if (transform == null) return null;
        int[][] raw = new int[8][3];
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int i = 0; i < 8; i++) {
            for (int axis = 0; axis < 3; axis++) {
                String key = "cutoutCorner" + i + AXES[axis];
                if (!tag.hasKey(key, 3)) return null;
                raw[i][axis] = tag.getInteger(key);
                if (raw[i][axis] == Integer.MIN_VALUE) return null;
            }
            raw[i] = transform.map(raw[i], 0);
            for (int axis = 0; axis < 3; axis++) {
                low[axis] = Math.min(low[axis], raw[i][axis]);
                high[axis] = Math.max(high[axis], raw[i][axis]);
            }
        }
        var result = new double[8][3];
        for (int i = 0; i < 8; i++)
            for (int j = 0; j < 3; j++) {
                if (high[j] <= low[j]) return null;
                double unit = ((double) raw[i][j] - low[j]) / ((double) high[j] - low[j]);
                result[i][j] = box[j] + unit * (box[j + 3] - box[j]);
            }
        return result;
    }

    private static LittleDeformation rotate(int[] box, LittleMesh mesh, int code, int source) {
        NBTTagCompound tag = mesh == null ? null : mesh.deformation();
        if (mesh != null
                && (tag == null
                        || tag.getByte("cutoutType") != DEFORMED
                        || !tag.hasKey("cutoutOrientation", 1)
                        || tag.hasKey("cutoutFurtherShapes")
                        || tag.getBoolean("cutoutInverted"))) return null;
        for (int i = 0; i < 3; i++) {
            if (box[i] < 0 || box[i + 3] > 16 || box[i] >= box[i + 3]) return null;
            if (tag != null
                    && (tag.getInteger("cutoutSize" + AXES[i]) != box[i + 3] - box[i]
                            || tag.getInteger("cutoutPos" + AXES[i]) != 0)) return null;
        }
        var m = TileTransform.rotation(code);
        var sign = TileTransform.mirrors(code);
        int flip = sign.x() * sign.y() * sign.z() < 0 ? 1 : 0;
        var original = tag == null ? null : oriented(tag, box);
        if (tag != null && original == null) return null;
        if (tag != null && tag.getByte("cutoutOrientation") >= 24) flip ^= 1;
        int[][] points = new int[8][3];
        int[] limits = {16, 16, 16, 0, 0, 0};
        for (int corner = 0; corner < 8; corner++) {
            int[] p = points[corner ^ flip];
            double x = ((original == null ? box[3 * (corner & 1)] : original[corner][0]) - 8) * sign.x();
            double y = ((original == null ? box[1 + 3 * ((corner >> 1) & 1)] : original[corner][1]) - 8) * sign.y();
            double z = ((original == null ? box[2 + 3 * (corner >> 2)] : original[corner][2]) - 8) * sign.z();
            p[0] = (int) Math.round(8 + m.r00() * x + m.r01() * y + m.r02() * z);
            p[1] = (int) Math.round(8 + m.r10() * x + m.r11() * y + m.r12() * z);
            p[2] = (int) Math.round(8 + m.r20() * x + m.r21() * y + m.r22() * z);
            for (int i = 0; i < 3; i++) {
                if (p[i] < 0 || p[i] > 16) return null;
                limits[i] = Math.min(limits[i], p[i]);
                limits[i + 3] = Math.max(limits[i + 3], p[i]);
            }
        }
        // Reject collapsed or folded corners after rounding onto the native integer lattice.
        for (int i = 0; i < 8; i++) {
            var a = edge(points, i, 1);
            var b = edge(points, i, 2);
            var c = edge(points, i, 4);
            int volume = a[0] * (b[1] * c[2] - b[2] * c[1])
                    + a[1] * (b[2] * c[0] - b[0] * c[2])
                    + a[2] * (b[0] * c[1] - b[1] * c[0]);
            if (volume <= 0) return null;
        }
        var data = new NBTTagCompound();
        data.setByte("cutoutType", DEFORMED);
        data.setByte("cutoutOrientation", (byte) 0);
        for (int i = 0; i < 3; i++) {
            data.setInteger("cutoutSize" + AXES[i], limits[i + 3] - limits[i]);
            data.setInteger("cutoutPos" + AXES[i], 0);
            for (int j = 0; j < 8; j++) data.setInteger("cutoutCorner" + j + AXES[i], points[j][i] - limits[i]);
        }
        return new LittleDeformation(limits, data, source);
    }

    private static int[] edge(int[][] points, int index, int bit) {
        int[] a = points[index & ~bit], b = points[index | bit];
        return new int[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
    }

    void write(NBTTagCompound part) {
        MicroRotation.writeBox(part, bounds);
        if (shape == null) return;
        for (Object key : shape.func_150296_c())
            part.setTag(key.toString(), shape.getTag(key.toString()).copy());
    }
}

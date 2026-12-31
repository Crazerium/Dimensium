/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.NBTTagCompound;

/** Signed axis permutations. Coordinates inside a block have 16 subdivisions in LittleTiles 1.7. */
public final class TileTransform {

    private static final int[][] PERMUTATIONS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
    private static final int[][] DIRECTIONS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    private static final int[][] SIDES = {{0, 0, 0}, {180, 0, 0}, {90, 0, 0}, {-90, 180, 0}, {0, 90, -90}, {0, -90, 90}
    };
    private final int[] axes;
    private final int signs;

    TileTransform(int code) {
        if (code < 0 || code >= 48) throw new IllegalArgumentException("Invalid tile transform");
        axes = PERMUTATIONS[code / 8];
        signs = code % 8;
    }

    /** 48 represents an unsupported non-grid rotation. Reject the operation before touching the world. */
    public static int encode(Mat3DFloat rotation, Vec3DFloat scale) {
        if (Math.abs(scale.x()) != 1 || Math.abs(scale.y()) != 1 || Math.abs(scale.z()) != 1) return 48;
        Mat3DFloat m = rotation == null ? Mat3DFloat.IDENTITY : rotation;
        float[][] rows = {{m.r00(), m.r01(), m.r02()}, {m.r10(), m.r11(), m.r12()}, {m.r20(), m.r21(), m.r22()}};
        float[] size = {scale.x(), scale.y(), scale.z()};
        for (int p = 0; p < PERMUTATIONS.length; p++) {
            int flags = 0;
            int axis = 0;
            for (; axis < 3; axis++) {
                int source = PERMUTATIONS[p][axis];
                float component = rows[axis][source];
                if (!(Math.abs(component) > .999999f)) break;
                if (component * size[source] < 0) flags |= 1 << axis;
            }
            if (axis == 3) return p * 8 + flags;
        }
        return 48;
    }

    /** Closest signed cube rotation for data which has only discrete orientation states. */
    public static int nearest(Mat3DFloat rotation, Vec3DFloat scale) {
        Mat3DFloat m = rotation == null ? Mat3DFloat.IDENTITY : rotation;
        float[][] rows = {{m.r00(), m.r01(), m.r02()}, {m.r10(), m.r11(), m.r12()}, {m.r20(), m.r21(), m.r22()}};
        float[] signs = {Math.signum(scale.x()), Math.signum(scale.y()), Math.signum(scale.z())};
        boolean mirror = signs[0] * signs[1] * signs[2] < 0;
        int best = 0;
        float score = Float.NEGATIVE_INFINITY;
        for (int code = 0; code < 48; code++) {
            TileTransform candidate = new TileTransform(code);
            if (candidate.reflected() != mirror) continue;
            float dot = 0;
            for (int i = 0; i < 3; i++) {
                int j = candidate.axes[i];
                dot += rows[i][j] * signs[j] * (candidate.negative(i) ? -1 : 1);
            }
            if (dot > score) {
                score = dot;
                best = code;
            }
        }
        return best;
    }

    /** Resampling may duplicate a captured cell but must never silently discard one on a move. */
    // Marker bit, three mirror flags and three 9-bit angles. Quarter turns keep their legacy codes.
    public static boolean detailed(int code) {
        return code >>> 30 == 1;
    }

    private static int angle(float degrees) {
        return Math.round(degrees * (512f / 360f)) & 511;
    }

    /** A world-axis reflection changes rows, while a local reflection changes columns. */
    public static Mat3DFloat orientation(Mat3DFloat rotation, Vec3DFloat scale, boolean world) {
        if (!world || (scale.x() >= 0 && scale.y() >= 0 && scale.z() >= 0)) return rotation;
        var signs = new Mat3DFloat(
                Math.signum(scale.x()), 0, 0, 0, Math.signum(scale.y()), 0, 0, 0, Math.signum(scale.z()));
        return rotation == null ? signs : signs.mul(rotation);
    }

    public static int placement(Mat3DFloat m, Vec3DFloat scale) {
        var signs = Vec3DFloat.from(Math.signum(scale.x()), Math.signum(scale.y()), Math.signum(scale.z()));
        int exact = encode(m, signs);
        if (exact < 48) return exact;
        return precise(m, scale);
    }

    /** Mark non-unit stamp scales as approximate even for an axis-aligned rotation. */
    public static int stamp(Mat3DFloat rotation, Vec3DFloat scale) {
        int exact = encode(rotation, scale);
        return exact < 48 ? exact : precise(rotation, scale);
    }

    /** Compose a world-space rotation or mirror with an existing pipeline material. */
    public static int compose(int code, Mat3DFloat after, int flip) {
        if (after == null && !detailed(code)) return code ^ flip;
        Mat3DFloat matrix;
        boolean reverse;
        if (detailed(code)) {
            var scale = mirrors(code);
            matrix = rotation(code).mul(new Mat3DFloat(scale.x(), 0, 0, 0, scale.y(), 0, 0, 0, scale.z()));
            reverse = scale.x() * scale.y() * scale.z() < 0;
        } else {
            var old = new TileTransform(code);
            int[] x = old.map(DIRECTIONS[5], 0), y = old.map(DIRECTIONS[1], 0), z = old.map(DIRECTIONS[3], 0);
            matrix = new Mat3DFloat(x[0], y[0], z[0], x[1], y[1], z[1], x[2], y[2], z[2]);
            reverse = old.reflected();
        }
        if (after != null) matrix = after.mul(matrix);
        if (flip != 0) {
            matrix = new Mat3DFloat(
                            (flip & 1) == 0 ? 1 : -1,
                            0,
                            0,
                            0,
                            (flip & 2) == 0 ? 1 : -1,
                            0,
                            0,
                            0,
                            (flip & 4) == 0 ? 1 : -1)
                    .mul(matrix);
            reverse ^= (Integer.bitCount(flip) & 1) != 0;
        }
        if (reverse) matrix = matrix.mul(new Mat3DFloat(-1, 0, 0, 0, 1, 0, 0, 0, 1));
        return stamp(matrix, reverse ? Vec3DFloat.from(-1, 1, 1) : Vec3DFloat.ONE);
    }

    public static boolean requiresApproval(int[] op) {
        return op.length > 6 && detailed(op[6]);
    }

    public static int precise(Mat3DFloat m, Vec3DFloat scale) {
        // Euler angles encode proper rotations only. Move an odd world reflection to the local mirror bits.
        if (m == null) m = Mat3DFloat.IDENTITY;
        var x = Vec3DFloat.from(m.r00(), m.r10(), m.r20());
        var y = Vec3DFloat.from(m.r01(), m.r11(), m.r21());
        var z = Vec3DFloat.from(m.r02(), m.r12(), m.r22());
        if (x.cross(y).dot(z) < 0) {
            m = m.mul(new Mat3DFloat(-1, 0, 0, 0, 1, 0, 0, 0, 1));
            scale = Vec3DFloat.from(-scale.x(), scale.y(), scale.z());
        }
        var a = m.toEulerDeg();
        return 1 << 30
                | (scale.x() < 0 ? 1 << 27 : 0)
                | (scale.y() < 0 ? 1 << 28 : 0)
                | (scale.z() < 0 ? 1 << 29 : 0)
                | angle(a.x())
                | angle(a.y()) << 9
                | angle(a.z()) << 18;
    }

    static Mat3DFloat rotation(int code) {
        float step = 360f / 512;
        return Mat3DFloat.fromEulerDeg((code & 511) * step, ((code >>> 9) & 511) * step, ((code >>> 18) & 511) * step);
    }

    static Vec3DFloat mirrors(int code) {
        return Vec3DFloat.from(
                (code & (1 << 27)) == 0 ? 1 : -1, (code & (1 << 28)) == 0 ? 1 : -1, (code & (1 << 29)) == 0 ? 1 : -1);
    }

    static int orthogonal(int code) {
        return detailed(code) ? nearest(rotation(code), mirrors(code)) : code;
    }

    public static boolean validHandles(Set<Integer> source, List<int[]> ops, boolean exact, boolean approximate) {
        Set<Integer> seen = new HashSet<>();
        Set<Long> copies = new HashSet<>();
        for (int[] op : ops) {
            if (op.length < 6 || (op.length > 6 && TileMaterial.generated(op[6]))) continue;
            if (!source.contains(op[5]) || (op.length > 6 && (op[6] < 0 || op[6] >= 48 && !detailed(op[6]))))
                return false;
            if (op.length == 8) {
                if (op[7] <= 0) return false;
                if (!approximate && !copies.add(((long) op[7] << 32) | (op[5] & 0xffffffffL))) return false;
            } else if (!seen.add(op[5]) && !approximate) return false;
        }
        return seen.size() == source.size() && (source.isEmpty() || exact || approximate);
    }

    public static int[] operation(int[] op, int code) {
        if (code == 0 || op.length < 6) return op;
        return new int[] {op[0], op[1], op[2], op[3], op[4], op[5], code};
    }

    boolean negative(int axis) {
        return (signs & (1 << axis)) != 0;
    }

    int[] map(int[] point, int mirror) {
        int[] out = new int[3];
        for (int a = 0; a < 3; a++) out[a] = negative(a) ? mirror - point[axes[a]] : point[axes[a]];
        return out;
    }

    int axis(int source) {
        for (int i = 0; i < 3; i++) if (axes[i] == source) return i;
        throw new IllegalArgumentException("Invalid source axis");
    }

    int facing(int side) {
        if (side < 0 || side >= 6) throw new IllegalArgumentException("Invalid side");
        int[] target = map(DIRECTIONS[side], 0);
        for (int i = 0; i < 6; i++) if (java.util.Arrays.equals(target, DIRECTIONS[i])) return i;
        throw new IllegalArgumentException("Invalid direction");
    }

    int sides(int mask) {
        int result = mask & ~63;
        for (int i = 0; i < 6; i++) if ((mask & (1 << i)) != 0) result |= 1 << facing(i);
        return result;
    }

    boolean reflected() {
        int parity = Integer.bitCount(signs);
        for (int a = 0; a < 3; a++) for (int b = a + 1; b < 3; b++) if (axes[a] > axes[b]) parity++;
        return (parity & 1) != 0;
    }

    private static final int[][] ORIENTATIONS = new int[24][3];

    static {
        // ArchitectureCraft Matrix3.sideRotations[side] * turnRotations[turn].
        for (int i = 0; i < 24; i++) {
            int[] angles = SIDES[i / 4];
            Mat3DFloat m = Mat3DFloat.fromEulerDeg(angles[0], 0, angles[2])
                    .mul(Mat3DFloat.fromEulerDeg(0, angles[1] + 90 * (i % 4), 0));
            TileTransform rotation = new TileTransform(encode(m, Vec3DFloat.ONE));
            for (int j = 0; j < 3; j++) ORIENTATIONS[i][j] = rotation.facing(new int[] {5, 1, 3}[j]);
        }
    }

    void architecture(NBTTagCompound tag) {
        int side = tag.getByte("side"), turn = tag.getByte("turn");
        if (side < 0 || side >= 6 || turn < 0 || turn >= 4)
            throw new IllegalArgumentException("Invalid shape orientation");
        int[] current = ORIENTATIONS[4 * side + turn];
        int[] target = {facing(current[0]), facing(current[1]), facing(current[2])};
        // ArchitectureCraft stores proper rotations only. Reflect the local offset as well.
        if (reflected()) {
            target[0] ^= 1;
            if (tag.hasKey("offsetX")) tag.setByte("offsetX", (byte) -tag.getByte("offsetX"));
        }
        for (int i = 0; i < 24; i++)
            if (java.util.Arrays.equals(target, ORIENTATIONS[i])) {
                tag.setByte("side", (byte) (i / 4));
                tag.setByte("turn", (byte) (i % 4));
                if (tag.hasKey("Disconnected")) tag.setInteger("Disconnected", sides(tag.getInteger("Disconnected")));
                return;
            }
        throw new IllegalArgumentException("Unrepresentable shape orientation");
    }
}

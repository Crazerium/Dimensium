/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;

/** Geometry only. LittleTiles 1.7.15 initializes these mesh templates during common mod initialization. */
public final class LittleMesh {

    @Desugar
    public record Vertex(double x, double y, double z, double textureU, double textureV) {

        public Vertex(double x, double y, double z) {
            this(x, y, z, Double.NaN, Double.NaN);
        }

        Vertex rotate(Mat3DFloat m, Vec3DFloat sign) {
            double u = (x - .5) * sign.x(), v = (y - .5) * sign.y(), w = (z - .5) * sign.z();
            return new Vertex(
                    .5 + m.r00() * u + m.r01() * v + m.r02() * w,
                    .5 + m.r10() * u + m.r11() * v + m.r12() * w,
                    .5 + m.r20() * u + m.r21() * v + m.r22() * w,
                    textureU,
                    textureV);
        }

        public double depth() {
            return x + y + z;
        }

        public double u(int side) {
            if (Double.isFinite(textureU)) return textureU;
            return switch (side) {
                case 0, 1, 3 -> x;
                case 2 -> 1 - x;
                case 4 -> z;
                default -> 1 - z;
            };
        }

        public double v(int side) {
            if (Double.isFinite(textureV)) return textureV;
            return side < 2 ? z : 1 - y;
        }
    }

    @Desugar
    public record Triangle(Vertex a, Vertex b, Vertex c, int side) {

        public double depth() {
            return a.depth() + b.depth() + c.depth();
        }

        public Vertex vertex(int index) {
            return index == 0 ? a : index == 1 ? b : c;
        }

        public static Triangle of(Vertex a, Vertex b, Vertex c) {
            double ux = b.x - a.x, uy = b.y - a.y, uz = b.z - a.z;
            double vx = c.x - a.x, vy = c.y - a.y, vz = c.z - a.z;
            double x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx;
            if (x * x + y * y + z * z < 1e-20) return null;
            int side;
            if (Math.abs(y) >= Math.max(Math.abs(x), Math.abs(z))) side = y < 0 ? 0 : 1;
            else if (Math.abs(z) >= Math.abs(x)) side = z < 0 ? 2 : 3;
            else side = x < 0 ? 4 : 5;
            return new Triangle(a, b, c, side);
        }
    }

    private final NBTTagCompound shape;
    private volatile List<Triangle> triangles;

    private LittleMesh(NBTTagCompound shape) {
        this.shape = shape;
    }

    static LittleMesh read(NBTTagCompound part) {
        if (!part.hasKey("cutoutType", 1)) return null;
        var shape = new NBTTagCompound();
        for (Object key : part.func_150296_c()) {
            String name = key.toString();
            if (name.startsWith("cutout")) shape.setTag(name, part.getTag(name).copy());
        }
        return new LittleMesh(shape);
    }

    /** A client renderer can supply an already oriented mesh without a LittleTiles tag. */
    public static LittleMesh surface(List<Triangle> faces) {
        var result = new LittleMesh(null);
        var sorted = new ArrayList<>(faces);
        sorted.sort(java.util.Comparator.comparingDouble(Triangle::depth));
        result.triangles = Collections.unmodifiableList(sorted);
        return result;
    }

    NBTTagCompound deformation() {
        return shape;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LittleMesh mesh
                && (shape == null ? mesh.shape == null && triangles.equals(mesh.triangles) : shape.equals(mesh.shape));
    }

    @Override
    public int hashCode() {
        return shape == null ? triangles.hashCode() : shape.hashCode();
    }

    LittleMesh turn(int[] box, TileTransform transform) {
        if (shape == null) return null;
        var tag = (NBTTagCompound) shape.copy();
        try {
            LittleCutout.turn(tag, new int[] {box[0], box[1], box[2]}, new int[] {box[3], box[4], box[5]}, transform);
            return new LittleMesh(tag);
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return null;
        }
    }

    /** MiEx's legacy block models accept cuboids. Measure how much of each voxel the mesh fills. */
    static List<int[]> voxelize(List<Triangle> faces) {
        return voxelize(faces, 16);
    }

    static List<int[]> voxelize(List<Triangle> faces, int size) {
        if (size != 16 && size != 32) throw new IllegalArgumentException("Invalid mesh grid");
        int[] grid = new int[size * size * size];
        fill(faces, grid, 1, size);
        return MicroRotation.merge(grid, size);
    }

    /** Rotate the actual clipped surface before sampling. The same calculation runs for preview and placement. */
    static boolean rasterize(List<Triangle> triangles, Mat3DFloat m, Vec3DFloat sign, int[] grid, int id) {
        List<Triangle> faces = new ArrayList<>(triangles.size());
        for (var f : triangles) {
            var face = Triangle.of(f.a.rotate(m, sign), f.b.rotate(m, sign), f.c.rotate(m, sign));
            if (face != null) faces.add(face);
        }
        if (fill(faces, grid, id, 16)) return true;
        // A narrow cut can fall entirely outside the host after rotation. Project each face onto the
        // host boundary, including the spans between its vertices, instead of keeping a single dot.
        boolean any = false;
        for (var f : faces) {
            int steps = 1;
            for (int j = 0; j < 3; j++) {
                Vertex a = f.vertex(j), b = f.vertex((j + 1) % 3);
                double extent = Math.max(Math.abs(a.x - b.x), Math.max(Math.abs(a.y - b.y), Math.abs(a.z - b.z)));
                steps = Math.max(steps, Math.min(32, (int) Math.ceil(extent * 16)));
            }
            for (int i = 0; i < steps; i++)
                for (int j = 0; j < steps - i; j++) {
                    double u = (i + 1d / 3) / steps, v = (j + 1d / 3) / steps, w = 1 - u - v;
                    int x = pixel(u * f.a.x + v * f.b.x + w * f.c.x);
                    int y = pixel(u * f.a.y + v * f.b.y + w * f.c.y);
                    int z = pixel(u * f.a.z + v * f.b.z + w * f.c.z);
                    int cell = x + 16 * y + 256 * z;
                    if (grid[cell] != 0) continue;
                    grid[cell] = id;
                    any = true;
                }
        }
        return any;
    }

    private static int pixel(double sum) {
        return Math.max(0, Math.min(15, (int) Math.floor(sum * 16)));
    }

    // Bin triangle crossings by sub-row once per Z slice. Four by four sub-rays
    // estimate the volume inside a cell. Keep a second disconnected, thin span
    // even if another, wider part of the same cut already filled some cells.
    private static boolean fill(List<Triangle> faces, int[] grid, int id, int size) {
        if (faces.isEmpty()) return false;
        int samples = size == 16 ? 4 : 2;
        int side = size * samples;
        boolean any = false;
        int[] counts = new int[side];
        double[][] hits = new double[side][8];
        double[] coverage = new double[size * size];
        int[] thin = new int[size * size];
        for (int z = 0; z < size; z++) {
            java.util.Arrays.fill(coverage, 0);
            for (int dz = 0; dz < samples; dz++) {
                java.util.Arrays.fill(counts, 0);
                double plane = (z * samples + dz + .500074) / side;
                for (var face : faces) {
                    var a = face.a;
                    var b = face.b;
                    var c = face.c;
                    if (plane < Math.min(a.z, Math.min(b.z, c.z)) || plane > Math.max(a.z, Math.max(b.z, c.z)))
                        continue;
                    double by = b.y - a.y, bz = b.z - a.z, cy = c.y - a.y, cz = c.z - a.z;
                    double det = by * cz - bz * cy;
                    if (Math.abs(det) < 1e-12) continue;
                    int first = Math.max(0, (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y)) * side));
                    int end = Math.min(side, (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y)) * side));
                    double v = plane - a.z;
                    for (int row = first; row < end; row++) {
                        double u = (row + .500026) / side - a.y;
                        double i = (u * cz - v * cy) / det, j = (v * by - u * bz) / det;
                        if (i < 0 || j < 0 || i + j > 1) continue;
                        if (counts[row] == hits[row].length)
                            hits[row] = java.util.Arrays.copyOf(hits[row], 2 * counts[row]);
                        hits[row][counts[row]++] = (a.x + i * (b.x - a.x) + j * (c.x - a.x)) * size;
                    }
                }
                for (int row = 0; row < side; row++) {
                    if (counts[row] < 2) continue;
                    var rowHits = hits[row];
                    java.util.Arrays.sort(rowHits, 0, counts[row]);
                    int start = (row / samples) * size;
                    for (int i = 1; i < counts[row]; i += 2) {
                        double low = Math.max(0, rowHits[i - 1]), high = Math.min(size, rowHits[i]);
                        if (high - low <= 1e-8) continue;
                        if (high - low < .75) thin[start + (int) ((low + high) * .5)]++;
                        for (int x = (int) low; x < high; x++)
                            coverage[start + x] += Math.min(x + 1, high) - Math.max(x, low);
                    }
                }
            }
            for (int i = 0; i < coverage.length; i++) {
                int cell = z * size * size + i;
                if ((coverage[i] >= .375 * samples * samples || thin[i] * 2 >= samples * samples) && grid[cell] == 0) {
                    grid[cell] = id;
                    any = true;
                }
            }
            java.util.Arrays.fill(thin, 0);
        }
        return any;
    }

    public List<Triangle> triangles() {
        return triangles == null ? Collections.emptyList() : triangles;
    }

    void prepare(int[] box) {
        if (triangles != null) return;
        try {
            if (Holder.API != null) triangles = Holder.API.build(box, shape);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            // Keep the clipped bounds when a renderer or a shape is unavailable.
        }
        if (triangles == null) triangles = Collections.emptyList();
    }

    private static final class Holder {

        private static final Api API = resolve();

        private static Api resolve() {
            try {
                return new Api();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
                return null;
            }
        }
    }

    private static final class Api {

        private static final String COMMON = "com.creativemd.littletiles.common.utils.";
        private static final String CLIENT = "com.creativemd.littletiles.client.util3d.";
        private final Constructor<?> bounds;
        private final Method load, mesh, faces;
        private final Method[] vertices = new Method[3];
        private final Field x, y, z;

        Api() throws ReflectiveOperationException {
            var box = Class.forName(COMMON + "small.LittleTileBox");
            var cutout = Class.forName(COMMON + "LittleTileCutoutInfo");
            var util = Class.forName(CLIENT + "Mesh3dUtil");
            var tri = Class.forName(CLIENT + "Triangle3d");
            bounds = box.getConstructor(int.class, int.class, int.class, int.class, int.class, int.class);
            load = cutout.getMethod("loadFromNBT", NBTTagCompound.class);
            mesh = util.getMethod("meshFromTile", box, cutout);
            faces = mesh.getReturnType().getMethod("getTriangles");
            for (int i = 0; i < 3; i++) vertices[i] = tri.getMethod("getP" + (i + 1));
            var v = vertices[0].getReturnType();
            x = v.getField("x");
            y = v.getField("y");
            z = v.getField("z");
        }

        private Vertex vertex(Object triangle, int n) throws ReflectiveOperationException {
            Object p = vertices[n].invoke(triangle);
            double a = x.getDouble(p), b = y.getDouble(p), c = z.getDouble(p);
            if (!Double.isFinite(a + b + c)
                    || Math.min(a, Math.min(b, c)) < -0.001
                    || Math.max(a, Math.max(b, c)) > 1.001) throw new IllegalArgumentException("Invalid cutout vertex");
            return new Vertex(a, b, c);
        }

        List<Triangle> build(int[] box, NBTTagCompound tag) throws ReflectiveOperationException {
            Object shape = load.invoke(null, tag);
            if (shape == null) return Collections.emptyList();
            var clip = bounds.newInstance(box[0], box[1], box[2], box[3], box[4], box[5]);
            var raw = (List<?>) faces.invoke(mesh.invoke(null, clip, shape));
            if (raw.size() > 8192) return Collections.emptyList();
            var out = new ArrayList<Triangle>(raw.size());
            for (Object face : raw) {
                var triangle = Triangle.of(vertex(face, 0), vertex(face, 1), vertex(face, 2));
                if (triangle != null) out.add(triangle);
            }
            out.sort(java.util.Comparator.comparingDouble(Triangle::depth));
            return Collections.unmodifiableList(out);
        }
    }
}

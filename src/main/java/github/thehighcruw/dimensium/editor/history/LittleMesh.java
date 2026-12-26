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
    public record Vertex(double x, double y, double z) {

        Vertex rotate(Mat3DFloat m, Vec3DFloat sign) {
            double u = (x - .5) * sign.x(), v = (y - .5) * sign.y(), w = (z - .5) * sign.z();
            return new Vertex(
                    .5 + m.r00() * u + m.r01() * v + m.r02() * w,
                    .5 + m.r10() * u + m.r11() * v + m.r12() * w,
                    .5 + m.r20() * u + m.r21() * v + m.r22() * w);
        }

        public double depth() {
            return x + y + z;
        }

        public double u(int side) {
            return switch (side) {
                case 0, 1, 3 -> x;
                case 2 -> 1 - x;
                case 4 -> z;
                default -> 1 - z;
            };
        }

        public double v(int side) {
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

        static Triangle of(Vertex a, Vertex b, Vertex c) {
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

    NBTTagCompound deformation() {
        return shape;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LittleMesh mesh && shape.equals(mesh.shape);
    }

    @Override
    public int hashCode() {
        return shape.hashCode();
    }

    LittleMesh turn(int[] box, TileTransform transform) {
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
        int[] grid = new int[4096];
        fill(faces, grid, 1);
        return MicroRotation.merge(grid);
    }

    /** Rotate the actual clipped surface before sampling. The same calculation runs for preview and placement. */
    static boolean rasterize(List<Triangle> triangles, Mat3DFloat m, Vec3DFloat sign, int[] grid, int id) {
        List<Triangle> faces = new ArrayList<>(triangles.size());
        for (var f : triangles) {
            var face = Triangle.of(f.a.rotate(m, sign), f.b.rotate(m, sign), f.c.rotate(m, sign));
            if (face != null) faces.add(face);
        }
        if (fill(faces, grid, id)) return true;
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

    private static boolean fill(List<Triangle> faces, int[] grid, int id) {
        boolean any = false;
        double[] hits = new double[faces.size()];
        // Four sub-rays per row and continuous X coverage avoid losing an entire thin face
        // between cell centres. Offset the two axes differently to avoid shared triangle edges.
        double[] coverage = new double[16];
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++) {
                java.util.Arrays.fill(coverage, 0);
                for (int sample = 0; sample < 4; sample++) {
                    int count = 0;
                    for (var face : faces) {
                        var a = face.a;
                        var b = face.b;
                        var c = face.c;
                        double u = (y + .250013 + .5 * (sample & 1)) / 16 - a.y,
                                v = (z + .250037 + .5 * (sample >> 1)) / 16 - a.z;
                        double by = b.y - a.y, bz = b.z - a.z, cy = c.y - a.y, cz = c.z - a.z;
                        double det = by * cz - bz * cy;
                        if (Math.abs(det) < 1e-12) continue;
                        double i = (u * cz - v * cy) / det, j = (v * by - u * bz) / det;
                        if (i >= 0 && j >= 0 && i + j <= 1) hits[count++] = a.x + i * (b.x - a.x) + j * (c.x - a.x);
                    }
                    java.util.Arrays.sort(hits, 0, count);
                    for (int i = 1; i < count; i += 2) {
                        double low = hits[i - 1] * 16, high = hits[i] * 16;
                        for (int x = Math.max(0, (int) Math.floor(low)); x < 16 && x < high; x++)
                            coverage[x] += Math.min(x + 1, high) - Math.max(x, low);
                    }
                }
                for (int x = 0; x < 16; x++) {
                    int cell = x + 16 * y + 256 * z;
                    if (coverage[x] >= 1.5 && grid[cell] == 0) {
                        grid[cell] = id;
                        any = true;
                    }
                }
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

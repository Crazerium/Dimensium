/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.editor.history.LittleMesh;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Triangle;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** Collect the optional ArchitectureCraft renderer's transformed vertices without touching OpenGL. */
final class ArchitectureGeometry implements InvocationHandler {

    private final List<Triangle> triangles = new ArrayList<>();
    private final List<Triangle> inlay = new ArrayList<>();
    private Object textures;
    private boolean secondary, projected, flipBottom;
    private int facing = -1;
    private Method direction;

    // ArchitectureCraft uses the face normal before triangulation, including on sloping surfaces.
    static Vertex projected(double x, double y, double z, int side, boolean flipBottom) {
        double u =
                switch (side) {
                    case 0 -> flipBottom ? 1 - x : x;
                    case 2 -> 1 - x;
                    case 4 -> 1 - z;
                    case 5 -> z;
                    default -> x;
                };
        return new Vertex(x, y, z, u, side < 2 ? z : 1 - y);
    }

    private final Vertex[] vertices = new Vertex[4];
    private int size, expected;
    private Field x, y, z;

    private static Object material(Class<?> texture, boolean projected, String block, int meta) {
        return Proxy.newProxyInstance(texture.getClassLoader(), new Class<?>[] {texture}, (proxy, method, args) -> {
            return switch (method.getName()) {
                case "isSolid" -> true;
                case "isProjected" -> projected;
                case "baseBlock" -> net.minecraft.block.Block.getBlockFromName(block);
                case "baseMeta" -> meta;
                case "interpolateU", "interpolateV" -> args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> {
                    if (method.getReturnType() == texture) yield proxy;
                    if (method.getReturnType() == boolean.class) yield false;
                    if (method.getReturnType() == int.class) yield 0;
                    if (method.getReturnType() == double.class) yield 1d;
                    yield null;
                }
            };
        });
    }

    static ArchitectureGeometry render(
            Object kind, Object tile, Object transform, net.minecraft.nbt.NBTTagCompound shape) {
        try {
            var geometry = new ArchitectureGeometry();
            try {
                geometry.flipBottom = Class.forName("gcewing.architecture.ArchitectureCraftClient")
                        .getField("enabledHodgepodgeBottomFaceUVFix")
                        .getBoolean(null);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // Older versions use unmirrored bottom UVs.
            }
            Class<?> texture = Class.forName("gcewing.architecture.client.render.ITexture");
            Class<?> target = Class.forName("gcewing.architecture.client.render.target.IRenderTarget");
            var out = Proxy.newProxyInstance(target.getClassLoader(), new Class<?>[] {target}, geometry);
            Object textures = Array.newInstance(texture, 4);
            geometry.textures = textures;
            // ShapeRenderDispatch uses pairs of ordinary and projected textures for each material.
            var kindClass = Class.forName("gcewing.architecture.common.shape.ShapeKind");
            var other = shape.getString("Name2");
            boolean hasOther = !other.isEmpty() && !other.equals("minecraft:air");
            boolean fallback = !hasOther
                    && (boolean) kindClass.getMethod("secondaryDefaultsToBase").invoke(kind);
            for (int i = 0; i < 2; i++) {
                var base = material(texture, i == 1, shape.getString("BaseName"), shape.getInteger("BaseData"));
                Array.set(textures, i, base);
                if (hasOther) Array.set(textures, i + 2, material(texture, i == 1, other, shape.getInteger("Data2")));
                else if (fallback) Array.set(textures, i + 2, base);
            }
            kindClass
                    .getMethod(
                            "renderShape",
                            tile.getClass(),
                            textures.getClass(),
                            target,
                            transform.getClass(),
                            boolean.class,
                            boolean.class)
                    .invoke(kind, tile, textures, out, transform, true, hasOther || fallback);
            return geometry.expected == 0 ? geometry : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws ReflectiveOperationException {
        switch (method.getName()) {
            case "isRenderingBreakEffects" -> {
                return false;
            }
            case "setNormal" -> {
                if (direction == null) direction = args[0].getClass().getMethod("facing");
                facing = ((Enum<?>) direction.invoke(args[0])).ordinal();
            }
            case "setTexture" -> {
                var value = args[0];
                projected = value != null && (value == Array.get(textures, 1) || value == Array.get(textures, 3));
                secondary = value != null
                        && value != Array.get(textures, 0)
                        && value != Array.get(textures, 1)
                        && (value == Array.get(textures, 2) || value == Array.get(textures, 3));
            }
            case "beginTriangle" -> begin(3);
            case "beginQuad" -> begin(4);
            case "addProjectedVertex", "addVertex" -> {
                Object p = args[0];
                if (x == null) {
                    x = p.getClass().getField("x");
                    y = p.getClass().getField("y");
                    z = p.getClass().getField("z");
                }
                int side = args.length == 2 && args[1] instanceof Enum<?> sideArg
                        ? sideArg.ordinal()
                        : projected ? facing : -1;
                if (side >= 0) vertex(projected(x.getDouble(p), y.getDouble(p), z.getDouble(p), side, flipBottom));
                else if (args.length == 3 && args[1] instanceof Double u && args[2] instanceof Double v) {
                    vertex(new Vertex(x.getDouble(p), y.getDouble(p), z.getDouble(p), u, v));
                } else vertex(new Vertex(x.getDouble(p), y.getDouble(p), z.getDouble(p)));
            }
            case "endFace" -> end();
            default -> {}
        }
        return null;
    }

    void begin(int count) {
        if (expected != 0 || (count != 3 && count != 4) || triangles.size() + inlay.size() >= 16384)
            throw new IllegalArgumentException("Invalid face");
        expected = count;
    }

    void vertex(Vertex p) {
        if (size >= expected || !Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z()))
            throw new IllegalArgumentException("Invalid vertex");
        vertices[size++] = p;
    }

    void end() {
        if (expected == 0 || size != expected) throw new IllegalArgumentException("Incomplete face");
        for (int i = 2; i < size; i++) {
            var face = Triangle.of(vertices[0], vertices[i - 1], vertices[i]);
            if (face != null) (secondary ? inlay : triangles).add(face);
        }
        expected = size = 0;
    }

    LittleMesh secondary() {
        return inlay.isEmpty() ? null : LittleMesh.surface(inlay);
    }

    LittleMesh finish() {
        return expected == 0 && !triangles.isEmpty() ? LittleMesh.surface(triangles) : null;
    }
}

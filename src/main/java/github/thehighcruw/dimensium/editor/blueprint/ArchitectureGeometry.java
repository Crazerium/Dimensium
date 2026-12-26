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
    private final Vertex[] vertices = new Vertex[4];
    private int size, expected;
    private Field x, y, z;

    static LittleMesh render(Object kind, Object tile, Object transform) {
        try {
            var geometry = new ArchitectureGeometry();
            Class<?> texture = Class.forName("gcewing.architecture.client.render.ITexture");
            Class<?> target = Class.forName("gcewing.architecture.client.render.target.IRenderTarget");
            var out = Proxy.newProxyInstance(target.getClassLoader(), new Class<?>[] {target}, geometry);
            Object textures = Array.newInstance(texture, 4);
            var plain = Proxy.newProxyInstance(
                    texture.getClassLoader(), new Class<?>[] {texture}, (proxy, method, args) -> {
                        if (method.getReturnType() == texture) return proxy;
                        if (method.getReturnType() == boolean.class)
                            return method.getName().equals("isSolid");
                        if (method.getReturnType() == int.class) return 0;
                        if (method.getReturnType() == double.class) return 1d;
                        return null;
                    });
            for (int i = 0; i < 4; i++) Array.set(textures, i, plain);
            Class.forName("gcewing.architecture.common.shape.ShapeKind")
                    .getMethod(
                            "renderShape",
                            tile.getClass(),
                            textures.getClass(),
                            target,
                            transform.getClass(),
                            boolean.class,
                            boolean.class)
                    .invoke(kind, tile, textures, out, transform, true, true);
            return geometry.finish();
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
            case "beginTriangle" -> begin(3);
            case "beginQuad" -> begin(4);
            case "addProjectedVertex", "addVertex" -> {
                Object p = args[0];
                if (x == null) {
                    x = p.getClass().getField("x");
                    y = p.getClass().getField("y");
                    z = p.getClass().getField("z");
                }
                vertex(new Vertex(x.getDouble(p), y.getDouble(p), z.getDouble(p)));
            }
            case "endFace" -> end();
            default -> {}
        }
        return null;
    }

    void begin(int count) {
        if (expected != 0 || (count != 3 && count != 4) || triangles.size() >= 16384)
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
            if (face != null) triangles.add(face);
        }
        expected = size = 0;
    }

    LittleMesh finish() {
        return expected == 0 && !triangles.isEmpty() ? LittleMesh.surface(triangles) : null;
    }
}

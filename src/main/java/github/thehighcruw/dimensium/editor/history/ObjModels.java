/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.IModelCustom;
import net.minecraftforge.client.model.obj.WavefrontObject;

/** Read only model data. Never invoke a renderer that can modify the live GL state. */
final class ObjModels {

    private final Map<String, List<ModelRenderer>> parts = new LinkedHashMap<>();
    private final Map<String, WavefrontObject> meshes = new LinkedHashMap<>();
    private final Map<String, ResourceLocation> images = new LinkedHashMap<>();
    private final Set<Object> seen = new HashSet<>();
    private final Set<String> ambiguous = new HashSet<>();
    private int size;

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT)
                .replace("_", "")
                .replace("model", "")
                .replace("texture", "")
                .replace("resource", "");
    }

    private static boolean accepts(Class<?> type) {
        return ModelBase.class.isAssignableFrom(type)
                || ModelRenderer.class.isAssignableFrom(type)
                || IModelCustom.class.isAssignableFrom(type)
                || type == ResourceLocation.class;
    }

    private void collect(String name, Object value) {
        if (value instanceof ResourceLocation image && image.getResourcePath().endsWith(".png")) {
            var old = images.put(name, image);
            if (old != null && !image.equals(old)) ambiguous.add(name);
        } else if (value instanceof ModelRenderer part && seen.add(part)) {
            parts.computeIfAbsent(name, k -> new ArrayList<>()).add(part);
            size++;
        } else if (value instanceof ModelBase base && seen.add(base)) {
            if (base.boxList.size() > 2048) throw new IllegalArgumentException("Oversized model");
            for (Object part : base.boxList) if (part instanceof ModelRenderer) collect(name, part);
        } else if (value instanceof WavefrontObject mesh && seen.add(mesh)) meshes.put(name, mesh);
    }

    private void inspect(Object renderer) throws IllegalAccessException {
        for (Class<?> type = renderer.getClass(); type != Object.class && type != null; type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                Class<?> value = field.getType();
                boolean array = value.isArray() && accepts(value.getComponentType());
                boolean list = List.class.isAssignableFrom(value);
                if (!array && !list && !accepts(value)) continue;
                field.setAccessible(true);
                Object raw = field.get(renderer);
                if (raw == null) continue;
                String name = key(field.getName());
                if (array || list) {
                    int n = array ? Array.getLength(raw) : ((List<?>) raw).size();
                    if (n > 2048) continue;
                    for (int i = 0; i < n; i++) {
                        Object entry = array ? Array.get(raw, i) : ((List<?>) raw).get(i);
                        collect(entry instanceof ModelRenderer ? name : name + i, entry);
                    }
                } else collect(name, raw);
                if (size > 2048 || meshes.size() > 64) throw new IllegalArgumentException("Oversized model");
            }
        }
    }

    private ResourceLocation image(String name, ResourceLocation explicit) {
        if (explicit != null) return explicit;
        if (ambiguous.contains(name)) return null;
        if (images.containsKey(name)) return images.get(name);
        if (images.size() == 1 && ambiguous.isEmpty())
            return images.values().iterator().next();
        return null;
    }

    void capture(Object renderer, ObjEntities.Description e, ObjTextures textures, ResourceLocation explicit)
            throws IllegalAccessException {
        inspect(renderer);
        // Do not superimpose unrelated variants such as single and double chests.
        boolean multiple = parts.size() + meshes.size() > 1;
        var roots = new ArrayList<ModelRenderer>();
        for (var group : parts.entrySet()) {
            String name = group.getKey();
            if (multiple && explicit == null && !images.containsKey(name) && images.size() > 1) continue;
            roots.addAll(group.getValue());
        }
        var ids = new java.util.IdentityHashMap<ModelRenderer, Integer>();
        for (var group : parts.entrySet()) {
            int id = textures.resource(image(group.getKey(), explicit));
            for (var part : group.getValue()) ids.put(part, id);
        }
        ObjEntities.emit(roots, e, ids, e.yaw, textures);
        int count = 0;
        for (var entry : meshes.entrySet()) {
            var image = image(entry.getKey(), explicit);
            if (image == null && multiple) continue;
            int texture = textures.resource(image);
            for (var group : entry.getValue().groupObjects) {
                for (var face : group.faces) {
                    if (++count > 65536) throw new IllegalArgumentException("Oversized mesh");
                    var polygon = polygon(face, e, texture);
                    if (polygon != null) textures.batch.polygons.add(polygon);
                }
            }
        }
    }

    private static Vec3DDouble axis(int side) {
        var dir = net.minecraftforge.common.util.ForgeDirection.getOrientation(side);
        return Vec3DDouble.from(dir.offsetX, dir.offsetY, dir.offsetZ);
    }

    static Vec3DDouble arcPoint(Vec3DDouble p, int mount, int facing, boolean head) {
        var up = axis(mount ^ 1);
        var forward = axis(LampFixture.aim(mount, facing));
        if (head) p = ObjEntities.turn(p.times(.048), -Math.PI / 4, 0, 0);
        return up.times(p.y() - .175).plus(forward.cross(up).times(p.x())).plus(forward.times(-p.z()));
    }

    static Map<String, WavefrontObject> lampMeshes() throws ReflectiveOperationException {
        var type = Class.forName(LampFixture.ARC).asSubclass(TileEntity.class);
        var renderer = TileEntityRendererDispatcher.instance.getSpecialRendererByClass(type);
        if (renderer == null) return java.util.Collections.emptyMap();
        var source = new ObjModels();
        source.inspect(renderer);
        return source.meshes;
    }

    static List<TileVisuals.Box> arcPreview(int mount, int facing, List<TileVisuals.Box> fallback) {
        try {
            var models = lampMeshes();
            var result = new ArrayList<TileVisuals.Box>();
            for (String name : new String[] {"lampbase", "lampmetal", "lamplight"}) {
                var model = models.get(name);
                if (model == null) return fallback;
                var faces = new ArrayList<LittleMesh.Triangle>();
                for (var group : model.groupObjects)
                    for (var face : group.faces) {
                        if (faces.size() > 16384) return fallback;
                        arcTriangles(faces, face, mount, facing, !name.equals("lampbase"));
                    }
                if (faces.isEmpty()) return fallback;
                boolean bright = name.equals("lamplight");
                result.add(new TileVisuals.Box(
                        0,
                        0,
                        0,
                        16,
                        16,
                        16,
                        bright ? "minecraft:glowstone" : "minecraft:iron_block",
                        0,
                        bright ? 0xfff7dd : 0x999fa8,
                        LittleMesh.surface(faces)));
            }
            return java.util.Collections.unmodifiableList(result);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return fallback;
        }
    }

    static void arcTriangles(
            List<LittleMesh.Triangle> faces,
            net.minecraftforge.client.model.obj.Face face,
            int mount,
            int facing,
            boolean head) {
        if (face.vertices == null || face.vertices.length < 3 || face.vertices.length > 4) return;
        var vertices = new LittleMesh.Vertex[face.vertices.length];
        for (int i = 0; i < vertices.length; i++) {
            var v = face.vertices[i];
            if (!Float.isFinite(v.x + v.y + v.z)) return;
            var point = arcPoint(Vec3DDouble.from(v.x, v.y, v.z), mount, facing, head);
            vertices[i] = new LittleMesh.Vertex(point.x() + .5, point.y() + .5, point.z() + .5);
        }
        for (int i = 2; i < vertices.length; i++) {
            var t = LittleMesh.Triangle.of(vertices[0], vertices[i - 1], vertices[i]);
            if (t != null) faces.add(t);
        }
    }

    static final String DISH = "micdoodle8.mods.galacticraft.core.tile.TileEntityDish";

    // Galacticraft's support is fixed. The fork turns around Y and the reflector pivots at local Y=2.3.
    static Vec3DDouble dishPoint(Vec3DDouble point, int part, int ticks) {
        double phase = ticks % 1440;
        if (part == 2) {
            double pitch = Math.toRadians((Math.sin(phase / 144.0) + 1) * 22.5);
            var hinge = Vec3DDouble.from(0, 2.3, 0);
            point = ObjEntities.turn(point.minus(hinge), pitch, 0, 0).plus(hinge);
        }
        if (part != 0) point = ObjEntities.turn(point, 0, Math.toRadians(-phase * .25), 0);
        return point.times(2).plus(1);
    }

    void dish(Object renderer, TileEntity tile, Vec3DInt at, ObjTextures textures) throws ReflectiveOperationException {
        inspect(renderer);
        int ticks = tile.getClass().getField("ticks").getInt(tile);
        var origin = new ObjEntities.Description(Vec3DInt.ZERO, 0);
        java.util.Arrays.fill(origin.position, 0);
        String[] names = {"support", "fork", "dish"};
        int count = 0;
        for (int part = 0; part < names.length; part++) {
            String name = names[part];
            var model = meshes.get(part == 2 ? name : "dish" + name);
            var image = images.get(name);
            if (model == null || image == null) throw new IllegalArgumentException("Missing Galacticraft dish part");
            int id = textures.resource(image);
            if (id == 0) throw new IllegalArgumentException("Missing Galacticraft dish texture");
            for (var group : model.groupObjects) {
                for (var face : group.faces) {
                    if (++count > 65536) throw new IllegalArgumentException("Oversized dish model");
                    var polygon = polygon(face, origin, id);
                    if (polygon == null) continue;
                    var data = polygon.data;
                    for (int i = 0; i < data.length; i += 5) {
                        var p = dishPoint(Vec3DDouble.from(data[i], data[i + 1], data[i + 2]), part, ticks);
                        data[i] = (float) (p.x() + at.x());
                        data[i + 1] = (float) (p.y() + at.y());
                        data[i + 2] = (float) (p.z() + at.z());
                    }
                    textures.batch.polygons.add(polygon);
                }
            }
        }
    }

    void arc(Object renderer, TileEntity tile, Vec3DInt at, int mount, ObjTextures textures)
            throws ReflectiveOperationException {
        inspect(renderer);
        int facing = tile.getClass().getField("facing").getInt(tile);
        if (mount < 0 || mount >= 6 || facing < 0 || facing > 3) return;
        int casing = textures.resource(images.get("lamp")), lens = textures.resource(images.get("light"));
        if (casing == 0 || lens == 0) return;
        boolean lit =
                Boolean.TRUE.equals(tile.getClass().getMethod("getEnabled").invoke(tile));
        var origin = new ObjEntities.Description(Vec3DInt.ZERO, 0);
        java.util.Arrays.fill(origin.position, 0);
        int count = 0;
        for (String name : new String[] {"lampbase", "lampmetal", "lamplight"}) {
            var model = meshes.get(name);
            if (model == null) throw new IllegalArgumentException("Missing arc lamp model");
            int material = name.equals("lamplight") ? (lit ? textures.material(lens, 15) : lens) : casing;
            for (var group : model.groupObjects)
                for (var face : group.faces) {
                    if (++count > 65536) throw new IllegalArgumentException("Oversized lamp model");
                    var polygon = polygon(face, origin, material);
                    if (polygon == null) continue;
                    float[] data = polygon.data;
                    for (int i = 0; i < data.length; i += 5) {
                        var point = arcPoint(
                                Vec3DDouble.from(data[i], data[i + 1], data[i + 2]),
                                mount,
                                facing,
                                !name.equals("lampbase"));
                        data[i] = (float) (point.x() + at.x() + .5);
                        data[i + 1] = (float) (point.y() + at.y() + .5);
                        data[i + 2] = (float) (point.z() + at.z() + .5);
                    }
                    textures.batch.polygons.add(polygon);
                }
        }
    }

    static ObjBatch.Polygon polygon(
            net.minecraftforge.client.model.obj.Face face, ObjEntities.Description e, int texture) {
        if (face.vertices == null || face.vertices.length < 3 || face.vertices.length > 4) return null;
        if (face.textureCoordinates == null || face.textureCoordinates.length != face.vertices.length) texture = 0;
        float[] data = new float[face.vertices.length * 5];
        for (int i = 0; i < face.vertices.length; i++) {
            var v = face.vertices[i];
            if (!Float.isFinite(v.x + v.y + v.z)) return null;
            var p = ObjEntities.turn(Vec3DDouble.from(v.x, v.y, v.z), 0, -Math.toRadians(e.yaw), 0);
            data[5 * i] = (float) (p.x() + e.position[0]);
            data[5 * i + 1] = (float) (p.y() + e.position[1]);
            data[5 * i + 2] = (float) (p.z() + e.position[2]);
            if (texture > 0) {
                data[5 * i + 3] = face.textureCoordinates[i].u;
                data[5 * i + 4] = 1 - face.textureCoordinates[i].v;
            }
        }
        return new ObjBatch.Polygon(e.object, texture, data);
    }
}

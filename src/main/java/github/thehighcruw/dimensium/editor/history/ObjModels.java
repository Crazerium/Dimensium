/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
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

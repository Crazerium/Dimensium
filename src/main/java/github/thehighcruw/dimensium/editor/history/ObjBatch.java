/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** All coordinates are relative to the selection corner. No live renderer objects enter the writer. */
final class ObjBatch {

    final List<TileVisuals.Box> boxes = new ArrayList<>();
    final Map<TileVisuals.Box, int[]> faces = new IdentityHashMap<>();
    final Set<TileVisuals.Box> plants = Collections.newSetFromMap(new IdentityHashMap<>());
    final Map<TileVisuals.Box, ExportFixtures.Panel> panels = new IdentityHashMap<>();
    final Map<TileVisuals.Box, Integer> hidden = new IdentityHashMap<>();
    final Map<TileVisuals.Box, LittleMesh> trimmed = new IdentityHashMap<>();
    final Map<TileVisuals.Box, java.util.BitSet> hiddenTriangles = new IdentityHashMap<>();
    final List<Polygon> polygons = new ArrayList<>();

    // Index boundaries avoid retaining a second copy of every face. A block is never split between batches.
    @Desugar
    record Host(String object, String label, boolean metallic, boolean glass, Vec3DInt source) {

        Host(String object, String label, boolean metallic, boolean glass) {
            this(object, label, metallic, glass, null);
        }

        Host(String object, String label, boolean metallic) {
            this(object, label, metallic, false);
        }
    }

    final Map<Integer, Host> boxOwners = new java.util.HashMap<>();
    private final Map<Integer, Host> faceOwners = new java.util.HashMap<>();

    void begin(Host host) {
        boxOwners.put(boxes.size(), host);
        faceOwners.put(polygons.size(), host);
    }

    int face(TileVisuals.Box box, int side) {
        var sides = faces.get(box);
        return sides == null ? 0 : sides[side];
    }

    // MiEx block models have one texture per side. Prefer the largest actual rendered quad on that side.
    void useRenderedFaces(TileVisuals.Box box, int first) {
        useRenderedFaces(box, first, false);
    }

    private static boolean includes(TileVisuals.Box box, float[] vertices, int ox, int oy, int oz) {
        double x = 0, y = 0, z = 0;
        for (int i = 0; i < vertices.length; i += 5) {
            x += vertices[i];
            y += vertices[i + 1];
            z += vertices[i + 2];
        }
        double factor = 80.0 / vertices.length;
        x = x * factor - ox;
        y = y * factor - oy;
        z = z * factor - oz;
        return x >= box.x() - .001
                && x <= box.maxX() + .001
                && y >= box.y() - .001
                && y <= box.maxY() + .001
                && z >= box.z() - .001
                && z <= box.maxZ() + .001;
    }

    void lightParts(
            ObjTextures textures, int start, List<TileVisuals.Box> parts, int[] light, int host, int x, int y, int z) {
        for (int i = start; i < polygons.size(); i++) {
            var p = polygons.get(i);
            int emission = host;
            for (int j = 0; j < parts.size(); j++) {
                if (!includes(parts.get(j), p.data, x, y, z)) continue;
                emission = light[j];
                break;
            }
            int id = textures.material(p.texture, emission);
            if (id != p.texture) polygons.set(i, new Polygon(p.object, id, p.data));
        }
    }

    void useRenderedFaces(TileVisuals.Box box, int first, boolean multiple) {
        int[] result = faces.getOrDefault(box, new int[6]).clone();
        double[] area = new double[6];
        for (int i = first; i < polygons.size(); i++) {
            var polygon = polygons.get(i);
            var p = polygon.data;
            if (polygon.texture == 0 || p.length < 15 || multiple && !includes(box, p, 0, 0, 0)) continue;
            double a = p[5] - p[0], b = p[6] - p[1], c = p[7] - p[2];
            double u = p[10] - p[0], v = p[11] - p[1], w = p[12] - p[2];
            double x = b * w - c * v, y = c * u - a * w, z = a * v - b * u;
            double size = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
            if (size <= 0 || !Double.isFinite(size)) continue;
            int side = size == Math.abs(y) ? (y > 0 ? 1 : 0) : size == Math.abs(z) ? (z > 0 ? 3 : 2) : (x > 0 ? 5 : 4);
            if (size > area[side] && (!multiple || result[side] == 0 || area[side] > 0)) {
                result[side] = polygon.texture;
                area[side] = size;
            }
        }
        faces.put(box, result);
    }

    static int boundary(float x, float y, float z) {
        return (y == 0 ? 1 : y == 1 ? 2 : 0) | (z == 0 ? 4 : z == 1 ? 8 : 0) | (x == 0 ? 16 : x == 1 ? 32 : 0);
    }

    static final class Polygon {

        final String object;
        final int texture;
        final float[] data;

        Polygon(String object, int texture, float[] vertices) {
            this.object = object;
            this.texture = texture;
            this.data = vertices;
        }
    }

    void polygons(Writer obj, SelectionExport.Cursor cursor) throws IOException {
        int index = 0;
        Host owner = null;
        for (var face : polygons) {
            owner = faceOwners.getOrDefault(index++, owner);
            cursor.begin(obj, owner, face.object);
            String name = cursor.material(face.texture);
            if (!name.equals(cursor.previous)) {
                obj.write("usemtl " + name + "\n");
                cursor.previous = name;
            }
            var indices = new StringBuilder(face.data.length == 5 ? "p" : "f");
            for (int i = 0; i < face.data.length; i += 5) {
                var p = face.data;
                indices.append(' ').append(cursor.vertex(obj, p[i], p[i + 1], p[i + 2]));
                if (face.texture > 0) {
                    obj.write("vt " + p[i + 3] + " " + p[i + 4] + "\n");
                    indices.append('/').append(cursor.vt++);
                }
            }
            obj.write(indices + "\n");
        }
    }
}

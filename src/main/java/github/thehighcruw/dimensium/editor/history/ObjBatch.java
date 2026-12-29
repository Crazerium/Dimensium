/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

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
    final List<Polygon> polygons = new ArrayList<>();

    int face(TileVisuals.Box box, int side) {
        var sides = faces.get(box);
        return sides == null ? 0 : sides[side];
    }

    // MiEx block models have one texture per side. Prefer the largest actual rendered quad on that side.
    void useRenderedFaces(TileVisuals.Box box, int first) {
        int[] result = faces.getOrDefault(box, new int[6]).clone();
        double[] area = new double[6];
        for (int i = first; i < polygons.size(); i++) {
            var polygon = polygons.get(i);
            var p = polygon.data;
            if (polygon.texture == 0 || p.length < 15) continue;
            double a = p[5] - p[0], b = p[6] - p[1], c = p[7] - p[2];
            double u = p[10] - p[0], v = p[11] - p[1], w = p[12] - p[2];
            double x = b * w - c * v, y = c * u - a * w, z = a * v - b * u;
            double size = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
            if (size <= 0 || !Double.isFinite(size)) continue;
            int side = size == Math.abs(y) ? (y > 0 ? 1 : 0) : size == Math.abs(z) ? (z > 0 ? 3 : 2) : (x > 0 ? 5 : 4);
            if (size > area[side]) {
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
        for (var face : polygons) {
            if (!cursor.object.equals(face.object)) {
                cursor.object = face.object;
                obj.write("o " + face.object + "\n");
                cursor.previous = "";
            }
            String name = face.texture == 0 ? "untextured" : "t" + face.texture;
            if (!name.equals(cursor.previous)) {
                obj.write("usemtl " + name + "\n");
                cursor.previous = name;
            }
            var indices = new StringBuilder(face.data.length == 5 ? "p" : "f");
            for (int i = 0; i < face.data.length; i += 5) {
                var p = face.data;
                obj.write("v " + p[i] + " " + p[i + 1] + " " + p[i + 2] + "\n");
                indices.append(' ').append(cursor.base++);
                if (face.texture > 0) {
                    obj.write("vt " + p[i + 3] + " " + p[i + 4] + "\n");
                    indices.append('/').append(cursor.vt++);
                }
            }
            obj.write(indices + "\n");
        }
    }
}

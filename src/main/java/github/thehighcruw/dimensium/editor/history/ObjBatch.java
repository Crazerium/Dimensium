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

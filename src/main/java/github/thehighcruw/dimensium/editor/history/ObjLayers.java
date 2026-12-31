/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import java.util.HashMap;
import java.util.Map;

/**
 * AE2 renders its channel stripes and controller lights over the exact same face.
 * OBJ has no ordered render passes. Keep the captured UVs, per-side channel count and tint
 * by placing repeated faces a small distance apart along their outward normal.
 */
final class ObjLayers {

    static boolean supports(String name) {
        return name.equals("appeng.block.networking.BlockCableBus")
                || name.equals("appeng.block.networking.BlockController")
                || name.equals("appeng.block.networking.BlockCreativeEnergyController");
    }

    @Desugar
    private record Plane(int side, float x, float y, float z, float x1, float y1, float z1) {}

    private final Map<Plane, Integer> next = new HashMap<>();

    // AE2 1.0.20 sets full block/sky light on smart stripes, and 14/14 on the powered controller pass.
    static int emission(String sprite, int packed, int fallback) {
        if (sprite == null) return fallback;
        String name = sprite.substring(sprite.indexOf(':') + 1).toLowerCase(java.util.Locale.ROOT);
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.startsWith("mecablesmart") || name.startsWith("mecabledense")) return packed == 0xf000f0 ? 15 : 0;
        if (name.contains("controller")
                && (name.contains("light") || name.contains("conflict") || name.contains("powered")))
            return packed == 0xe000e0 || packed == 0xf000f0 ? 14 : fallback;
        return fallback;
    }

    void separate(float[] face) {
        for (int axis = 0; axis < 3; axis++) {
            if (face[axis] != face[5 + axis] || face[axis] != face[10 + axis] || face[axis] != face[15 + axis])
                continue;
            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            float normal = (face[5 + a] - face[a]) * (face[10 + b] - face[b])
                    - (face[5 + b] - face[b]) * (face[10 + a] - face[a]);
            if (normal == 0) return;
            int sign = normal > 0 ? 1 : -1;
            var key = new Plane(
                    sign * (axis + 1),
                    bound(face, 0, true),
                    bound(face, 1, true),
                    bound(face, 2, true),
                    bound(face, 0, false),
                    bound(face, 1, false),
                    bound(face, 2, false));
            int layer = next.merge(key, 1, Integer::sum) - 1;
            if (layer != 0) {
                float step = Math.max(1f / 2048, Math.ulp(face[axis]));
                for (int i = axis; i < face.length; i += 5) face[i] += sign * Math.min(8, layer) * step;
            }
            return;
        }
    }

    private static float bound(float[] face, int axis, boolean min) {
        float value = face[axis];
        for (int i = axis + 5; i < face.length; i += 5)
            value = min ? Math.min(value, face[i]) : Math.max(value, face[i]);
        return value;
    }
}

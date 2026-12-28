/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

/** The silhouette changes only when the eye crosses an edge midpoint. */
final class PreviewWire {

    private java.util.HashMap<Long, Integer> edges;
    private Vec3DInt eyeKey;
    private float[] vertices;

    static Vec3DInt key(Vec3DDouble p) {
        return Vec3DInt.from((int) Math.ceil(p.x() * 2), (int) Math.ceil(p.y() * 2), (int) Math.ceil(p.z() * 2));
    }

    float[] vertices(java.util.HashMap<Long, Integer> mask, Vec3DDouble eye) {
        var next = key(eye);
        if (edges != mask || !next.equals(eyeKey)) {
            edges = mask;
            eyeKey = next;
            vertices = GhostRenderer.buildSilhouetteVerts(mask, eye);
        }
        return vertices;
    }

    void clear() {
        edges = null;
        vertices = null;
    }
}

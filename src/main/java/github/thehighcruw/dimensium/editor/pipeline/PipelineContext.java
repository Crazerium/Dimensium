/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.pipeline;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;

public class PipelineContext {

    public final Vec3DInt origin;
    public final long seed;
    private int group;

    public int nextGroup() {
        return ++group;
    }

    public int lastGroup() {
        return group;
    }

    public PipelineContext(Vec3DInt origin, long seed, int initialGroup) {
        this(origin, seed);
        group = initialGroup;
    }

    public java.util.function.UnaryOperator<int[]> copyMaterials(Mat3DFloat turn, int flip) {
        var copies = new java.util.HashMap<Integer, Integer>();
        var orientations = new java.util.HashMap<Integer, Integer>();
        return data -> {
            if (data.length < 3 || data.length > 3 && TileMaterial.generated(data[3])) return data;
            int local = data.length > 4 ? data[4] : 0;
            int code = data.length > 3 ? data[3] : 0;
            return new int[] {
                data[0],
                data[1],
                data[2],
                orientations.computeIfAbsent(code, c -> TileTransform.compose(c, turn, flip)),
                copies.computeIfAbsent(local, ignored -> nextGroup())
            };
        };
    }

    public PipelineContext(Vec3DInt origin, long seed) {
        this.origin = origin;
        this.seed = seed;
    }

    /** Derive a deterministic per-node seed by mixing the global seed with a node-specific offset. */
    public long nodeSeed(int nodeIndex) {
        long mixed = seed ^ ((long) nodeIndex * 6364136223846793005L);
        mixed ^= mixed >>> 33;
        mixed *= 0xff51afd7ed558ccdL;
        mixed ^= mixed >>> 33;
        return mixed;
    }
}

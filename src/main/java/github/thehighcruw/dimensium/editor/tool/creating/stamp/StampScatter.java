/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathStampOptions;
import github.thehighcruw.dimensium.editor.tool.creating.path.StampVoxels;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class StampScatter {

    public static class StampInstance {

        public final int entryIdx;
        public final Vec3DInt anchor;
        public final float yaw;
        public final boolean flipX, flipY, flipZ;
        /** Deterministic seed derived from toolSeed + location, passed to pipeline execution. */
        public final long locationSeed;

        final PathStampOptions.Transform transform;
        final float centerX, centerZ, radius;

        StampInstance(
                int entryIdx,
                Vec3DInt anchor,
                float yaw,
                boolean flipX,
                boolean flipY,
                boolean flipZ,
                long locationSeed,
                PathStampOptions.Transform transform,
                Vec3DInt dim,
                float spacing,
                boolean pipeline) {
            this.entryIdx = entryIdx;
            this.anchor = anchor;
            this.yaw = yaw;
            this.flipX = flipX;
            this.flipY = flipY;
            this.flipZ = flipZ;
            this.locationSeed = locationSeed;
            this.transform = transform;
            var span = StampVoxels.extent(
                    transform.rotation(), dim.toFloat().times(transform.scale().abs()));
            radius = .5f * spacing * Math.max(span.x(), span.z());
            centerX = (pipeline ? 0 : (dim.x() - 1) * .5f) + transform.shift().x();
            centerZ = (pipeline ? 0 : (dim.z() - 1) * .5f) + transform.shift().z();
        }
    }

    /**
     * Scatters blueprint instances across the given stroke positions.
     *
     * <p>
     * Each candidate location's placement decisions (chance, entry selection, transforms) are
     * derived deterministically from {@code toolSeed} mixed with the location's x/z coordinates.
     * Restamping the same area with the same tool seed always produces identical results.
     *
     * @param stroke   List of surface block positions visited during the brush drag.
     * @param state    Current stamp tool configuration.
     * @param toolSeed Persistent tool seed from {@link StampToolState#toolSeed}.
     * @return List of instances to place.
     */
    public static List<StampInstance> scatter(List<Vec3DInt> stroke, StampToolState state, long toolSeed) {
        List<StampInstance> result = new ArrayList<>();
        state.options.limitOffsets(BrushState.INSTANCE.brushRadius);
        var spacing = new Spacing();
        if (state.blueprints.isEmpty() || stroke.isEmpty()) return result;

        float weightSum = 0f;
        for (StampEntry e : state.blueprints) weightSum += Math.max(0f, e.chance);
        if (weightSum <= 0f) return result;

        if (state.scatter && state.minSpacingPct > 0) {
            stroke = new ArrayList<>(stroke);
            java.util.Collections.shuffle(stroke, new Random(toolSeed));
        }
        for (Vec3DInt pos : stroke) {
            long locationSeed = mixLocationSeed(toolSeed, pos.x(), pos.z());
            Random locationRng = new Random(locationSeed);

            float chance = locationRng.nextFloat();
            if (state.scatter && chance >= state.baseChance) continue;

            int entryIdx = pickWeighted(state.blueprints, weightSum, locationRng);
            StampEntry entry = state.blueprints.get(entryIdx);

            boolean enabled = state.options.enabled();
            float yaw = enabled && state.randomYaw ? locationRng.nextFloat() * 360f : 0f;
            boolean flips = enabled && state.flipsEnabled;
            boolean flipX = flips && state.randomXFlip && locationRng.nextBoolean();
            boolean flipZ = flips && state.randomZFlip && locationRng.nextBoolean();
            boolean flipY = flips && state.randomYFlip && locationRng.nextBoolean();
            var options = state.options.sample(Mat3DFloat.IDENTITY, Vec3DInt.ZERO, locationSeed);
            var transform = new PathStampOptions.Transform(
                    ShapeMath.buildRotationMatrix(0f, yaw, 0f).mul(options.rotation()),
                    options.scale(),
                    options.shift());
            var candidate = new StampInstance(
                    entryIdx,
                    pos.plus(0, 1 + entry.offsetY, 0),
                    yaw,
                    flipX,
                    flipY,
                    flipZ,
                    locationSeed,
                    transform,
                    entry.clipDim(),
                    state.minSpacingPct,
                    entry.isPipeline());
            if (state.scatter && candidate.radius > 0 && !spacing.accept(result, candidate)) continue;
            result.add(candidate);
            if (!state.scatter) break;
        }
        return result;
    }

    /** Stamp uses a horizontal slice. Preserve the 3D brush's shape and hollow checks. */
    static void forLayer(BrushState brush, java.util.function.Consumer<Vec3DInt> accept) {
        int r = brush.brushRadius;
        var size = Vec3DInt.from(r, brush.brushShape.hasHeight ? brush.brushHeight : r, r);
        var extent = Vec3DInt.from(r, 0, r);
        Vec3DInt.forEachInclusive(extent.negate(), extent, offset -> {
            if (BrushUtil.inShape(brush.brushShape, offset, size)
                    && (!brush.hollow || !BrushUtil.isInterior(brush.brushShape, offset, size))) accept.accept(offset);
        });
    }

    /** Mixes a base seed with x/z coordinates to produce a unique per-cell seed. */
    private static long mixLocationSeed(long seed, int x, int z) {
        long hash = seed;
        hash ^= (long) x * 0x9E3779B97F4A7C15L;
        hash ^= (long) z * 0x6C62272E07BB0142L;
        hash ^= (hash >>> 30);
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= (hash >>> 27);
        hash *= 0x94D049BB133111EBL;
        hash ^= (hash >>> 31);
        return hash;
    }

    private static int pickWeighted(List<StampEntry> entries, float weightSum, Random rng) {
        float pick = rng.nextFloat() * weightSum;
        float acc = 0f;
        for (int i = 0; i < entries.size(); i++) {
            acc += Math.max(0f, entries.get(i).chance);
            if (pick < acc) return i;
        }
        return entries.size() - 1;
    }

    /** Keep the bucket width at least as large as the largest pair distance seen so far. */
    static final class Spacing {

        private final Map<Long, List<StampInstance>> cells = new HashMap<>();
        private double width = 1;

        private long key(int x, int z) {
            return ((long) x << 32) | (z & 0xffffffffL);
        }

        private int x(StampInstance stamp) {
            return (int) Math.floor((stamp.anchor.x() + (double) stamp.centerX) / width);
        }

        private int z(StampInstance stamp) {
            return (int) Math.floor((stamp.anchor.z() + (double) stamp.centerZ) / width);
        }

        private void add(StampInstance stamp) {
            cells.computeIfAbsent(key(x(stamp), z(stamp)), k -> new ArrayList<>())
                    .add(stamp);
        }

        boolean accept(List<StampInstance> placed, StampInstance candidate) {
            if (width < candidate.radius * 2d) {
                width = Math.scalb(1d, Math.getExponent(candidate.radius * 2d) + 1);
                cells.clear();
                for (var previous : placed) add(previous);
            }
            int x = x(candidate), z = z(candidate);
            for (int i = -1; i <= 1; i++)
                for (int j = -1; j <= 1; j++) {
                    var nearby = cells.get(key(x + i, z + j));
                    if (nearby != null && isTooClose(nearby, candidate)) return false;
                }
            add(candidate);
            return true;
        }
    }

    static boolean isTooClose(List<StampInstance> placed, StampInstance candidate) {
        for (var inst : placed) {
            float dx = candidate.anchor.x() - inst.anchor.x() + candidate.centerX - inst.centerX;
            float dz = candidate.anchor.z() - inst.anchor.z() + candidate.centerZ - inst.centerZ;
            float min = candidate.radius + inst.radius;
            if (dx * dx + dz * dz < min * min) return true;
        }
        return false;
    }

    private StampScatter() {}
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaMirror;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import java.util.function.Consumer;
import net.minecraft.block.Block;

/** Inverse sampling of transformed block volumes. Coordinates stay local even far from spawn. */
public final class StampVoxels {

    public static final class Limit extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    public static final class Budget {

        private long remaining = DimensiumConfig.maxStampBlocks * 32L;
        private int placements = DimensiumConfig.maxStampBlocks;

        private int candidate = -1;
        private boolean conflict;
        private int skipped;

        public boolean accepts(boolean existingSnapshot, boolean newSnapshot) {
            if (existingSnapshot && newSnapshot && !conflict) {
                skipped++;
                conflict = true;
            }
            return !existingSnapshot && !conflict;
        }

        public boolean conflicted() {
            return conflict;
        }

        public int skipped() {
            return skipped;
        }

        // A rejected instance still costs scan time. Only accepted cells count towards the output limit.
        public void beginInstance() {
            candidate = 0;
            conflict = false;
        }

        public void commit(int cells) {
            if (conflict || cells < 0 || cells > placements || cells > candidate) throw new Limit();
            placements -= cells;
            candidate = -1;
        }

        public void scan(long cells) {
            if (cells < 0 || cells > remaining) throw new Limit();
            remaining -= cells;
        }

        public void emit() {
            if (candidate >= 0) {
                scan(1);
                if (++candidate > DimensiumConfig.maxStampBlocks) throw new Limit();
            } else if (--placements < 0) throw new Limit();
        }
    }

    private final Budget budget;
    private final Mat3DFloat rotation, inverse;
    private final Vec3DFloat scale, half, reach, shift;
    private final Vec3DInt origin;
    private final boolean unit;

    public StampVoxels(Budget budget, Vec3DInt origin, Vec3DFloat shift, Mat3DFloat rotation, Vec3DFloat scale) {
        this.budget = budget;
        this.origin = origin;
        this.shift = shift;
        this.rotation = rotation;
        this.inverse = rotation.transpose();
        this.scale = scale;
        var span = scale.abs();
        // A flattened axis still occupies one voxel while the other two can expand.
        half = Vec3DFloat.from(Math.max(1, span.x()), Math.max(1, span.y()), Math.max(1, span.z()))
                .times(.5f);
        reach = extent(rotation, half);
        unit = scale.abs().equals(Vec3DFloat.ONE) && TileTransform.encode(rotation, scale) < 48;
    }

    public static Vec3DFloat extent(Mat3DFloat rotation, Vec3DFloat half) {
        return rotation.mul(Vec3DFloat.from(half.x(), 0, 0))
                .abs()
                .plus(rotation.mul(Vec3DFloat.from(0, half.y(), 0)).abs())
                .plus(rotation.mul(Vec3DFloat.from(0, 0, half.z())).abs());
    }

    static double length(Vec3DInt dimensions, PathStampOptions.Transform transform, Vec3DFloat tangent) {
        return transform
                .rotation()
                .transpose()
                .mul(tangent)
                .abs()
                .dot(dimensions.toFloat().times(transform.scale().abs()));
    }

    // A shared boundary belongs to exactly one of the two adjacent source cells.
    private static boolean contains(float d, float h) {
        return d > -h + 1e-5f && d <= h + 1e-5f;
    }

    public void cell(Vec3DFloat local, boolean singleton, Consumer<Vec3DInt> output) {
        Vec3DFloat center = rotation.mul(local.times(scale)).plus(shift);
        if (singleton || unit) {
            budget.emit();
            output.accept(origin.plus(center.round()));
            return;
        }
        var min = Vec3DInt.floor(center.minus(reach));
        var max = Vec3DInt.floor(center.plus(reach).plus(.0001f));
        budget.scan((long) (max.x() - min.x() + 1) * (max.y() - min.y() + 1) * (max.z() - min.z() + 1));
        boolean found = false;
        for (int x = min.x(); x <= max.x(); x++)
            for (int y = min.y(); y <= max.y(); y++)
                for (int z = min.z(); z <= max.z(); z++) {
                    var d = inverse.mul(Vec3DFloat.from(x - center.x(), y - center.y(), z - center.z()));
                    if (!contains(d.x(), half.x()) || !contains(d.y(), half.y()) || !contains(d.z(), half.z()))
                        continue;
                    found = true;
                    budget.emit();
                    output.accept(origin.plus(Vec3DInt.from(x, y, z)));
                }
        if (!found) {
            budget.emit();
            output.accept(origin.plus(center.round()));
        }
    }

    public static boolean snapshot(int[] data) {
        return data.length >= 3 && (data.length == 3 || !TileMaterial.generated(data[3]));
    }

    public static int[] orient(int[] value, Mat3DFloat rotation, Vec3DFloat scale) {
        if (rotation.equals(Mat3DFloat.IDENTITY) && scale.x() >= 0 && scale.y() >= 0 && scale.z() >= 0) return value;
        Block block = Block.getBlockById(value[0]);
        if (value.length == 2) {
            int meta = value[1];
            if (scale.x() < 0) meta = BlockMetaMirror.mirrorX(block, meta);
            if (scale.y() < 0) meta = BlockMetaMirror.mirrorY(block, meta);
            if (scale.z() < 0) meta = BlockMetaMirror.mirrorZ(block, meta);
            return new int[] {value[0], BlockMetaRotator.rotateOrKeep(block, meta, rotation)};
        }
        Vec3DFloat signs = Vec3DFloat.from(scale.x() < 0 ? -1 : 1, scale.y() < 0 ? -1 : 1, scale.z() < 0 ? -1 : 1);
        int transform = TileTransform.stamp(rotation, signs);
        if (!snapshot(value)) return TileMaterial.orientFixture(value, transform, block);
        var data = java.util.Arrays.copyOf(value, Math.max(4, value.length));
        if (data[3] != 0) {
            int flip = (scale.x() < 0 ? 1 : 0) | (scale.y() < 0 ? 2 : 0) | (scale.z() < 0 ? 4 : 0);
            transform = TileTransform.compose(TileTransform.compose(data[3], null, flip), rotation, 0);
        }
        data[3] = transform;
        return data;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingMath;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import github.thehighcruw.dimensium.shared.util.BlockMetaMirror;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.shared.util.StairSlabSmoother;
import github.thehighcruw.dimensium.shared.util.StairSlabSmoother.SphereSample;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

public class PathMath {

    private static final double MAX_SEGMENT_VOXEL_DISTANCE = 1.0;
    private static final double INTERP_DITHER_AMPLITUDE = 0.25;
    private static final double CATENARY_SAG_COEFFICIENT = 4.0;
    static final int POINT_SELECTION_THRESHOLD_PX = 18;

    public static List<int[]> computePathBlocks(PathToolState state, ItemStack activeBlock) {
        List<PathToolState.PathPoint> pts = state.points;
        if (pts.size() < 2) return new ArrayList<>();

        Map<Long, int[]> out = new HashMap<>();
        List<SphereSample> sphereSamples = new ArrayList<>();

        if (state.curveType == PathToolState.CurveType.CATMULL_ROM) {
            List<SplinePoint> all = densify(catmullRomAll(pts, state.looped));
            applySplinePositions(state, activeBlock, out, sphereSamples, all, pts);
        } else if (state.curveType == PathToolState.CurveType.BEZIER) {
            List<SplinePoint> all = densify(bezierAll(pts, state.looped));
            applySplinePositions(state, activeBlock, out, sphereSamples, all, pts);
        } else {
            int segCount = state.looped ? pts.size() : pts.size() - 1;
            for (int seg = 0; seg < segCount; seg++) {
                PathToolState.PathPoint a = pts.get(seg);
                PathToolState.PathPoint b = pts.get((seg + 1) % pts.size());

                List<SplinePoint> centerline =
                        switch (state.curveType) {
                            case BRESENHAM, CATMULL_ROM, BEZIER -> bresenhamSegment(a, b);
                            case DDA -> densify(ddaSegment(a, b));
                            case CATENARY -> densify(catenarySegment(a, b, state.catenarySlack));
                        };

                for (int idx = 0; idx < centerline.size(); idx++) {
                    var pos = centerline.get(idx);
                    int cx = blockCoord(pos.x(), state.curveType);
                    int cy = blockCoord(pos.y(), state.curveType);
                    int cz = blockCoord(pos.z(), state.curveType);
                    float r = (float) (a.radius * (1 - pos.t()) + b.radius * pos.t());
                    PathToolState.PathPoint material = resolvePoint(state, seg, pos.t(), cx, cy, cz, a, b);
                    if (material.palette != null || material.block != null || activeBlock != null)
                        addSphere(
                                out,
                                sphereSamples,
                                cx,
                                cy,
                                cz,
                                (float) pos.x(),
                                (float) pos.y(),
                                (float) pos.z(),
                                r,
                                material,
                                activeBlock,
                                state.interpSeed,
                                state.square,
                                options(state, centerline, idx, seg).rotation());
                }
            }
        }

        if (state.useStairsAndSlabs) {
            out = StairSlabSmoother.smooth(out, sphereSamples);
        }
        if (state.extendToGround) {
            extendToGround(out);
        }
        return ChangeProposal.mapToOps(out);
    }

    private static void applySplinePositions(
            PathToolState state,
            ItemStack activeBlock,
            Map<Long, int[]> out,
            List<SphereSample> sphereSamples,
            List<SplinePoint> positions,
            List<PathToolState.PathPoint> pts) {
        if (positions.isEmpty()) return;
        double totalArc = 0;
        for (int i = 1; i < positions.size(); i++) {
            totalArc += positions.get(i - 1).pos().minus(positions.get(i).pos()).length();
        }

        double arcSoFar = 0;
        for (int i = 0; i < positions.size(); i++) {
            SplinePoint pos = positions.get(i);
            if (i > 0) arcSoFar += positions.get(i - 1).pos().minus(pos.pos()).length();
            double globalT = totalArc > 0 ? arcSoFar / totalArc : 0;

            // Find segment
            int segIdx = 0;
            double segT = 0;
            if (pts.size() > 1) {
                double segLen = 1.0 / (pts.size() - 1);
                segIdx = Math.min((int) (globalT / segLen), pts.size() - 2);
                segT = Math.max(0, Math.min(1, (globalT - segIdx * segLen) / segLen));
            }

            PathToolState.PathPoint pa = pts.get(segIdx);
            PathToolState.PathPoint pb = pts.get(Math.min(segIdx + 1, pts.size() - 1));
            int wpx = (int) Math.round(pos.x()), wpy = (int) Math.round(pos.y()), wpz = (int) Math.round(pos.z());
            PathToolState.PathPoint material = resolvePoint(state, segIdx, segT, wpx, wpy, wpz, pa, pb);
            float r = (float) (pa.radius * (1 - segT) + pb.radius * segT);
            if (material.palette != null || material.block != null || activeBlock != null)
                addSphere(
                        out,
                        sphereSamples,
                        wpx,
                        wpy,
                        wpz,
                        (float) pos.x(),
                        (float) pos.y(),
                        (float) pos.z(),
                        r,
                        material,
                        activeBlock,
                        state.interpSeed,
                        state.square,
                        options(state, positions, i, segIdx).rotation());
        }
    }

    /** Select the endpoint that supplies a block or weighted palette for this sample. */
    private static PathToolState.PathPoint resolvePoint(
            PathToolState state,
            int segIdx,
            double t,
            int wx,
            int wy,
            int wz,
            PathToolState.PathPoint a,
            PathToolState.PathPoint b) {

        double adjT = 0.0;
        switch (state.interp) {
            case NEAREST:
                adjT = t;
                break;
            case LINEAR:
                adjT = t + voxelHash(wx, wy, wz, state.interpSeed) * INTERP_DITHER_AMPLITUDE;
                break;
            case BEZIER: {
                // Seeded per-segment bezier S-curve, then dither
                Random rnd = new Random(state.interpSeed ^ (segIdx * 6364136223846793005L));
                float bp1 = rnd.nextFloat(), bp2 = rnd.nextFloat();
                float tc = (float) Math.max(0, Math.min(1, t));
                float inv = 1f - tc;
                float remapped = 3f * inv * inv * tc * bp1 + 3f * inv * tc * tc * bp2 + tc * tc * tc;
                adjT = remapped + voxelHash(wx, wy, wz, state.interpSeed) * INTERP_DITHER_AMPLITUDE;
                break;
            }
        }
        return adjT < 0.5 ? a : b;
    }

    private static int[] sample(PaletteState palette, Vec3DInt position, long seed) {
        double value = voxelHash(position.x(), position.y(), position.z(), seed) + 0.5;
        return TileMaterial.data(palette.samplePaletteAt((int) (value * palette.totalPaletteWeight())));
    }

    /**
     * Spatially-seeded hash using Knuth multiplicative constants for axis mixing,
     * followed by the splitmix64 finalizer for avalanche. Returns a value in [-0.5, 0.5).
     */
    public static double voxelHash(int x, int y, int z, long seed) {
        long h = seed ^ (x * 2654435761L) ^ (y * 805459861L) ^ (z * 3266489917L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        h = h ^ (h >>> 31);
        return ((h & 0xFFFFFFL) / (double) 0x1000000L) - 0.5;
    }

    static List<SplinePoint> bresenhamSegment(PathToolState.PathPoint a, PathToolState.PathPoint b) {
        List<SplinePoint> result = new ArrayList<>();
        int x0 = a.pos.x(), y0 = a.pos.y(), z0 = a.pos.z();
        int x1 = b.pos.x(), y1 = b.pos.y(), z1 = b.pos.z();
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0), dz = Math.abs(z1 - z0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int sz = z0 < z1 ? 1 : -1;
        int totalSteps = Math.max(dx, Math.max(dy, dz));
        if (totalSteps == 0) {
            result.add(SplinePoint.of(x0, y0, z0, 0));
            return result;
        }

        int[] c = {x0, y0, z0};
        int[] sg = {sx, sy, sz};
        result.add(SplinePoint.of(c[0], c[1], c[2], 0.0));

        int[] stepRef = {0};
        if (dx >= dy && dx >= dz) {
            ModellingMath.bresenhamRun(
                    c,
                    sg,
                    0,
                    1,
                    2,
                    dx,
                    dy,
                    dz,
                    (x, y, z) -> result.add(SplinePoint.of(x, y, z, (double) ++stepRef[0] / totalSteps)));
        } else if (dy >= dx && dy >= dz) {
            ModellingMath.bresenhamRun(
                    c,
                    sg,
                    1,
                    0,
                    2,
                    dy,
                    dx,
                    dz,
                    (x, y, z) -> result.add(SplinePoint.of(x, y, z, (double) ++stepRef[0] / totalSteps)));
        } else {
            ModellingMath.bresenhamRun(
                    c,
                    sg,
                    2,
                    0,
                    1,
                    dz,
                    dx,
                    dy,
                    (x, y, z) -> result.add(SplinePoint.of(x, y, z, (double) ++stepRef[0] / totalSteps)));
        }
        return result;
    }

    static List<SplinePoint> ddaSegment(PathToolState.PathPoint a, PathToolState.PathPoint b) {
        List<SplinePoint> result = new ArrayList<>();
        Vec3DDouble delta = b.pos.minus(a.pos).toDouble();
        int steps = (int) Math.max(Math.abs(delta.x()), Math.max(Math.abs(delta.y()), Math.abs(delta.z())));
        if (steps == 0) {
            result.add(SplinePoint.of(a.pos.x(), a.pos.y(), a.pos.z(), 0));
            return result;
        }
        Vec3DDouble origin = a.pos.toDouble();
        Vec3DDouble inc = delta.divide(steps);
        for (int i = 0; i <= steps; i++) {
            Vec3DDouble p = origin.plus(inc.times(i));
            result.add(SplinePoint.of(p.x(), p.y(), p.z(), (double) i / steps));
        }
        return result;
    }

    static List<SplinePoint> catenarySegment(PathToolState.PathPoint a, PathToolState.PathPoint b, float slack) {
        Vec3DDouble delta = b.pos.minus(a.pos).toDouble();
        Vec3DDouble origin = a.pos.toDouble();
        double dHoriz = Vec3DDouble.from(delta.x(), 0, delta.z()).length();
        // Estimate arc length by sampling densely first
        int preSamples = 64;
        double arcLen = 0;
        SplinePoint prev = null;
        for (int i = 0; i <= preSamples; i++) {
            double t = (double) i / preSamples;
            Vec3DDouble base = origin.plus(delta.times(t));
            SplinePoint p = SplinePoint.of(
                    base.x(), base.y() - CATENARY_SAG_COEFFICIENT * slack * dHoriz * t * (1 - t), base.z(), t);
            if (prev != null) arcLen += prev.pos().minus(p.pos()).length();
            prev = p;
        }
        int steps = Math.max(1, (int) Math.ceil(arcLen));
        List<SplinePoint> result = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            Vec3DDouble base = origin.plus(delta.times(t));
            double sagY = -CATENARY_SAG_COEFFICIENT * slack * dHoriz * t * (1 - t);
            result.add(SplinePoint.of(base.x(), base.y() + sagY, base.z(), t));
        }
        return result;
    }

    static List<SplinePoint> catmullRomAll(List<PathToolState.PathPoint> pts, boolean looped) {
        List<SplinePoint> result = new ArrayList<>();
        int n = pts.size();
        if (n < 2) return result;

        int segCount = looped ? n : n - 1;
        for (int seg = 0; seg < segCount; seg++) {
            PathToolState.PathPoint p0, p1, p2, p3;
            if (looped) {
                p0 = pts.get((seg - 1 + n) % n);
                p1 = pts.get(seg % n);
                p2 = pts.get((seg + 1) % n);
                p3 = pts.get((seg + 2) % n);
            } else {
                p0 = seg == 0 ? pts.get(0) : pts.get(seg - 1);
                p1 = pts.get(seg);
                p2 = pts.get(seg + 1);
                p3 = seg + 2 >= n ? pts.get(n - 1) : pts.get(seg + 2);
            }
            Vec3DDouble v0 = p0.pos.toDouble(), v1 = p1.pos.toDouble(), v2 = p2.pos.toDouble(), v3 = p3.pos.toDouble();
            double segLen = v2.minus(v1).length();
            int samples = Math.max(2, (int) (segLen * 2 + 1));
            for (int i = 0; i <= samples; i++) {
                double t = (double) i / samples;
                Vec3DDouble b = ModellingMath.catmullRomInterp(v0, v1, v2, v3, t);
                if (i > 0 || seg == 0) result.add(SplinePoint.of(b, 0));
            }
        }
        return result;
    }

    static List<SplinePoint> bezierAll(List<PathToolState.PathPoint> pts, boolean looped) {
        // All points are control points for a single degree-(n-1) Bezier curve.
        // Evaluate using de Casteljau (O(n²) per sample, stable for reasonable n).
        int n = pts.size();
        if (n < 2) return new ArrayList<>();

        List<PathToolState.PathPoint> ctrl = new ArrayList<>(pts);
        if (looped) ctrl.add(pts.get(0)); // close the curve
        int m = ctrl.size();

        // Estimate control-polygon length to determine sample density
        double polyLen = 0;
        for (int i = 1; i < m; i++) {
            polyLen += ctrl.get(i).pos.minus(ctrl.get(i - 1).pos).toDouble().length();
        }
        int samples = Math.max(m, (int) (polyLen * 2 + 1));

        // de Casteljau work buffer
        Vec3DDouble[] work = new Vec3DDouble[m];
        List<SplinePoint> result = new ArrayList<>(samples);
        for (int si = 0; si < samples; si++) {
            double t = (double) si / (samples - 1);
            for (int j = 0; j < m; j++) {
                work[j] = ctrl.get(j).pos.toDouble();
            }
            for (int r = 1; r < m; r++) {
                for (int j = 0; j < m - r; j++) {
                    work[j] = work[j].lerp(work[j + 1], t);
                }
            }
            result.add(SplinePoint.of(work[0], t));
        }
        return result;
    }

    /** Bresenham generates exact integers → floor. All other (smooth) curves → round to nearest block. */
    private static int blockCoord(double v, PathToolState.CurveType type) {
        return type == PathToolState.CurveType.BRESENHAM ? (int) Math.floor(v) : (int) Math.round(v);
    }

    /** Inserts linear interpolants so no consecutive pair is more than 1 block apart in 3D. */
    static List<SplinePoint> densify(List<SplinePoint> raw) {
        if (raw.size() < 2) return raw;
        List<SplinePoint> result = new ArrayList<>(raw.size() * 2);
        result.add(raw.get(0));
        for (int i = 1; i < raw.size(); i++) {
            SplinePoint a = raw.get(i - 1), b = raw.get(i);
            Vec3DDouble delta = b.pos().minus(a.pos());
            double dist = delta.length();
            if (dist > MAX_SEGMENT_VOXEL_DISTANCE) {
                int extra = (int) Math.ceil(dist);
                for (int j = 1; j <= extra; j++) {
                    double ft = (double) j / extra;
                    result.add(SplinePoint.of(
                            a.x() + delta.x() * ft,
                            a.y() + delta.y() * ft,
                            a.z() + delta.z() * ft,
                            a.t() + (b.t() - a.t()) * ft));
                }
            } else {
                result.add(b);
            }
        }
        return result;
    }

    static void addSphere(
            Map<Long, int[]> out,
            List<SphereSample> sphereSamples,
            int cx,
            int cy,
            int cz,
            float fx,
            float fy,
            float fz,
            float radius,
            PathToolState.PathPoint point,
            ItemStack activeBlock,
            long seed,
            boolean square,
            Mat3DFloat rotation) {
        PaletteState palette = point.palette;
        int[] bm = palette == null ? TileMaterial.data(point.block != null ? point.block : activeBlock) : null;
        if (palette == null && bm == null) return;
        if (radius <= 0f) {
            if (palette != null) bm = sample(palette, Vec3DInt.from(cx, cy, cz), seed);
            if (bm != null) out.put(ChangeProposal.packKey(cx, cy, cz), orient(bm, rotation));
            // Effective radius 0.5 means all 8 sub-voxels (±0.25 from center) are inside.
            sphereSamples.add(new SphereSample(Vec3DFloat.from(fx, fy, fz), 0.5f));
            return;
        }
        // Apply the global shape threshold (same passL2 logic as ShapeMath).
        float effectiveRadius = radius;

        // Clamp so the sphere sample always covers all 8 sub-voxels of the center block.
        // Without this, small interpolated radii produce a SphereSample so small that smooth()
        // marks the center block as air and removes it, creating gaps in the path.
        float sphereSampleRadius = Math.max(effectiveRadius, (float) (Math.sqrt(3.0) / 4.0));
        // Use true float position so sub-voxel SDF is accurate for diagonal path segments.
        sphereSamples.add(new SphereSample(Vec3DFloat.from(fx, fy, fz), sphereSampleRadius));

        int iRadius = (int) Math.ceil(effectiveRadius);
        Vec3DInt center = Vec3DInt.from(cx, cy, cz);
        Vec3DInt radiusVec = Vec3DInt.from(iRadius);
        int[] fixed = bm;
        Vec3DInt.forEachInclusive(radiusVec.negate(), radiusVec, offset -> {
            Vec3DInt world = center.plus(offset);
            float dx = world.x() - fx, dy = world.y() - fy, dz = world.z() - fz;
            if (offset.equals(Vec3DInt.ZERO) || inside(dx, dy, dz, effectiveRadius, square)) {
                int[] value = palette == null ? fixed : sample(palette, world, seed);
                if (value != null) out.put(ChangeProposal.packKey(world), orient(value, rotation));
            }
        });
    }

    /**
     * Stamps a blueprint (or clipboard) at evenly-spaced arc-length intervals along the path.
     * Null or empty offsets → returns empty list.
     */
    static boolean inside(float dx, float dy, float dz, float radius, boolean square) {
        return square
                ? Math.max(Math.max(Math.abs(dx), Math.abs(dy)), Math.abs(dz)) <= radius
                : dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    private static int[] orient(int[] value, Mat3DFloat rotation) {
        if (rotation.equals(Mat3DFloat.IDENTITY)) return value;
        Block block = Block.getBlockById(value[0]);
        if (value.length == 2) return new int[] {value[0], BlockMetaRotator.rotateOrKeep(block, value[1], rotation)};
        int transform = TileTransform.stamp(rotation, Vec3DFloat.ONE);
        if (value.length >= 4 && TileMaterial.generated(value[3]))
            return TileMaterial.orientFixture(value, transform, block);
        if (value.length == 3) return new int[] {value[0], value[1], value[2], transform};
        return value;
    }

    static List<int[]> computeStampPathBlocks(
            PathToolState state, List<ClipboardBlock> offsets, Vec3DInt clipDim, List<SplinePoint> spline) {
        if (offsets == null || offsets.isEmpty() || spline.isEmpty()) return new ArrayList<>();

        Map<Long, int[]> out = new HashMap<>();
        double arcSoFar = 0;
        double spacing = Math.max(.5, state.stampSpacing);
        var names = new ArrayList<String>();
        names.add(
                state.stampBlueprint == null ? SelectionState.INSTANCE.blueprintSource() : state.stampBlueprint.name());
        var variants = new ArrayList<List<ClipboardBlock>>();
        variants.add(offsets);
        var dimensions = new ArrayList<Vec3DInt>();
        dimensions.add(clipDim);
        for (var bp : state.otherBlueprints) {
            var rows = BlueprintMaterials.resolve(bp.placementOffsets(), state.allowPartial);
            if (rows == null) {
                StatusBar.INSTANCE.showMessage("dimensium.stamp.missing");
                return new ArrayList<>();
            }
            if (!rows.isEmpty()) {
                names.add(bp.name());
                variants.add(rows);
                dimensions.add(bp.clipDim());
            }
        }
        Random random = new Random(state.interpSeed);
        int choice = random.nextInt(variants.size());
        double nextStamp = 0;
        int group = 1;
        SplinePoint prev = spline.get(0);
        for (int i = 1; i < spline.size(); i++) {
            SplinePoint cur = spline.get(i);
            var delta = cur.pos().minus(prev.pos());
            double segment = delta.length();
            while (segment > 0 && nextStamp <= arcSoFar + segment) {
                double t = (nextStamp - arcSoFar) / segment;
                var point = SplinePoint.of(prev.pos().plus(delta.times(t)), t);
                var transform = options(state, spline, i - 1, group - 1);
                var size = dimensions.get(choice);
                state.usage.begin(group, names.get(choice));
                placeStamp(out, variants.get(choice), size, point, transform, group++, state.usage);
                int next = random.nextInt(variants.size());
                var n = dimensions.get(next);
                var nextScale = options(state, spline, i, group - 1).scale();
                nextStamp += variants.size() == 1
                        ? spacing
                        : Math.max(spacing, (extent(size, transform.scale()) + extent(n, nextScale)) * .5);
                choice = next;
            }
            arcSoFar += segment;
            prev = cur;
        }
        if (group == 1) {
            state.usage.begin(1, names.get(choice));
            placeStamp(
                    out,
                    variants.get(choice),
                    dimensions.get(choice),
                    prev,
                    options(state, spline, 0, 0),
                    1,
                    state.usage);
        }
        return ChangeProposal.mapToOps(out);
    }

    /**
     * Computes a rotation matrix aligning the stamp's +Z axis with the path tangent at index i.
     * If orientPitch is true also tilts around X to follow vertical slope.
     */
    private static double extent(Vec3DInt size, Vec3DFloat scale) {
        return Math.max(Math.abs(size.x() * scale.x()), Math.abs(size.z() * scale.z()));
    }

    static Mat3DFloat tangentRotation(List<SplinePoint> spline, int i, boolean orientPitch) {
        int prev = Math.max(0, i - 1);
        int next = Math.min(spline.size() - 1, i + 1);
        Vec3DDouble tangent = spline.get(next).pos().minus(spline.get(prev).pos());
        double length = tangent.length();
        if (length < 1e-6) return Mat3DFloat.IDENTITY;

        double dx = tangent.x() / length;
        double dy = tangent.y() / length;
        double dz = tangent.z() / length;

        float yawDeg = (float) Math.toDegrees(Math.atan2(dx, dz));
        float pitchDeg = 0f;
        if (orientPitch) {
            double horizLen = Math.sqrt(dx * dx + dz * dz);
            pitchDeg = (float) Math.toDegrees(Math.atan2(-dy, horizLen));
        }
        return ShapeMath.buildRotationMatrix(pitchDeg, yawDeg, 0f);
    }

    private static PathStampOptions.Transform options(
            PathToolState state, List<SplinePoint> spline, int i, long index) {
        var tangent = state.orientYaw ? tangentRotation(spline, i, state.orientPitch) : Mat3DFloat.IDENTITY;
        return state.options.sample(tangent, state.stampOffset, state.interpSeed + index * 0x9E3779B97F4A7C15L);
    }

    private static void placeStamp(
            Map<Long, int[]> out,
            List<ClipboardBlock> offsets,
            Vec3DInt clipDim,
            SplinePoint center,
            PathStampOptions.Transform options,
            int group,
            BlueprintUsage.Batch usage) {
        Mat3DFloat axes = options.rotation();
        Vec3DFloat centerOffset = clipDim.minus(1).toFloat().times(.5f);
        int transform = -1;
        for (ClipboardBlock cb : offsets) {
            Block block = Block.getBlockFromName(cb.registryName());
            if (block == null) continue;
            var offset = cb.offset().toFloat().minus(centerOffset).times(options.scale());
            var position = Vec3DInt.round(
                    center.pos().plus(axes.mul(offset).plus(options.shift()).toDouble()));
            if (position.y() < 0 || position.y() > 255) continue;
            usage.mark(group, ChangeProposal.packKey(position));
            if (cb.kind() != 0) {
                if (transform < 0) transform = TileTransform.stamp(axes, options.scale());
                out.put(
                        ChangeProposal.packKey(position),
                        TileMaterial.orientFixture(cb.blockData(Block.getIdFromBlock(block)), transform, block));
                continue;
            }
            if (cb.snapshot() != 0) {
                if (transform < 0) transform = TileTransform.stamp(axes, options.scale());
                out.put(
                        ChangeProposal.packKey(position),
                        new int[] {Block.getIdFromBlock(block), cb.meta(), cb.snapshot(), transform, group});
                continue;
            }
            int meta = cb.meta();
            if (options.scale().x() < 0) meta = BlockMetaMirror.mirrorX(block, meta);
            if (options.scale().y() < 0) meta = BlockMetaMirror.mirrorY(block, meta);
            if (options.scale().z() < 0) meta = BlockMetaMirror.mirrorZ(block, meta);
            meta = BlockMetaRotator.rotateOrKeep(block, meta, axes);
            out.put(ChangeProposal.packKey(position), new int[] {Block.getIdFromBlock(block), meta});
        }
    }

    static Vec3DInt centeredOffset(Vec3DInt position, Vec3DInt size, Vec3DInt shift, Mat3DFloat axes) {
        Vec3DFloat local =
                position.toFloat().minus(size.minus(1).toFloat().times(0.5f)).plus(shift.toFloat());
        return Vec3DInt.round(axes.mul(local));
    }

    static List<SplinePoint> buildFullSpline(PathToolState state) {
        if (state.points.isEmpty()) return java.util.Collections.emptyList();
        if (state.points.size() == 1)
            return java.util.Collections.singletonList(
                    SplinePoint.of(state.points.get(0).pos.toDouble(), 0));
        List<PathToolState.PathPoint> pts = state.points;
        if (state.curveType == PathToolState.CurveType.CATMULL_ROM) {
            return densify(catmullRomAll(pts, state.looped));
        }
        if (state.curveType == PathToolState.CurveType.BEZIER) {
            return densify(bezierAll(pts, state.looped));
        }
        List<SplinePoint> result = new ArrayList<>();
        int segCount = state.looped ? pts.size() : pts.size() - 1;
        for (int seg = 0; seg < segCount; seg++) {
            PathToolState.PathPoint a = pts.get(seg);
            PathToolState.PathPoint b = pts.get((seg + 1) % pts.size());
            List<SplinePoint> segment =
                    switch (state.curveType) {
                        case BRESENHAM, CATMULL_ROM, BEZIER -> bresenhamSegment(a, b);
                        case DDA -> densify(ddaSegment(a, b));
                        case CATENARY -> densify(catenarySegment(a, b, state.catenarySlack));
                    };
            if (seg > 0 && !segment.isEmpty()) segment = segment.subList(1, segment.size());
            result.addAll(segment);
        }
        return result;
    }

    /**
     * For each (x, z) column in the output map, finds the lowest path block and fills downward
     * until a solid block is found in the world, using the same block type as the lowest path block.
     */
    private static void extendToGround(Map<Long, int[]> out) {
        // Find the lowest out-key per (x,z) column.
        Map<Long, Long> columnMinKey = new HashMap<>();
        for (long key : out.keySet()) {
            int x = ChangeProposal.unpackX(key);
            int y = ChangeProposal.unpackY(key);
            int z = ChangeProposal.unpackZ(key);
            long columnKey = ((long) x) << 32 | (z & 0xFFFFFFFFL);
            Long currentMin = columnMinKey.get(columnKey);
            if (currentMin == null || y < ChangeProposal.unpackY(currentMin)) {
                columnMinKey.put(columnKey, key);
            }
        }
        // Extend each column downward with a solid block.
        for (Map.Entry<Long, Long> entry : columnMinKey.entrySet()) {
            long columnKey = entry.getKey();
            int x = (int) (columnKey >> 32);
            int z = (int) (columnKey & 0xFFFFFFFFL);
            long minOutKey = entry.getValue();
            int minY = ChangeProposal.unpackY(minOutKey);
            int[] bm = out.get(minOutKey);
            // Stairs/slabs are not valid at the bottom when extending to ground — resolve to base solid.
            int[] resolved = bm.length == 2 ? BlockFamilyRegistry.resolveToBase(bm[0], bm[1]) : null;
            int[] fillBlock = resolved != null ? resolved : bm;
            if (resolved != null) {
                out.put(minOutKey, fillBlock);
            }
            for (int y = minY - 1; y >= 0; y--) {
                Block existing = WorldUtils.getBlock(Vec3DInt.from(x, y, z));
                if (existing != null && existing != Blocks.air) break;
                out.put(ChangeProposal.packKey(x, y, z), fillBlock);
            }
        }
    }

    private PathMath() {}
}

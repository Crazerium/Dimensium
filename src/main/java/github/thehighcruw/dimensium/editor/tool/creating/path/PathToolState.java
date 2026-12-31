/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardUtils;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

public class PathToolState implements WithAxisTranslationGizmo, WithPlaneTranslationGizmo {

    public static final PathToolState INSTANCE = new PathToolState();

    public static class PathPoint {

        public Vec3DInt pos;
        public int radius;
        public ItemStack block;
        public PaletteState palette;

        PathPoint copy() {
            PathPoint copy = new PathPoint(pos, radius, block);
            copy.palette = palette;
            return copy;
        }

        public PathPoint(Vec3DInt pos, int radius, ItemStack block) {
            this.pos = pos;
            this.radius = radius;
            this.block = block;
        }
    }

    public enum PathFillMode {
        BLOCKS("dimensium.ui.path.fill_mode.blocks"),
        STAMP("dimensium.ui.path.fill_mode.stamp");

        public final String labelKey;

        PathFillMode(String labelKey) {
            this.labelKey = labelKey;
        }
    }

    public enum CurveType {
        BRESENHAM("dimensium.ui.path.curve.bresenham"),
        DDA("dimensium.ui.path.curve.dda"),
        CATENARY("dimensium.ui.path.curve.catenary"),
        CATMULL_ROM("dimensium.ui.path.curve.catmull_rom"),
        BEZIER("dimensium.ui.path.curve.bezier");

        public final String labelKey;

        CurveType(String labelKey) {
            this.labelKey = labelKey;
        }
    }

    public enum PathInterp {
        NEAREST("dimensium.ui.path.interp.nearest"),
        LINEAR("dimensium.ui.path.interp.linear"),
        BEZIER("dimensium.ui.path.interp.bezier");

        public final String labelKey;

        PathInterp(String labelKey) {
            this.labelKey = labelKey;
        }
    }

    public final List<PathPoint> points = new ArrayList<>();
    public int selectedIndex = -1;
    public boolean sameRadius;
    public boolean sameMaterial;
    public boolean repeatMaterial;
    private PathPoint previousMaterial;
    public boolean adjustStamp;
    public final github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo stampRing =
            new github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo();
    Vec3DFloat rotationStart;
    Mat3DFloat tangentStart;

    public Vec3DFloat stampAngles() {
        var a = options.baseAngles();
        return firstRotation.mul(Mat3DFloat.fromEulerDeg(a.x(), a.y(), a.z())).toEulerDeg();
    }

    void startRing(int x, int y) {
        ringRecorded = false;
        rotationStart = stampAngles();
        tangentStart = firstRotation;
        stampRing.startDrag(x, y, handleCenter(), rotationStart);
    }

    void dragRing(int x, int y) {
        var a = github.thehighcruw.dimensium.editor.handler.AnchorSnap.applyRotGizmo(stampRing, rotationStart, x, y);
        var next = tangentStart
                .transpose()
                .mul(Mat3DFloat.fromEulerDeg(a.x(), a.y(), a.z()))
                .toEulerDeg();
        if (next.minus(options.baseAngles()).abs().max() < .01f) return;
        if (rotationStart != null && !ringRecorded) remember();
        ringRecorded = true;
        options.baseAngles(next);
        invalidatePath();
    }

    private boolean ringRecorded;

    public void finishRing() {
        stampRing.reset();
        ringRecorded = false;
    }

    public Vec3DInt stampOffset = Vec3DInt.ZERO;
    public Mat3DFloat firstRotation = Mat3DFloat.IDENTITY;
    public final List<Vec3DDouble> curve = new ArrayList<>();
    private int clipboardVersion = -1;
    private List<ClipboardBlock> clipboardCache;
    private final Deque<Snapshot> undo = new ArrayDeque<>();
    private final Deque<Snapshot> redo = new ArrayDeque<>();

    @Desugar
    private record Snapshot(
            List<PathPoint> points,
            int selected,
            Vec3DInt offset,
            boolean sameRadius,
            boolean sameMaterial,
            PathStampOptions stampOptions,
            Blueprint blueprint,
            List<Blueprint> others,
            boolean square,
            float spacing,
            boolean yaw,
            boolean pitch) {}

    private Snapshot snapshot() {
        List<PathPoint> copy = new ArrayList<>();
        for (PathPoint point : points) copy.add(point.copy());
        return new Snapshot(
                copy,
                selectedIndex,
                stampOffset,
                sameRadius,
                sameMaterial,
                options.copy(),
                stampBlueprint,
                new ArrayList<>(otherBlueprints),
                square,
                stampSpacing,
                orientYaw,
                orientPitch);
    }

    private long revision;

    public long revision() {
        return revision;
    }

    public void remember() {
        revision++;
        undo.push(snapshot());
        if (undo.size() > 64) undo.removeLast();
        redo.clear();
    }

    public int steps(boolean forward) {
        return (forward ? redo : undo).size();
    }

    public long historyBytes() {
        long bytes = 0;
        for (var stack : java.util.Arrays.asList(undo, redo))
            for (Snapshot snap : stack) bytes += 48 + snap.points().size() * 96L;
        return bytes;
    }

    public boolean hasStep(boolean forward) {
        return !(forward ? redo : undo).isEmpty();
    }

    public boolean changeStep(boolean forward) {
        if (!hasStep(forward)) return false;
        (forward ? undo : redo).push(snapshot());
        Snapshot target = (forward ? redo : undo).pop();
        points.clear();
        for (var point : target.points()) points.add(point.copy());
        stampOffset = target.offset();
        options.restore(target.stampOptions());
        stampBlueprint = target.blueprint();
        otherBlueprints.clear();
        otherBlueprints.addAll(target.others());
        square = target.square();
        stampSpacing = target.spacing();
        orientYaw = target.yaw();
        orientPitch = target.pitch();
        sameRadius = target.sameRadius();
        sameMaterial = target.sameMaterial();
        selectedIndex = target.selected();
        if (points.isEmpty()) adjustStamp = false;
        gizmo.reset();
        finishRing();
        planeGizmo.reset();
        invalidatePath();
        return true;
    }

    public void addPoint(PathPoint point) {
        remember();
        PathPoint previous = referencePoint();
        if (previous == null && repeatMaterial) previous = previousMaterial;
        if (previous != null) {
            if (sameRadius) point.radius = previous.radius;
            if (sameMaterial || repeatMaterial) {
                point.block = previous.block;
                point.palette = previous.palette;
            }
        }
        adjustStamp = false;
        selectedIndex = selectedPoint() == null ? points.size() : selectedIndex + (insertAfter ? 1 : 0);
        points.add(selectedIndex, point);
        gizmo.reset();
        invalidatePath();
    }

    public PathPoint referencePoint() {
        return selectedPoint() != null ? selectedPoint() : (points.isEmpty() ? null : points.get(0));
    }

    public void setRadius(PathPoint point, int radius) {
        for (PathPoint p : points) if (sameRadius || p == point) p.radius = radius;
        invalidatePath();
    }

    public void linkRadii(boolean linked) {
        if (linked == sameRadius) return;
        PathPoint ref = referencePoint();
        if (ref != null) remember();
        sameRadius = linked;
        if (linked && ref != null) setRadius(ref, ref.radius);
    }

    public void linkMaterials(boolean linked) {
        if (linked == sameMaterial) return;
        PathPoint ref = referencePoint();
        if (ref != null) remember();
        sameMaterial = linked;
        if (linked && ref != null) applyMaterial(ref, ref.block, ref.palette);
    }

    public void setMaterial(PathPoint point, ItemStack block, PaletteState palette) {
        if (!points.contains(point)) return;
        remember();
        applyMaterial(point, block, palette);
    }

    private void applyMaterial(PathPoint point, ItemStack block, PaletteState palette) {
        for (PathPoint p : points)
            if (sameMaterial || p == point) {
                p.block = block;
                p.palette = palette;
            }
        invalidatePath();
    }

    public boolean movingStamp() {
        return adjustStamp && fillMode == PathFillMode.STAMP && !points.isEmpty();
    }

    public Vec3DDouble handleCenter() {
        if (!movingStamp()) return selectedPoint().pos.toDouble().plus(0.5);
        return points.get(0)
                .pos
                .toDouble()
                .plus(0.5)
                .plus(firstRotation.mul(stampOffset.toFloat()).toDouble());
    }

    public Vec3DFloat handleRotation() {
        return movingStamp() ? firstRotation.toEulerDeg() : Vec3DFloat.ZERO;
    }

    public List<ClipboardBlock> clipboardBlocks(SelectionState selection) {
        if (clipboardVersion != selection.clipboardVersion || clipboardCache == null) {
            clipboardCache = ClipboardUtils.toOffsets(selection.clipboard);
            clipboardVersion = selection.clipboardVersion;
        }
        return clipboardCache;
    }

    public CurveType curveType = CurveType.BRESENHAM;
    public boolean looped = false;
    public float catenarySlack = 0.5f;
    public PathInterp interp = PathInterp.NEAREST;
    public long interpSeed = ThreadLocalRandom.current().nextLong();

    public PathFillMode fillMode = PathFillMode.BLOCKS;
    /** Replace eligible slope blocks with correctly oriented stairs. Only applied in BLOCKS fill mode. */
    public boolean useStairsAndSlabs = false;
    /** Extend each path column downward until a solid surface is reached. Only applied in BLOCKS fill mode. */
    public boolean extendToGround = false;
    /** When true, existing non-air blocks are not overridden. */
    public boolean allowPartial = DimensiumConfig.partialByDefault();

    public ChangeProposal pendingStamp;

    public boolean keepExisting = false;
    /** Blueprint to stamp along path. Null means use current clipboard. */
    public Blueprint stampBlueprint = null;

    public final List<Blueprint> otherBlueprints = new ArrayList<>();
    public boolean square;
    public BlueprintUsage.Batch usage = new BlueprintUsage.Batch();

    public void clearBlueprints() {
        stampBlueprint = null;
        otherBlueprints.clear();
        invalidatePath();
    }

    public void addBlueprints(List<Blueprint> added) {
        remember();
        for (var bp : added) {
            if (stampBlueprint == null) stampBlueprint = bp;
            else otherBlueprints.add(bp);
        }
        invalidatePath();
    }

    public void removeBlueprint(int index) {
        remember();
        if (index == 0) stampBlueprint = otherBlueprints.isEmpty() ? null : otherBlueprints.remove(0);
        else otherBlueprints.remove(index - 1);
        invalidatePath();
    }

    /** Arc-length distance between stamp placements in blocks. */
    public float stampSpacing = 4;

    public boolean insertAfter = true;
    public final PathStampOptions options = new PathStampOptions();
    /** Rotate stamp around Y axis to align with path tangent direction. */
    public boolean orientYaw = false;
    /** Also rotate stamp around X axis to follow vertical slope of path. Only applied when orientYaw is true. */
    public boolean orientPitch = false;

    public ChangeProposal preview = null;

    private final TranslationGizmo gizmo = new TranslationGizmo();
    private final PlaneTranslationGizmo planeGizmo = new PlaneTranslationGizmo();

    @Override
    public TranslationGizmo getAxisTranslationGizmo() {
        return gizmo;
    }

    @Override
    public PlaneTranslationGizmo getPlaneTranslationGizmo() {
        return planeGizmo;
    }

    private String cachedKey = "";

    public void invalidatePath() {
        cachedKey = "";
        usage = new BlueprintUsage.Batch();
        preview = null;
        curve.clear();
    }

    public void clearPoints() {
        if (points.isEmpty()) return;
        remember();
        points.clear();
        selectedIndex = -1;
        adjustStamp = false;
        gizmo.reset();
        finishRing();
        planeGizmo.reset();
        invalidatePath();
    }

    public void splitPoint() {
        if (selectedPoint() == null) return;
        remember();
        PathPoint a = selectedPoint(), b = a.copy();
        Vec3DInt origin = a.pos;
        if (selectedIndex > 0) a.pos = nearby(origin, points.get(selectedIndex - 1).pos);
        if (selectedIndex + 1 < points.size()) b.pos = nearby(origin, points.get(selectedIndex + 1).pos);
        if (a.pos.equals(b.pos)) b.pos = origin.plus(1, 0, 0);
        points.add(++selectedIndex, b);
        adjustStamp = false;
        gizmo.reset();
        finishRing();
        planeGizmo.reset();
        invalidatePath();
    }

    private static Vec3DInt nearby(Vec3DInt p, Vec3DInt q) {
        var delta = q.toDouble().minus(p.toDouble());
        if (delta.length() < 2) return p;
        return Vec3DInt.round(p.toDouble().plus(delta.times(1d / delta.length())));
    }

    public void removeCurrentPoint() {
        if (selectedPoint() == null) return;
        remember();
        int idx = selectedIndex;
        points.remove(idx);
        selectedIndex = points.isEmpty() ? -1 : Math.min(idx, points.size() - 1);
        adjustStamp = false;
        finishRing();
        planeGizmo.reset();
        getAxisTranslationGizmo().reset();
        invalidatePath();
    }

    public PathPoint selectedPoint() {
        if (selectedIndex < 0 || selectedIndex >= points.size()) return null;
        return points.get(selectedIndex);
    }

    public void finishPath() {
        PathPoint previous = referencePoint();
        clear();
        if (repeatMaterial && previous != null) previousMaterial = previous.copy();
    }

    /** Keep the editable parameters with the matching world transaction for this session. */
    public Runnable restoreAction() {
        Snapshot saved = snapshot();
        var edits = new ArrayDeque<>(undo);
        var type = curveType;
        var mode = fillMode;
        var blueprint = stampBlueprint;
        var interpolation = interp;
        long seed = interpSeed;
        boolean loop = looped,
                steps = useStairsAndSlabs,
                ground = extendToGround,
                keep = keepExisting,
                yaw = orientYaw,
                pitch = orientPitch;
        float spacing = stampSpacing;
        float slack = catenarySlack;
        return () -> {
            clear();
            undo.addAll(edits);
            curveType = type;
            fillMode = mode;
            stampBlueprint = blueprint;
            otherBlueprints.clear();
            otherBlueprints.addAll(saved.others());
            square = saved.square();
            interp = interpolation;
            interpSeed = seed;
            looped = loop;
            useStairsAndSlabs = steps;
            extendToGround = ground;
            keepExisting = keep;
            orientYaw = yaw;
            orientPitch = pitch;
            stampSpacing = spacing;
            catenarySlack = slack;
            for (var p : saved.points()) points.add(p.copy());
            stampOffset = saved.offset();
            options.restore(saved.stampOptions());
            sameRadius = saved.sameRadius();
            sameMaterial = saved.sameMaterial();
            selectedIndex = saved.selected();
            invalidatePath();
        };
    }

    public void clear() {
        pendingStamp = null;
        revision++;
        previousMaterial = null;
        undo.clear();
        redo.clear();
        curve.clear();
        clipboardCache = null;
        adjustStamp = false;
        stampOffset = Vec3DInt.ZERO;
        points.clear();
        selectedIndex = -1;
        gizmo.reset();
        finishRing();
        planeGizmo.reset();
        invalidatePath();
    }

    public void rebuildIfNeeded(ItemStack activeBlock, List<ClipboardBlock> activeClipboard, Vec3DInt activeClipDim) {
        if (points.isEmpty()) {
            invalidatePath();
            return;
        }
        String key = buildKey(activeBlock, activeClipboard, activeClipDim);
        if (key.equals(cachedKey)) return;
        cachedKey = key;
        usage = new BlueprintUsage.Batch();
        curve.clear();
        firstRotation = Mat3DFloat.IDENTITY;
        List<SplinePoint> spline = PathMath.buildFullSpline(this);
        for (SplinePoint point : spline) curve.add(point.pos().plus(0.5));
        if (orientYaw && spline.size() > 1) firstRotation = PathMath.tangentRotation(spline, 0, orientPitch);
        if (fillMode == PathFillMode.STAMP) {
            if (stampBlueprint != null) {
                activeClipDim = stampBlueprint.clipDim();
                activeClipboard = stampBlueprint.placementOffsets();
            } else if (!allowPartial
                    && SelectionState.INSTANCE.clipboardReport().missing() > 0) activeClipboard = null;
            activeClipboard = BlueprintMaterials.resolve(activeClipboard, allowPartial);
            if (activeClipboard == null) {
                preview = null;
                StatusBar.INSTANCE.showMessage("dimensium.stamp.missing");
                return;
            }
        }
        List<int[]> blocks;
        try {
            blocks = fillMode == PathFillMode.STAMP
                    ? PathMath.computeStampPathBlocks(this, activeClipboard, activeClipDim, spline)
                    : PathMath.computePathBlocks(this, activeBlock);
        } catch (StampVoxels.Limit failure) {
            preview = null;
            usage = new BlueprintUsage.Batch();
            StatusBar.INSTANCE.showMessage("dimensium.stamp.limit", DimensiumConfig.maxStampBlocks);
            return;
        }
        if (blocks.isEmpty()) {
            preview = null;
            return;
        }
        preview = ChangeProposal.fromBlockList(blocks);
    }

    private String buildKey(ItemStack activeBlock, List<ClipboardBlock> activeClipboard, Vec3DInt activeClipDim) {
        StringBuilder sb = new StringBuilder();
        sb.append(square).append(options.signature()).append(allowPartial);
        sb.append(curveType.ordinal())
                .append(',')
                .append(looped)
                .append(',')
                .append(catenarySlack)
                .append(',')
                .append(interp.ordinal())
                .append(',')
                .append(interpSeed)
                .append(',')
                .append(fillMode.ordinal())
                .append(',')
                .append(stampSpacing)
                .append(',')
                .append(orientYaw)
                .append(',')
                .append(orientPitch)
                .append(',')
                .append(useStairsAndSlabs)
                .append(',')
                .append(extendToGround)
                .append(',');
        if (fillMode == PathFillMode.STAMP) {
            for (var bp : otherBlueprints) sb.append(':').append(System.identityHashCode(bp));
            sb.append(System.identityHashCode(stampBlueprint))
                    .append(stampOffset)
                    .append(':')
                    .append(System.identityHashCode(activeClipboard))
                    .append(activeClipDim);
        }
        for (PathPoint pt : points) {
            sb.append(pt.pos.x())
                    .append(',')
                    .append(pt.pos.y())
                    .append(',')
                    .append(pt.pos.z())
                    .append(',')
                    .append(pt.radius)
                    .append(',');
            ItemStack blockForPoint = pt.block != null ? pt.block : activeBlock;
            if (pt.palette != null) {
                sb.append(System.identityHashCode(pt.palette));
                for (var stack : pt.palette.palette) sb.append(':').append(System.identityHashCode(stack));
                sb.append(pt.palette.paletteWeights);
            }
            if (blockForPoint != null) {
                sb.append(Block.getIdFromBlock(Block.getBlockFromItem(blockForPoint.getItem())))
                        .append(',')
                        .append(blockForPoint.getItemDamage())
                        .append(':')
                        .append(System.identityHashCode(blockForPoint.getTagCompound()))
                        .append(';');
            } else {
                sb.append("null;");
            }
        }
        return sb.toString();
    }
}

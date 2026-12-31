/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.MoveCommand;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.history.TilePlacement;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithRotationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithScalingGizmo;
import github.thehighcruw.dimensium.editor.tool.state.GroundSnap;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.PasteHistory;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PreviewLayout;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ViewPlaneGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

/**
 * Client-side state for the Move tool.
 * Owns its own block snapshot — never touches SelectionState.clipboard.
 */
public class MoveToolState
        implements MoveCommand.Target,
                WithAxisTranslationGizmo,
                WithPlaneTranslationGizmo,
                WithRotationGizmo,
                WithScalingGizmo {

    public static final MoveToolState INSTANCE = new MoveToolState();

    public boolean active = false;
    public final MoveCommand command = new MoveCommand();
    public final PasteHistory history = new PasteHistory();

    public PasteHistory.Pose pose() {
        return new PasteHistory.Pose(delta, rot, scale, corners.offsets, worldScale);
    }

    public void restorePose(PasteHistory.Pose pose) {
        corners.offsets = pose.corners();
        worldScale = pose.worldScale();
        delta = pose.position();
        rot = pose.rotation();
        scale = pose.scale();
        invalidateGhost();
    }

    public void recordPose() {
        if (active) history.recordPose(pose());
    }

    public boolean useWorldRotation() {
        return worldRotation;
    }

    public boolean step(boolean forward) {
        if (!active || isAnyGizmoDragging() || command.active() || history.steps() == 0) return false;
        var pose = history.changeStep(forward ? 1 : -1);
        if (pose != null) restorePose(pose);
        return true;
    }

    public String stepName(int i) {
        var action = history.action(i);
        return action == null ? null : I18n.format("dimensium.preview." + action);
    }

    public boolean worldAxes;
    public boolean selectionOnly;

    public boolean hidingSource() {
        return hideSource && !selectionOnly;
    }

    public Set<Long> transformedSelection() {
        if (!selectionOnly || clipped || ghostBlocks == null || ghostBlocks.isEmpty())
            return java.util.Collections.emptySet();
        var result = new java.util.HashSet<Long>();
        for (var row : ghostBlocks) result.add(SelectionState.pack(Vec3DInt.from(row[0], row[1], row[2])));
        return result;
    }

    public boolean worldScale, hideSource = true;
    public final CornerStretch corners = new CornerStretch();

    public Vec3DFloat scalingAxes() {
        return worldScale ? Vec3DFloat.ZERO : rot;
    }

    public Vec3DFloat pivotOffset() {
        if (!worldScale) return pivot.worldOffset(scale, rot);
        return pivot.worldOffset(Vec3DFloat.ONE, rot).times(scale);
    }

    private Vec3DFloat worldFactors() {
        return worldScale ? scale : Vec3DFloat.ONE;
    }

    public boolean worldRotation;

    public Vec3DFloat rotationAxes() {
        return worldRotation ? Vec3DFloat.ZERO : rot;
    }

    public boolean snapToGround;

    public Vec3DFloat translationRotation() {
        return worldAxes ? Vec3DFloat.ZERO : rot;
    }

    public void dropToGround(World world) {
        if (!active) return;
        rebuildIfNeeded();
        if (whenReady(() -> dropToGround(world))) return;
        if (ghostBlocks == null || ghostBlocks.isEmpty()) return;
        int bottom = Integer.MAX_VALUE;
        for (int[] block : ghostBlocks) bottom = Math.min(bottom, block[1]);
        int shift = GroundSnap.offset(world, gizmoPos(), bottom, snapshot.keySet());
        if (shift != 0) {
            delta = delta.plus(Vec3DFloat.from(0, shift, 0));
            rebuildIfNeeded();
        }
    }

    /** SelectionState.renderVersion at the time of last activation — used to detect selection changes. */
    public long capturedSelVersion = -2;

    /** Center of mass of the original selection (block centers averaged). */
    public Vec3DFloat cm = Vec3DFloat.ZERO;

    /** Float translation delta applied by the gizmo drag. */
    public Vec3DFloat delta = Vec3DFloat.ZERO;

    /** Rotation angles in degrees (X→Y→Z). */
    public Vec3DFloat rot = Vec3DFloat.ZERO;
    /** Rotation snapshot at the start of a rotation drag. */
    public Vec3DFloat rotDragBase = Vec3DFloat.ZERO;

    /** Per-axis scale factors — resamples the selection via nearest-neighbour into a scaled bounding box. */
    public Vec3DFloat scale = Vec3DFloat.ONE;

    public final TransformPivot pivot = new TransformPivot();

    public void resize(Vec3DFloat next) {
        SelectionState sel = SelectionState.INSTANCE;
        Vec3DInt dim = Vec3DInt.from(sel.width(), sel.height(), sel.depth());
        Vec3DFloat size = TransformPivot.dimensions(dim, next);
        if (size.max() > 4096 || size.x() * size.y() * size.z() > 16777216) return;
        if (worldScale && pivot.custom())
            delta = delta.plus(pivot.worldOffset(Vec3DFloat.ONE, rot).times(scale.minus(next)));
        else delta = delta.plus(pivot.shift(dim, scale, next, scalingAxes()));
        scale = next;
        invalidateGhost();
    }

    public void rotate(Vec3DFloat next) {
        delta = delta.plus(
                worldScale ? pivot.rotate(rot, next, Vec3DFloat.ONE).times(scale) : pivot.rotate(rot, next, scale));
        rot = next;
        invalidateGhost();
    }

    /**
     * Own snapshot of blocks being moved: world-packed key → BlockData.
     * Captured from world on activation; does NOT touch sel.clipboard.
     */
    private Map<Long, SelectionState.BlockData> snapshot = null;

    /**
     * Pre-transformed ghost positions: [worldX, worldY, worldZ, blockId, meta].
     * Null = needs rebuild.
     */
    public List<int[]> ghostBlocks = null;

    public ChangeProposal preview = null;

    public final ViewPlaneGizmo viewPlaneGizmo = new ViewPlaneGizmo();
    private final PlaneTranslationGizmo planeGizmo = new PlaneTranslationGizmo();
    private final ScalingGizmo scalingGizmo = new ScalingGizmo();
    private final TranslationGizmo gizmo = new TranslationGizmo();
    private final RotationGizmo rotGizmo = new RotationGizmo();

    @Override
    public TranslationGizmo getAxisTranslationGizmo() {
        return gizmo;
    }

    @Override
    public PlaneTranslationGizmo getPlaneTranslationGizmo() {
        return planeGizmo;
    }

    @Override
    public RotationGizmo getRotationGizmo() {
        return rotGizmo;
    }

    @Override
    public ScalingGizmo getScalingGizmo() {
        return scalingGizmo;
    }

    // Cache keys for ghost rebuild
    private Vec3DFloat lastDelta = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    private Vec3DFloat lastRot = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    private Vec3DFloat lastScale = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    private int snapshotVersion = -1;
    private int currentSnapshotVersion = 0;

    /** Activate by reading block data from the world. Called by SelectionRenderer. */
    private boolean remote;

    public void activate(SelectionState sel, World world) {
        activate(sel, world, 0);
    }

    /** A capture can complete asynchronously. Start the requested transform only after the snapshot is ready. */
    private final Set<Long> protectedCells = new java.util.HashSet<>();

    public int skippedCount() {
        return protectedCells.size();
    }

    public void activateAvailable(SelectionState sel) {
        activateAvailable(sel, 0);
    }

    private void activateAvailable(SelectionState sel, int transformKey) {
        cancel();
        failedVersion = sel.renderVersion;
        var report = new ClipboardReport();
        var origin = sel.min();
        if (!RemoteSelection.availableForMove(report, data -> {
            if (DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.MOVE) return;
            remote = true;
            snapshot = data;
            protectedCells.clear();
            for (var positions : report.groups(false).values())
                for (var pos : positions) protectedCells.add(SelectionState.pack(origin.plus(pos)));
            computeCoM(sel);
            start(sel, transformKey);
        })) StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
    }

    public void activate(SelectionState sel, World world, int transformKey) {
        protectedCells.clear();
        remote = false;
        if (!sel.hasSelection()) return;
        computeCoM(sel);
        snapshot = new HashMap<>();
        if (selectionOnly) {
            var cell = new SelectionState.BlockData(Blocks.stone, 0, 0);
            for (long key : sel.getSelectedBlocks()) snapshot.put(key, cell);
            start(sel, transformKey);
            return;
        }
        var result = sel.readSelection(world, (pos, data) -> snapshot.put(SelectionState.pack(pos), data));
        if (result != SelectionState.CaptureResult.SUCCESS) {
            if (DimensiumConfig.forceErase
                    && (result == SelectionState.CaptureResult.UNSUPPORTED
                            || result == SelectionState.CaptureResult.UNLOADED)) {
                activateAvailable(sel, transformKey);
                return;
            }
            cancel();
            failedVersion = sel.renderVersion;
            if (result == SelectionState.CaptureResult.UNLOADED
                    && RemoteSelection.request(data -> {
                        if (DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.MOVE) return;
                        snapshot = data;
                        remote = true;
                        computeCoM(sel);
                        start(sel, transformKey);
                    })) return;
            EditorActions.reportCaptureFailure(result);
            return;
        }
        start(sel, transformKey);
    }

    private void start(SelectionState sel, int transformKey) {
        failedVersion = -1;
        currentSnapshotVersion++;
        reset();
        capturedSelVersion = sel.renderVersion;
        active = true;
        updateMask();
        recordPose();
        if (transformKey != 0) command.key(this, transformKey, '\0', 0);
    }

    public long submittedVersion = -1;
    public long failedVersion = -1;
    private boolean clipped, translatable;
    private Vec3DInt origin = Vec3DInt.ZERO;

    public Vec3DInt previewOrigin() {
        return origin;
    }

    private Inputs inputs;

    private final class Inputs {

        final int version = snapshotVersion;
        final Map<net.minecraft.block.Block, Integer> ids = new java.util.IdentityHashMap<>();
        final Set<Integer> linked = new java.util.HashSet<>(), solids = new java.util.HashSet<>();

        int[] operation(SelectionState.BlockData data, Vec3DInt pos, int meta) {
            int id = ids.get(data.block());
            return data.snapshot() == 0
                    ? pos.toBlockOp(id, meta)
                    : new int[] {pos.x(), pos.y(), pos.z(), id, data.meta(), data.snapshot()};
        }

        Map<Long, SelectionState.BlockData> localLookup = new HashMap<>(snapshot.size());
        int lMinX = Integer.MAX_VALUE, lMinY = Integer.MAX_VALUE, lMinZ = Integer.MAX_VALUE;
        int lMaxX = Integer.MIN_VALUE, lMaxY = Integer.MIN_VALUE, lMaxZ = Integer.MIN_VALUE;
        float fMinX = Float.MAX_VALUE, fMinY = Float.MAX_VALUE, fMinZ = Float.MAX_VALUE;
        float fMaxX = -Float.MAX_VALUE, fMaxY = -Float.MAX_VALUE, fMaxZ = -Float.MAX_VALUE;

        Inputs() {
            var known = new java.util.HashSet<Integer>();
            for (Map.Entry<Long, SelectionState.BlockData> e : snapshot.entrySet()) {
                Vec3DInt wv = SelectionState.unpack(e.getKey());
                Vec3DFloat centered = wv.toFloat().plus(0.5f).minus(cm);
                Vec3DInt lk = Vec3DInt.floor(centered);
                var data = e.getValue();
                int id = ids.computeIfAbsent(data.block(), net.minecraft.block.Block::getIdFromBlock);
                if (data.snapshot() > 0 && TileVisuals.INSTANCE.linked(data.snapshot())) linked.add(data.snapshot());
                int key = id << 16 | (data.meta() & 65535);
                if (data.snapshot() == 0 && known.add(key) && PreviewLayout.solid(data.block(), data.meta()))
                    solids.add(key);
                localLookup.put(ChangeProposal.packKey(lk), data);
                if (lk.x() < lMinX) lMinX = lk.x();
                if (lk.y() < lMinY) lMinY = lk.y();
                if (lk.z() < lMinZ) lMinZ = lk.z();
                if (lk.x() > lMaxX) lMaxX = lk.x();
                if (lk.y() > lMaxY) lMaxY = lk.y();
                if (lk.z() > lMaxZ) lMaxZ = lk.z();
                if (centered.x() < fMinX) fMinX = centered.x();
                if (centered.y() < fMinY) fMinY = centered.y();
                if (centered.z() < fMinZ) fMinZ = centered.z();
                if (centered.x() > fMaxX) fMaxX = centered.x();
                if (centered.y() > fMaxY) fMaxY = centered.y();
                if (centered.z() > fMaxZ) fMaxZ = centered.z();
            }
        }
    }

    private static Vec3DInt cellDelta(Vec3DFloat d) {
        return Vec3DInt.from((int) Math.ceil(d.x() - .5), (int) Math.ceil(d.y() - .5), (int) Math.ceil(d.z() - .5));
    }

    /** Reject a stale preview or a transform that drops special block data. */
    public boolean validMove(World world, boolean approximate) {
        if (clipped || snapshot == null || ghostBlocks == null || ghostBlocks.isEmpty()) return false;
        if (!protectedCells.isEmpty())
            for (var row : ghostBlocks)
                if (protectedCells.contains(SelectionState.pack(Vec3DInt.from(row[0], row[1], row[2])))) return false;
        Set<Integer> handles = new java.util.HashSet<>();
        for (var entry : snapshot.entrySet()) {
            Vec3DInt pos = SelectionState.unpack(entry.getKey());
            var source = entry.getValue();
            if (source.snapshot() != 0) handles.add(source.snapshot());
            if (remote && !world.blockExists(pos.x(), pos.y(), pos.z())) continue;
            if (world.getBlock(pos.x(), pos.y(), pos.z()) != source.block()
                    || world.getBlockMetadata(pos.x(), pos.y(), pos.z()) != source.meta()) return false;
        }
        boolean exact = corners.offsets.isEmpty()
                && TileTransform.encode(ShapeMath.buildRotationMatrix(rot.x(), rot.y(), rot.z()), scale) < 48;
        return TileTransform.validHandles(handles, ghostBlocks, exact, approximate);
    }

    /** Place first. Overlapping positions must have only one before/after pair for Undo. */
    static List<int[]> plan(Set<Long> sources, List<int[]> destinations) {
        Set<Long> remaining = new java.util.HashSet<>(sources);
        for (int[] op : destinations) remaining.remove(SelectionState.pack(Vec3DInt.from(op[0], op[1], op[2])));
        List<int[]> ops = new ArrayList<>(destinations.size() + remaining.size());
        ops.addAll(destinations);
        for (long key : remaining) ops.add(SelectionState.unpack(key).toBlockOp(0, 0));
        return ops;
    }

    public List<int[]> plannedMove() {
        var ops = plan(snapshot.keySet(), ghostBlocks);
        ops.replaceAll(op -> {
            var data = snapshot.get(SelectionState.pack(Vec3DInt.from(op[0], op[1], op[2])));
            return data == null || !remote && data.snapshot() == 0 ? op : SourceGuard.expect(op, data);
        });
        return ops;
    }

    // Match the published geometry, not the next pose still baking on the worker.
    private boolean previewAtSource;

    static boolean atSource(boolean plain, boolean mirrored, Vec3DFloat delta) {
        return plain && !mirrored && cellDelta(delta).equals(Vec3DInt.ZERO);
    }

    public boolean showingOriginal() {
        return previewAtSource && !selectionOnly;
    }

    public void updateMask() {
        boolean visible = ViewState.INSTANCE.showSelection;
        boolean hide = active && visible && hidingSource() && preview != null && !previewAtSource;
        MoveRenderMask.publish(hide && snapshot != null ? snapshot.keySet() : null);
    }

    public void cancel() {
        MoveRenderMask.publish(null);
        MirrorOrigin.MOVE.clear();
        active = false;
        snapshot = null;
        previewAtSource = false;
        inputs = null;
        protectedCells.clear();
        preview = null;
        reset();
    }

    /** World-space gizmo anchor = center of mass + translation delta. */
    public Vec3DDouble gizmoPos() {
        return cm.plus(delta).toDouble();
    }

    public void invalidateGhost() {
        stopBake();
        lastDelta = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
        ghostBlocks = null;
    }

    /**
     * Recompute ghost blocks and preview when translation, rotation, scale, or snapshot changes.
     * No-op if nothing changed.
     */
    public void rebuildIfNeeded() {
        if (snapshot == null || snapshot.isEmpty()) return;
        if (lastDelta.equals(delta)
                && lastRot.equals(rot)
                && lastScale.equals(scale)
                && snapshotVersion == currentSnapshotVersion) return;

        stopBake();
        boolean reuse = ghostBlocks != null
                && preview != null
                && snapshotVersion == currentSnapshotVersion
                && !clipped
                && lastRot.equals(rot)
                && lastScale.equals(scale)
                && hidingSource()
                && translatable
                && !MirrorOrigin.MOVE.enabled()
                && !corners.deformed();
        var prior = lastDelta;
        lastDelta = delta;
        lastRot = rot;
        lastScale = scale;
        snapshotVersion = currentSnapshotVersion;

        // Build local-space nearest-neighbour lookup with bbox tracking.

        if (inputs == null || inputs.version != snapshotVersion) inputs = new Inputs();
        var localLookup = inputs.localLookup;
        int lMinX = inputs.lMinX, lMinY = inputs.lMinY, lMinZ = inputs.lMinZ;
        int bboxW = inputs.lMaxX - lMinX + 1;
        int bboxH = inputs.lMaxY - lMinY + 1;
        int bboxD = inputs.lMaxZ - lMinZ + 1;
        var local = worldScale ? Vec3DFloat.ONE : scale;
        var factors = worldFactors();
        if (factors.x() == 0 || factors.y() == 0 || factors.z() == 0) {
            preview = null;
            ghostBlocks = null;
            clipped = true;
            return;
        }
        int scaledW = Math.max(1, Math.round(bboxW * Math.abs(local.x())));
        int scaledH = Math.max(1, Math.round(bboxH * Math.abs(local.y())));
        int scaledD = Math.max(1, Math.round(bboxD * Math.abs(local.z())));
        // Use exact float min/max to preserve correct world positions under nearest-neighbour resampling.
        Vec3DFloat bboxFloatCenter = Vec3DFloat.from(
                (inputs.fMinX + inputs.fMaxX) / 2f,
                (inputs.fMinY + inputs.fMaxY) / 2f,
                (inputs.fMinZ + inputs.fMaxZ) / 2f);
        Vec3DFloat scaledCenter = Vec3DFloat.from(scaledW, scaledH, scaledD).divide(2f);

        Mat3DFloat R = ShapeMath.buildRotationMatrix(rot.x(), rot.y(), rot.z());
        var orientation = TileTransform.orientation(R, scale, worldScale);
        var materialScale = worldScale ? scale.abs() : scale;
        int tileTransform = TileTransform.placement(orientation, materialScale);
        Mat3DFloat Rinv = R.transpose();
        Vec3DFloat gizmoPos = cm.plus(delta);
        var cage = corners.offsets.isEmpty() ? null : new MoveCage(corners.offsets);
        var scaled = scaledCenter.times(2f);
        if (corners.free || cage != null) {
            corners.deformedBounds(gizmoPos, R, bboxFloatCenter, scaled, factors);
        } else if (worldScale) {
            var extent = CornerStretch.span(R, Vec3DFloat.from(bboxW, bboxH, bboxD));
            corners.bounds(
                    gizmoPos,
                    Mat3DFloat.IDENTITY,
                    R.mul(bboxFloatCenter).times(factors),
                    extent.times(factors.abs()).times(.5f),
                    extent);
        } else corners.bounds(gizmoPos, R, bboxFloatCenter, scaledCenter, Vec3DFloat.from(bboxW, bboxH, bboxD));

        // Inverse mapping: iterate world-space AABB of the rotated bbox, back-project each cell
        // through R^-1 to find its source block. Avoids gaps from arc spacing > 1 block/step.
        float dMinX = Float.MAX_VALUE, dMinY = Float.MAX_VALUE, dMinZ = Float.MAX_VALUE;
        float dMaxX = -Float.MAX_VALUE, dMaxY = -Float.MAX_VALUE, dMaxZ = -Float.MAX_VALUE;
        for (int xi = 0; xi <= 1; xi++) {
            for (int yi = 0; yi <= 1; yi++) {
                for (int zi = 0; zi <= 1; zi++) {
                    Vec3DFloat corner = Vec3DFloat.from(xi * scaledW, yi * scaledH, zi * scaledD)
                            .minus(scaledCenter);
                    if (cage != null)
                        corner = corner.plus(
                                corners.offsets.get(xi + 2 * yi + 4 * zi).times(scaled));
                    Vec3DFloat world =
                            gizmoPos.plus(R.mul(bboxFloatCenter.plus(corner)).times(factors));
                    if (world.x() < dMinX) dMinX = world.x();
                    if (world.x() > dMaxX) dMaxX = world.x();
                    if (world.y() < dMinY) dMinY = world.y();
                    if (world.y() > dMaxY) dMaxY = world.y();
                    if (world.z() < dMinZ) dMinZ = world.z();
                    if (world.z() > dMaxZ) dMaxZ = world.z();
                }
            }
        }
        clipped = dMinY < -0.001f || dMaxY > 256.001f;
        int wMinX = (int) Math.floor(dMinX);
        int wMinY = Math.max(0, (int) Math.floor(dMinY));
        int wMinZ = (int) Math.floor(dMinZ);
        int wMaxX = (int) Math.ceil(dMaxX);
        int wMaxY = Math.min(256, (int) Math.ceil(dMaxY));
        int wMaxZ = (int) Math.ceil(dMaxZ);

        // Unpack matrix and vector components once to avoid per-iteration object allocation.
        float ri00 = Rinv.r00(), ri01 = Rinv.r01(), ri02 = Rinv.r02();
        float ri10 = Rinv.r10(), ri11 = Rinv.r11(), ri12 = Rinv.r12();
        float ri20 = Rinv.r20(), ri21 = Rinv.r21(), ri22 = Rinv.r22();
        float gpx = gizmoPos.x(), gpy = gizmoPos.y(), gpz = gizmoPos.z();
        float bfcx = bboxFloatCenter.x(), bfcy = bboxFloatCenter.y(), bfcz = bboxFloatCenter.z();
        float scx = scaledCenter.x(), scy = scaledCenter.y(), scz = scaledCenter.z();
        float scaleX = local.x(), scaleY = local.y(), scaleZ = local.z();
        boolean plain = cage == null && rot.equals(Vec3DFloat.ZERO) && scale.equals(Vec3DFloat.ONE);
        if (reuse && !clipped) {
            var diff = delta.minus(prior);
            var shift = plain ? cellDelta(delta).minus(cellDelta(prior)) : Vec3DInt.floor(diff);
            if (plain || shift.toFloat().equals(diff)) {
                if (!shift.equals(Vec3DInt.ZERO)) {
                    origin = origin.plus(shift);
                    ghostBlocks = new ShiftedOps(ghostBlocks, shift);
                    preview = preview.translated(shift);
                    previewAtSource = atSource(plain, false, delta);
                }
                return;
            }
        }
        translatable = hidingSource() && !MirrorOrigin.MOVE.enabled() && cage == null;

        if (!plain && (double) (wMaxX - wMinX) * (wMaxY - wMinY) * (wMaxZ - wMinZ) > 32_000_000) {
            preview = null;
            ghostBlocks = null;
            clipped = true;
            return;
        }

        var captured = snapshot;
        var basis = inputs;
        var requestedDelta = delta;
        var requestedScale = scale;
        var centerOfMass = cm;
        boolean hide = hidingSource();
        var nextOrigin = Vec3DInt.from(wMinX, wMinY, wMinZ);
        var previous = preview;
        var priorOrigin = origin;
        boolean boundsClipped = clipped;
        boolean mirrored = MirrorOrigin.MOVE.enabled();
        java.util.function.Supplier<MoveResult> compute = () -> {
            var result = new MoveResult();
            result.origin = nextOrigin;
            result.atSource = atSource(plain, mirrored, requestedDelta);
            result.clipped = boundsClipped;
            List<int[]> blocks = new ArrayList<>();
            float[] sample = new float[3];
            var singles = new TilePlacement(tileTransform, requestedScale, basis.linked::contains);
            boolean unique = false;
            if (plain) {
                var shift = cellDelta(requestedDelta);
                for (var e : captured.entrySet()) {
                    if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                    var p = SelectionState.unpack(e.getKey()).plus(shift);
                    if (p.y() < 0 || p.y() > 255) {
                        result.clipped = true;
                        continue;
                    }
                    var bd = e.getValue();
                    blocks.add(basis.operation(bd, p, bd.meta()));
                }
            } else
                for (int wx = wMinX; wx < wMaxX; wx++) {
                    for (int wy = wMinY; wy < wMaxY; wy++) {
                        if (Thread.currentThread().isInterrupted())
                            throw new java.util.concurrent.CancellationException();
                        for (int wz = wMinZ; wz < wMaxZ; wz++) {
                            // Back-project world cell center through R^-1 into scaled source space.
                            float ox = (wx + 0.5f - gpx) / factors.x();
                            float oy = (wy + 0.5f - gpy) / factors.y();
                            float oz = (wz + 0.5f - gpz) / factors.z();
                            float lox = ri00 * ox + ri01 * oy + ri02 * oz - bfcx + scx;
                            float loy = ri10 * ox + ri11 * oy + ri12 * oz - bfcy + scy;
                            float loz = ri20 * ox + ri21 * oy + ri22 * oz - bfcz + scz;
                            if (cage != null) {
                                if (!cage.inverse(lox / scaledW, loy / scaledH, loz / scaledD, sample)) continue;
                                lox = sample[0] * scaledW;
                                loy = sample[1] * scaledH;
                                loz = sample[2] * scaledD;
                            }
                            int sx = (int) Math.floor(lox);
                            int sy = (int) Math.floor(loy);
                            int sz = (int) Math.floor(loz);
                            if (sx < 0 || sy < 0 || sz < 0 || sx >= scaledW || sy >= scaledH || sz >= scaledD) continue;
                            // Nearest-neighbour reverse-map into local bbox space.
                            int srcX = TransformPivot.sourceIndex(sx, scaleX, bboxW);
                            int srcY = TransformPivot.sourceIndex(sy, scaleY, bboxH);
                            int srcZ = TransformPivot.sourceIndex(sz, scaleZ, bboxD);
                            SelectionState.BlockData bd =
                                    localLookup.get(ChangeProposal.packKey(lMinX + srcX, lMinY + srcY, lMinZ + srcZ));
                            if (bd == null) continue;
                            if (cage == null && singles.unique(bd.snapshot())) {
                                unique = true;
                                continue;
                            }
                            int rotatedMeta = bd.snapshot() != 0
                                    ? bd.meta()
                                    : BlockMetaRotator.rotateOrKeep(bd.block(), bd.meta(), orientation);
                            blocks.add(TileTransform.operation(
                                    basis.operation(bd, Vec3DInt.from(wx, wy, wz), rotatedMeta), tileTransform));
                        }
                    }
                }
            if (cage == null
                    && (unique || TileTransform.detailed(tileTransform) || !requestedScale.equals(Vec3DFloat.ONE))) {
                var hosts = new java.util.TreeMap<Integer, Long>();
                captured.forEach((key, bd) -> {
                    if (singles.unique(bd.snapshot())) hosts.put(bd.snapshot(), key);
                });
                if (!hosts.isEmpty()) {
                    for (var row : blocks) singles.reserve(Vec3DInt.from(row[0], row[1], row[2]));
                    var centers = new ArrayList<Vec3DFloat>(hosts.size());
                    for (var key : hosts.values()) {
                        var v = SelectionState.unpack(key)
                                .toFloat()
                                .plus(.5f)
                                .minus(centerOfMass)
                                .minus(bboxFloatCenter);
                        var xyz = gizmoPos.plus(
                                R.mul(bboxFloatCenter.plus(v.times(local))).times(factors));
                        centers.add(xyz);
                    }
                    var positions = singles.assign(centers, unused -> false);
                    int hostIndex = 0;
                    for (var key : hosts.values()) {
                        var bd = captured.get(key);
                        var pos = positions[hostIndex++];
                        if (pos == null) {
                            result.clipped = true;
                            continue;
                        }
                        blocks.add(TileTransform.operation(
                                basis.operation(bd, pos, bd.meta()),
                                TileTransform.precise(orientation, materialScale)));
                    }
                }
            }

            result.blocks = blocks;
            result.proposal = proposal(blocks, hide, captured);
            if (!mirrored && blocks.size() > 4096)
                result.layout = new PreviewLayout(result.proposal, nextOrigin, previous, priorOrigin, basis.solids);
            return result;
        };
        if (active
                && !DimensiumConfig.immediatePreviews
                && (captured.size() > 4096 || (long) scaledW * scaledD * scaledH > 32768 && !plain)) {
            ghostBlocks = null;
            work = BAKER.submit(compute::get);
        } else publish(compute.get());
    }

    private static ChangeProposal proposal(
            List<int[]> blocks, boolean hide, Map<Long, SelectionState.BlockData> captured) {
        ChangeProposal p = ChangeProposal.forPreview();
        // Original positions shown as removals (air) so renderProposalPreview draws the orange erase tint.
        if (!hide)
            for (long key : captured.keySet()) {
                Vec3DInt src = SelectionState.unpack(key);
                p.proposed.putIfAbsent(ChangeProposal.packKey(src), new int[] {0, 0});
            }
        for (int[] b : blocks) {
            p.proposed.put(
                    ChangeProposal.packKey(Vec3DInt.from(b[0], b[1], b[2])),
                    java.util.Arrays.copyOfRange(b, 3, b.length));
        }

        return p;
    }

    private static final class MoveResult {

        boolean clipped, atSource;
        Vec3DInt origin;
        List<int[]> blocks;
        ChangeProposal proposal;
        PreviewLayout layout;
    }

    private static final java.util.concurrent.ExecutorService BAKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                Thread worker = new Thread(task, "Dimensium-move-geometry");
                worker.setDaemon(true);
                return worker;
            });
    private java.util.concurrent.Future<MoveResult> work;
    private Runnable afterBake;
    public PreviewLayout layout;

    public boolean preparing() {
        return work != null;
    }

    public boolean whenReady(Runnable callback) {
        if (work == null) return false;
        afterBake = callback;
        return true;
    }

    private void stopBake() {
        if (work != null) work.cancel(true);
        work = null;
        afterBake = null;
    }

    public void poll() {
        if (work == null || !work.isDone()) return;
        var ready = work;
        var callback = afterBake;
        work = null;
        afterBake = null;
        if (!active
                || !lastDelta.equals(delta)
                || !lastRot.equals(rot)
                || !lastScale.equals(scale)
                || snapshotVersion != currentSnapshotVersion) return;
        try {
            publish(ready.get());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return;
        } catch (java.util.concurrent.ExecutionException ex) {
            Dimensium.logger.warn("Cannot prepare Move preview", ex.getCause());
            preview = null;
            clipped = true;
            return;
        }
        if (callback != null) callback.run();
    }

    private void publish(MoveResult result) {
        origin = result.origin;
        clipped = result.clipped;
        layout = result.layout;
        ghostBlocks = result.blocks;
        preview = result.proposal;
        previewAtSource = result.atSource && !MirrorOrigin.MOVE.enabled();
        if (MirrorOrigin.MOVE.enabled()) {
            var mirrored = ChangeProposal.fromBlockList(ghostBlocks);
            if (!MirrorOrigin.MOVE.expand(mirrored, null)) clipped = true;
            else {
                ghostBlocks = mirrored.toOps();
                preview = proposal(ghostBlocks, hidingSource(), snapshot);
            }
            layout = null;
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void computeCoM(SelectionState sel) {
        Vec3DDouble sum = Vec3DDouble.ZERO;
        int cnt = 0;
        for (long key : sel.getSelectedBlocks()) {
            sum = sum.plus(SelectionState.unpack(key).toDouble().plus(0.5));
            cnt++;
        }
        cm = sum.divide(cnt).toFloat();
    }

    private void reset() {
        stopBake();
        layout = null;
        pivot.stopPicking();
        command.reset();
        history.clear();
        delta = Vec3DFloat.ZERO;
        rot = Vec3DFloat.ZERO;
        scale = Vec3DFloat.ONE;
        corners.end();
        corners.offsets = java.util.Collections.emptyList();
        viewPlaneGizmo.reset();
        planeGizmo.reset();
        scalingGizmo.reset();
        gizmo.reset();
        rotGizmo.reset();
        ghostBlocks = null;
        lastDelta = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
        lastRot = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
        lastScale = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    }

    public boolean isAnyGizmoDragging() {
        return corners.dragging()
                || viewPlaneGizmo.isDragging()
                || getAxisTranslationGizmo().isDragging()
                || getPlaneTranslationGizmo().isDragging()
                || getRotationGizmo().isDragging()
                || getScalingGizmo().isDragging();
    }
}

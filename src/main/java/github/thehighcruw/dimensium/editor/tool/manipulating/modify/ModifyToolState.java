/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.modify;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.world.World;

public class ModifyToolState implements WithAxisTranslationGizmo, WithPlaneTranslationGizmo {

    public static final ModifyToolState INSTANCE = new ModifyToolState();

    public enum ModifyMode {
        TRANSLATE_COPIES("dimensium.modify_mode.translate_copies"),
        REVOLVE("dimensium.modify_mode.revolve"),
        TWIST("dimensium.modify_mode.twist");

        public final String label;

        ModifyMode(String label) {
            this.label = label;
        }
    }

    public enum OffsetType {
        RELATIVE("dimensium.modify.offset_type.relative"),
        ABSOLUTE("dimensium.modify.offset_type.absolute");

        public final String label;

        OffsetType(String label) {
            this.label = label;
        }
    }

    public enum Axis {
        X("dimensium.modify.axis.x"),
        Y("dimensium.modify.axis.y"),
        Z("dimensium.modify.axis.z");

        public final String label;

        Axis(String label) {
            this.label = label;
        }
    }

    public static final float TWIST_ANGLE_MIN = -360f;
    public static final float TWIST_ANGLE_MAX = 360f;

    public static final int COUNT_MIN = 1;
    public static final int COUNT_MAX = 64;
    public static final float REVOLVE_ANGLE_MIN = 1f;
    public static final float REVOLVE_ANGLE_MAX = 360f;

    public ModifyMode mode = ModifyMode.TRANSLATE_COPIES;

    // Translate Copies params
    public Vec3DFloat translateCopiesOffset = Vec3DFloat.ZERO;
    public int translateCopiesCount = 1;
    public OffsetType translateCopiesOffsetType = OffsetType.RELATIVE;

    // Twist params
    public float twistAngleXDegrees = 0f;
    public float twistAngleYDegrees = 0f;
    public float twistAngleZDegrees = 0f;

    // Revolve params
    public Axis revolveAxis = Axis.Y;
    public float revolveAngleDegrees = 360f;
    public int revolveCount = 4;
    public boolean revolveHasTranslation = false;
    public Vec3DFloat revolveTranslation = Vec3DFloat.ZERO;

    /**
     * User-placed revolve center, null until right-clicked in the world.
     * Moved via translation gizmos after placement.
     */
    public Vec3DInt revolveCenter = null;

    // Revolve visual state — computed during preview rebuild for use by renderer
    public double revolveInnerRadius = 0;
    public double revolveOuterRadius = 0;

    // Gizmos for manipulating the revolve center point
    private final TranslationGizmo axisGizmo = new TranslationGizmo();
    private final PlaneTranslationGizmo planeGizmo = new PlaneTranslationGizmo();

    // Preview state
    public ChangeProposal preview = null;

    /** Flattened copy placements: [x, y, z, blockId, meta]. Matches preview; sent on confirm. */
    public List<int[]> ghostBlocks = null;

    // Staleness keys
    private boolean lastPartial;
    private boolean captured;
    private long generation;
    private long lastSelVersion = Long.MIN_VALUE;
    private int lastClipboardVersion = -1;
    private ModifyMode lastMode = null;
    // Translate Copies staleness
    private Vec3DFloat lastOffset = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    private int lastCount = -1;
    private OffsetType lastOffsetType = null;
    // Twist staleness
    private float lastTwistAngleX = Float.NaN;
    private float lastTwistAngleY = Float.NaN;
    private float lastTwistAngleZ = Float.NaN;

    // Revolve staleness
    private Axis lastRevolveAxis = null;
    private float lastRevolveAngle = Float.NaN;
    private int lastRevolveCount = -1;
    private boolean lastRevolveHasTranslation = false;
    private Vec3DFloat lastRevolveTranslation = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
    private Vec3DInt lastRevolveCenter = null;

    private ModifyToolState() {}

    @Override
    public TranslationGizmo getAxisTranslationGizmo() {
        return axisGizmo;
    }

    @Override
    public PlaneTranslationGizmo getPlaneTranslationGizmo() {
        return planeGizmo;
    }

    /** Full reset — called when the tool is deactivated. Forces re-capture on next activation. */
    public void cancel() {
        preview = null;
        ghostBlocks = null;
        revolveCenter = null;
        axisGizmo.reset();
        planeGizmo.reset();
        generation++;
        captured = false;
        lastSelVersion = Long.MIN_VALUE;
    }

    /** Clears the rendered preview after a confirm without invalidating the capture cache. */
    public void clearAfterConfirm() {
        preview = null;
        ghostBlocks = null;
    }

    /** Forces the preview to rebuild next frame, e.g. after revolveCenter is moved. */
    public void invalidatePreview() {
        lastRevolveCenter = null;
        preview = null;
        ghostBlocks = null;
    }

    /**
     * Called each frame from SelectionRenderer when Tool.MODIFY is active.
     * Snapshots the selection from world if stale, then rebuilds preview.
     */
    public void rebuildIfNeeded(SelectionState sel, World world) {
        if (!sel.hasSelection()) {
            cancel();
            return;
        }

        boolean partial = DimensiumConfig.forceErase;
        if (sel.renderVersion != lastSelVersion
                || sel.clipboardVersion != lastClipboardVersion
                || lastPartial != partial) {
            invalidate();
            if (partial && RemoteSelection.busy()) return;
            captured = false;
            lastSelVersion = sel.renderVersion;
            lastClipboardVersion = sel.clipboardVersion;
            lastPartial = partial;
            long request = ++generation;
            if (partial) {
                if (!RemoteSelection.forModify(
                        () -> request == generation
                                && DimensiumConfig.forceErase
                                && sel.clipboardVersion == lastClipboardVersion,
                        () -> {
                            lastClipboardVersion = sel.clipboardVersion;
                            captured = true;
                        })) StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
                return;
            }
            var result = sel.captureFromWorld(world);
            if (result != SelectionState.CaptureResult.SUCCESS) {
                github.thehighcruw.dimensium.editor.handler.EditorActions.reportCaptureFailure(result);
                return;
            }
            lastClipboardVersion = sel.clipboardVersion;
            captured = true;
        }
        if (!captured) return;

        if (sel.clipboard == null || sel.clipboard.isEmpty()) {
            cancel();
            return;
        }

        boolean paramsChanged;
        if (mode == ModifyMode.REVOLVE) {
            paramsChanged = mode != lastMode
                    || revolveAxis != lastRevolveAxis
                    || revolveAngleDegrees != lastRevolveAngle
                    || revolveCount != lastRevolveCount
                    || revolveHasTranslation != lastRevolveHasTranslation
                    || !revolveTranslation.equals(lastRevolveTranslation)
                    || !Objects.equals(revolveCenter, lastRevolveCenter)
                    || sel.clipboardVersion != lastClipboardVersion;
        } else if (mode == ModifyMode.TWIST) {
            paramsChanged = mode != lastMode
                    || twistAngleXDegrees != lastTwistAngleX
                    || twistAngleYDegrees != lastTwistAngleY
                    || twistAngleZDegrees != lastTwistAngleZ
                    || sel.clipboardVersion != lastClipboardVersion;
        } else {
            paramsChanged = mode != lastMode
                    || !translateCopiesOffset.equals(lastOffset)
                    || translateCopiesCount != lastCount
                    || translateCopiesOffsetType != lastOffsetType
                    || sel.clipboardVersion != lastClipboardVersion;
        }

        if (!paramsChanged) return;

        lastMode = mode;
        lastClipboardVersion = sel.clipboardVersion;

        if (mode == ModifyMode.REVOLVE) {
            lastRevolveAxis = revolveAxis;
            lastRevolveAngle = revolveAngleDegrees;
            lastRevolveCount = revolveCount;
            lastRevolveHasTranslation = revolveHasTranslation;
            lastRevolveTranslation = revolveTranslation;
            lastRevolveCenter = revolveCenter;
            rebuildRevolvePreview(sel);
        } else if (mode == ModifyMode.TWIST) {
            lastTwistAngleX = twistAngleXDegrees;
            lastTwistAngleY = twistAngleYDegrees;
            lastTwistAngleZ = twistAngleZDegrees;
            rebuildTwistPreview(sel);
        } else {
            lastOffset = translateCopiesOffset;
            lastCount = translateCopiesCount;
            lastOffsetType = translateCopiesOffsetType;
            rebuildPreview(sel);
        }
        if (partial && overlapsOmissions(sel.clipboardReport(), sel.min(), ghostBlocks)) {
            // Dropping a Twist destination alone would still erase its corresponding source.
            ghostBlocks = null;
            preview = null;
            StatusBar.INSTANCE.showMessage("dimensium.modify.overlap");
        }
    }

    static boolean overlapsOmissions(ClipboardReport report, Vec3DInt min, List<int[]> rows) {
        if (rows == null || report.missing() == 0) return false;
        var reserved = new java.util.HashSet<Long>();
        for (var group : report.groups(false).values())
            for (var pos : group) reserved.add(SelectionState.pack(min.plus(pos)));
        for (var row : rows)
            if (reserved.contains(SelectionState.pack(Vec3DInt.from(row[0], row[1], row[2])))) return true;
        return false;
    }

    private void rebuildPreview(SelectionState sel) {
        Vec3DInt step = computeStep(sel);
        Vec3DInt origin = sel.min();
        int copies = translateCopiesCount;

        List<int[]> blocks = new ArrayList<>(copies * sel.clipboard.size());
        for (int i = 1; i <= copies; i++) {
            Vec3DInt copyOrigin = origin.plus(step.times(i));
            for (Map.Entry<Long, SelectionState.BlockData> entry : sel.clipboard.entrySet()) {
                Vec3DInt dest = copyOrigin.plus(SelectionState.decodeClipboardKey(entry.getKey()));
                SelectionState.BlockData bd = entry.getValue();
                blocks.add(bd.copy(dest, bd.meta(), null, i));
            }
        }
        ghostBlocks = blocks;

        preview = ChangeProposal.fromBlockList(blocks);
    }

    private Vec3DInt computeStep(SelectionState sel) {
        Vec3DFloat rawOffset = translateCopiesOffset;
        if (translateCopiesOffsetType == OffsetType.RELATIVE) {
            return Vec3DInt.from(
                    Math.round(rawOffset.x() * sel.width()),
                    Math.round(rawOffset.y() * sel.height()),
                    Math.round(rawOffset.z() * sel.depth()));
        }
        return Vec3DInt.from(Math.round(rawOffset.x()), Math.round(rawOffset.y()), Math.round(rawOffset.z()));
    }

    private void rebuildRevolvePreview(SelectionState sel) {
        if (revolveCenter == null) {
            preview = null;
            ghostBlocks = null;
            revolveInnerRadius = 0;
            revolveOuterRadius = 0;
            return;
        }

        double cx = revolveCenter.x() + 0.5;
        double cy = revolveCenter.y() + 0.5;
        double cz = revolveCenter.z() + 0.5;

        // Compute inner (nearest) and outer (farthest) radii from center to selection AABB corners
        Vec3DInt selMin = sel.min();
        int srcMaxX = selMin.x() + sel.width();
        int srcMaxY = selMin.y() + sel.height();
        int srcMaxZ = selMin.z() + sel.depth();
        revolveInnerRadius = Double.MAX_VALUE;
        revolveOuterRadius = 0;
        for (int xi = 0; xi <= 1; xi++) {
            for (int yi = 0; yi <= 1; yi++) {
                for (int zi = 0; zi <= 1; zi++) {
                    double cornerX = xi == 0 ? selMin.x() : srcMaxX;
                    double cornerY = yi == 0 ? selMin.y() : srcMaxY;
                    double cornerZ = zi == 0 ? selMin.z() : srcMaxZ;
                    double dist;
                    switch (revolveAxis) {
                        case X:
                            dist = Math.sqrt((cornerY - cy) * (cornerY - cy) + (cornerZ - cz) * (cornerZ - cz));
                            break;
                        case Z:
                            dist = Math.sqrt((cornerX - cx) * (cornerX - cx) + (cornerY - cy) * (cornerY - cy));
                            break;
                        default: // Y
                            dist = Math.sqrt((cornerX - cx) * (cornerX - cx) + (cornerZ - cz) * (cornerZ - cz));
                            break;
                    }
                    if (dist < revolveInnerRadius) revolveInnerRadius = dist;
                    if (dist > revolveOuterRadius) revolveOuterRadius = dist;
                }
            }
        }
        if (revolveInnerRadius == Double.MAX_VALUE) revolveInnerRadius = 0;

        int copies = revolveCount;
        double totalAngleRad = Math.toRadians(revolveAngleDegrees);

        // Inverse mapping: for each destination position, rotate back to find the source block.
        // Forward mapping produces gaps when the arc spacing between adjacent source blocks
        // exceeds one block at the given radius.
        List<int[]> blocks = new ArrayList<>();
        for (int copyIndex = 1; copyIndex <= copies; copyIndex++) {
            double theta = totalAngleRad * copyIndex / copies;
            double cosTheta = Math.cos(theta);
            double sinTheta = Math.sin(theta);
            // Inverse rotation: cos(-θ)=cosθ, sin(-θ)=-sinθ
            double cosInv = cosTheta;
            double sinInv = -sinTheta;
            float thetaDeg = (float) Math.toDegrees(theta);
            Mat3DFloat metaRotation =
                    switch (revolveAxis) {
                        case X -> ShapeMath.buildRotationMatrix(-thetaDeg, 0f, 0f);
                        case Z -> ShapeMath.buildRotationMatrix(0f, 0f, -thetaDeg);
                        default -> ShapeMath.buildRotationMatrix(0f, -thetaDeg, 0f);
                    };

            float translationScale = revolveHasTranslation ? (float) copyIndex / copies : 0f;
            float translationX = revolveTranslation.x() * translationScale;
            float translationY = revolveTranslation.y() * translationScale;
            float translationZ = revolveTranslation.z() * translationScale;

            // Compute the destination AABB by rotating all 8 source corners forward.
            double dMinX = Double.MAX_VALUE, dMinY = Double.MAX_VALUE, dMinZ = Double.MAX_VALUE;
            double dMaxX = -Double.MAX_VALUE, dMaxY = -Double.MAX_VALUE, dMaxZ = -Double.MAX_VALUE;
            for (int xi = 0; xi <= 1; xi++) {
                for (int yi = 0; yi <= 1; yi++) {
                    for (int zi = 0; zi <= 1; zi++) {
                        double px = xi == 0 ? selMin.x() : srcMaxX;
                        double py = yi == 0 ? selMin.y() : srcMaxY;
                        double pz = zi == 0 ? selMin.z() : srcMaxZ;
                        double rx, ry, rz;
                        switch (revolveAxis) {
                            case X: {
                                double dy = py - cy, dz = pz - cz;
                                rx = px;
                                ry = cy + dy * cosTheta - dz * sinTheta;
                                rz = cz + dy * sinTheta + dz * cosTheta;
                                break;
                            }
                            case Z: {
                                double dx = px - cx, dy = py - cy;
                                rx = cx + dx * cosTheta - dy * sinTheta;
                                ry = cy + dx * sinTheta + dy * cosTheta;
                                rz = pz;
                                break;
                            }
                            default: {
                                double dx = px - cx, dz = pz - cz;
                                rx = cx + dx * cosTheta - dz * sinTheta;
                                ry = py;
                                rz = cz + dx * sinTheta + dz * cosTheta;
                                break;
                            }
                        }
                        rx += translationX;
                        ry += translationY;
                        rz += translationZ;
                        if (rx < dMinX) dMinX = rx;
                        if (rx > dMaxX) dMaxX = rx;
                        if (ry < dMinY) dMinY = ry;
                        if (ry > dMaxY) dMaxY = ry;
                        if (rz < dMinZ) dMinZ = rz;
                        if (rz > dMaxZ) dMaxZ = rz;
                    }
                }
            }

            int destMinX = (int) Math.floor(dMinX);
            int destMinY = (int) Math.floor(dMinY);
            int destMinZ = (int) Math.floor(dMinZ);
            int destMaxX = (int) Math.ceil(dMaxX);
            int destMaxY = (int) Math.ceil(dMaxY);
            int destMaxZ = (int) Math.ceil(dMaxZ);

            for (int dx = destMinX; dx < destMaxX; dx++) {
                for (int dy = destMinY; dy < destMaxY; dy++) {
                    for (int dz = destMinZ; dz < destMaxZ; dz++) {
                        // Undo translation, then rotate back by -theta to find source center
                        double px = dx + 0.5 - translationX;
                        double py = dy + 0.5 - translationY;
                        double pz = dz + 0.5 - translationZ;
                        double srcX, srcY, srcZ;
                        switch (revolveAxis) {
                            case X: {
                                double dy2 = py - cy, dz2 = pz - cz;
                                srcX = px;
                                srcY = cy + dy2 * cosInv - dz2 * sinInv;
                                srcZ = cz + dy2 * sinInv + dz2 * cosInv;
                                break;
                            }
                            case Z: {
                                double dx2 = px - cx, dy2 = py - cy;
                                srcX = cx + dx2 * cosInv - dy2 * sinInv;
                                srcY = cy + dx2 * sinInv + dy2 * cosInv;
                                srcZ = pz;
                                break;
                            }
                            default: {
                                double dx2 = px - cx, dz2 = pz - cz;
                                srcX = cx + dx2 * cosInv - dz2 * sinInv;
                                srcY = py;
                                srcZ = cz + dx2 * sinInv + dz2 * cosInv;
                                break;
                            }
                        }
                        // Block center is at (blockX+0.5, ...), so block = round(src - 0.5)
                        int srcBlockX = (int) Math.round(srcX - 0.5);
                        int srcBlockY = (int) Math.round(srcY - 0.5);
                        int srcBlockZ = (int) Math.round(srcZ - 0.5);
                        SelectionState.BlockData bd = sel.clipboardGet(
                                Vec3DInt.from(srcBlockX - selMin.x(), srcBlockY - selMin.y(), srcBlockZ - selMin.z()));
                        if (bd == SelectionState.BlockData.AIR) continue;
                        int rotatedMeta = BlockMetaRotator.rotateOrKeep(bd.block(), bd.meta(), metaRotation);
                        blocks.add(bd.copy(Vec3DInt.from(dx, dy, dz), rotatedMeta, metaRotation, copyIndex));
                    }
                }
            }
        }
        ghostBlocks = blocks;

        preview = ChangeProposal.fromBlockList(blocks);
    }

    private void rebuildTwistPreview(SelectionState sel) {
        Vec3DInt selMin = sel.min();
        int width = sel.width();
        int height = sel.height();
        int depth = sel.depth();

        double centerX = selMin.x() + width * 0.5;
        double centerY = selMin.y() + height * 0.5;
        double centerZ = selMin.z() + depth * 0.5;

        // Two-pass approach: forward pass places source blocks at their exact destinations
        // (matching the rendered bounding-box visual); inverse gap-fill pass covers any holes
        // left where adjacent source blocks map to non-adjacent destinations.
        HashMap<Long, int[]> destMap = new HashMap<>(sel.clipboard.size() * 2);
        for (Map.Entry<Long, SelectionState.BlockData> entry : sel.clipboard.entrySet()) {
            SelectionState.BlockData bd = entry.getValue();
            if (bd == SelectionState.BlockData.AIR) continue;

            Vec3DInt local = SelectionState.decodeClipboardKey(entry.getKey());
            int sx = selMin.x() + local.x();
            int sy = selMin.y() + local.y();
            int sz = selMin.z() + local.z();

            float tx = width > 0 ? (float) local.x() / width : 0.5f;
            float ty = height > 0 ? (float) local.y() / height : 0.5f;
            float tz = depth > 0 ? (float) local.z() / depth : 0.5f;

            Mat3DFloat rotation = ShapeMath.buildRotationMatrix(
                    twistAngleXDegrees * tx, twistAngleYDegrees * ty, twistAngleZDegrees * tz);

            Vec3DFloat destRel = rotation.mul(Vec3DFloat.from(
                    (float) (sx + 0.5 - centerX), (float) (sy + 0.5 - centerY), (float) (sz + 0.5 - centerZ)));

            int dx = (int) Math.round(centerX + destRel.x() - 0.5);
            int dy = (int) Math.round(centerY + destRel.y() - 0.5);
            int dz = (int) Math.round(centerZ + destRel.z() - 0.5);

            int rotatedMeta = BlockMetaRotator.rotateOrKeep(bd.block(), bd.meta(), rotation);
            destMap.put(
                    ChangeProposal.packKey(Vec3DInt.from(dx, dy, dz)),
                    bd.copy(Vec3DInt.from(dx, dy, dz), rotatedMeta, rotation, 0));
        }

        // Destination AABB: forward-rotate each of the 8 source corners with its own rotation.
        // Each corner's t = (xi, yi, zi) ∈ {0,1}³ — the normalized boundary position —
        // so corners rotate by different amounts. This matches what the renderer draws.
        double dMinX = Double.MAX_VALUE, dMinY = Double.MAX_VALUE, dMinZ = Double.MAX_VALUE;
        double dMaxX = -Double.MAX_VALUE, dMaxY = -Double.MAX_VALUE, dMaxZ = -Double.MAX_VALUE;
        for (int xi = 0; xi <= 1; xi++) {
            for (int yi = 0; yi <= 1; yi++) {
                for (int zi = 0; zi <= 1; zi++) {
                    float tx = xi == 1 ? 1f : 0f;
                    float ty = yi == 1 ? 1f : 0f;
                    float tz = zi == 1 ? 1f : 0f;
                    Mat3DFloat cornerRotation = ShapeMath.buildRotationMatrix(
                            twistAngleXDegrees * tx, twistAngleYDegrees * ty, twistAngleZDegrees * tz);
                    double px = (xi == 0 ? selMin.x() : selMin.x() + width) + 0.5 - centerX;
                    double py = (yi == 0 ? selMin.y() : selMin.y() + height) + 0.5 - centerY;
                    double pz = (zi == 0 ? selMin.z() : selMin.z() + depth) + 0.5 - centerZ;
                    Vec3DFloat rotated = cornerRotation.mul(Vec3DFloat.from((float) px, (float) py, (float) pz));
                    double rx = centerX + rotated.x();
                    double ry = centerY + rotated.y();
                    double rz = centerZ + rotated.z();
                    if (rx < dMinX) dMinX = rx;
                    if (rx > dMaxX) dMaxX = rx;
                    if (ry < dMinY) dMinY = ry;
                    if (ry > dMaxY) dMaxY = ry;
                    if (rz < dMinZ) dMinZ = rz;
                    if (rz > dMaxZ) dMaxZ = rz;
                }
            }
        }
        int destMinX = (int) Math.floor(dMinX);
        int destMinY = (int) Math.floor(dMinY);
        int destMinZ = (int) Math.floor(dMinZ);
        int destMaxX = (int) Math.ceil(dMaxX);
        int destMaxY = (int) Math.ceil(dMaxY);
        int destMaxZ = (int) Math.ceil(dMaxZ);

        // Inverse gap-fill pass: for destination cells not already covered by the forward pass,
        // back-project to find a source block. This handles cases where adjacent source blocks
        // rotate to non-adjacent destinations, leaving holes.
        for (int dx = destMinX; dx < destMaxX; dx++) {
            for (int dy = destMinY; dy < destMaxY; dy++) {
                for (int dz = destMinZ; dz < destMaxZ; dz++) {
                    long key = ChangeProposal.packKey(Vec3DInt.from(dx, dy, dz));
                    if (destMap.containsKey(key)) continue;

                    double relX = dx + 0.5 - centerX;
                    double relY = dy + 0.5 - centerY;
                    double relZ = dz + 0.5 - centerZ;

                    // Iterative refinement: start from destination t, converge toward true source t.
                    float tx = width > 0 ? (float) (dx - selMin.x()) / width : 0.5f;
                    float ty = height > 0 ? (float) (dy - selMin.y()) / height : 0.5f;
                    float tz = depth > 0 ? (float) (dz - selMin.z()) / depth : 0.5f;
                    int srcBlockX = 0, srcBlockY = 0, srcBlockZ = 0;
                    Mat3DFloat rotation = ShapeMath.buildRotationMatrix(
                            twistAngleXDegrees * tx, twistAngleYDegrees * ty, twistAngleZDegrees * tz);
                    for (int iter = 0; iter < 4; iter++) {
                        Vec3DFloat srcVec =
                                rotation.transpose().mul(Vec3DFloat.from((float) relX, (float) relY, (float) relZ));
                        srcBlockX = (int) Math.round(centerX + srcVec.x() - 0.5);
                        srcBlockY = (int) Math.round(centerY + srcVec.y() - 0.5);
                        srcBlockZ = (int) Math.round(centerZ + srcVec.z() - 0.5);
                        tx = width > 0 ? (float) (srcBlockX - selMin.x()) / width : 0.5f;
                        ty = height > 0 ? (float) (srcBlockY - selMin.y()) / height : 0.5f;
                        tz = depth > 0 ? (float) (srcBlockZ - selMin.z()) / depth : 0.5f;
                        rotation = ShapeMath.buildRotationMatrix(
                                twistAngleXDegrees * tx, twistAngleYDegrees * ty, twistAngleZDegrees * tz);
                    }

                    SelectionState.BlockData bd = sel.clipboardGet(
                            Vec3DInt.from(srcBlockX - selMin.x(), srcBlockY - selMin.y(), srcBlockZ - selMin.z()));
                    if (bd == SelectionState.BlockData.AIR) continue;

                    int rotatedMeta = BlockMetaRotator.rotateOrKeep(bd.block(), bd.meta(), rotation);
                    destMap.put(key, bd.copy(Vec3DInt.from(dx, dy, dz), rotatedMeta, rotation, 0));
                }
            }
        }

        List<int[]> blocks = new ArrayList<>(destMap.values());
        ghostBlocks = blocks;

        preview = ChangeProposal.fromBlockList(blocks);
    }

    private void invalidate() {
        lastMode = null;
        lastOffset = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
        lastCount = -1;
        lastOffsetType = null;
        lastTwistAngleX = Float.NaN;
        lastTwistAngleY = Float.NaN;
        lastTwistAngleZ = Float.NaN;
        lastRevolveAxis = null;
        lastRevolveAngle = Float.NaN;
        lastRevolveCount = -1;
        lastRevolveHasTranslation = false;
        lastRevolveTranslation = Vec3DFloat.from(Float.NaN, Float.NaN, Float.NaN);
        lastRevolveCenter = null;
        preview = null;
        ghostBlocks = null;
    }
}

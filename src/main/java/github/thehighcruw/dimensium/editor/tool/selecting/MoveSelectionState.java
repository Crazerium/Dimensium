/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.handler.AnchorSnap;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ViewPlaneGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Collections;
import java.util.Set;

/**
 * State for the "Move Selection" operation — translates the selection block-set without moving
 * the underlying blocks.
 *
 * <p>
 * Activation stores the original min/max and exposes gizmos:
 * <ul>
 * <li>Center gizmos — always present; translate the whole selection uniformly.</li>
 * <li>Min/max gizmos — only when the selection is a full AABB; allow per-corner adjustments.</li>
 * </ul>
 *
 * <p>
 * Dragging any gizmo updates {@code proposedMin}/{@code proposedMax} live. Committing applies
 * the proposed bounds to {@link SelectionState} without touching world blocks.
 */
@SideOnly(Side.CLIENT)
public class MoveSelectionState {

    public static final MoveSelectionState INSTANCE = new MoveSelectionState();

    public boolean active = false;
    public boolean autoEdit;
    public boolean cornerVisible;

    // Immutable for the duration of a drag, including repeated edits of the same box.
    private Set<Long> prior = Collections.emptySet();

    public void editBox(SelectionState sel, Vec3DInt first, Vec3DInt second, Set<Long> previous) {
        activate(sel);
        originalMin = proposedMin = first.min(second);
        originalMax = proposedMax = first.max(second);
        prior = previous;
        isCuboid = true;
        autoEdit = true;
    }

    public final RotationGizmo rotation = new RotationGizmo();
    public final ScalingGizmo scaling = new ScalingGizmo();
    public Vec3DFloat angles = Vec3DFloat.ZERO;
    private Vec3DFloat baseAngles;
    private Vec3DInt baseSize;
    private Vec3DDouble baseCenter;
    private int scaleAxis;

    public boolean transformed() {
        return !angles.equals(Vec3DFloat.ZERO)
                || !isCuboid && !proposedMax.minus(proposedMin).equals(originalMax.minus(originalMin));
    }

    public boolean startTransform(int x, int y) {
        baseCenter = centerWorldPos();
        if (scaling.hoveredAxis != ScalingGizmo.Axis.NONE) {
            scaleAxis =
                    scaling.hoveredAxis == ScalingGizmo.Axis.X ? 0 : scaling.hoveredAxis == ScalingGizmo.Axis.Y ? 1 : 2;
            baseSize = proposedMax.minus(proposedMin).abs().plus(1);
            scaling.startDrag(x, y, baseCenter, 1f, angles);
        } else if (rotation.hoveredAxis != RotationGizmo.Axis.NONE) {
            baseAngles = angles;
            rotation.startDrag(x, y, baseCenter, angles);
        } else return false;
        return true;
    }

    public void dragTransform(int x, int y) {
        if (rotation.isDragging()) angles = AnchorSnap.applyRotGizmo(rotation, baseAngles, x, y);
        else if (scaling.isDragging()) {
            var result = scaling.updateDrag(x, y);
            if (result == null) return;
            int length = Math.min(65536, Math.max(1, Math.round(baseSize.get(scaleAxis) * result[0])));
            var size = baseSize.withAxis(scaleAxis, length);
            proposedMin = baseCenter.minus(size.toDouble().times(.5)).round();
            proposedMax = proposedMin.plus(size).minus(1);
        }
    }

    // Map half-open source intervals so non-cuboid masks keep holes when enlarged.
    static int boundary(int cell, int length, int target) {
        return (int) (((long) cell * target + length / 2) / length);
    }

    public boolean applyTransform(SelectionState sel) {
        var from = originalMax.minus(originalMin).plus(1);
        var to = proposedMax.minus(proposedMin).abs().plus(1);
        var min = proposedMin.min(proposedMax);
        var turn = new SelectionRotation(centerWorldPos(), angles);
        long limit = Math.max(1048576L, sel.size());
        if (!SelectionState.fitsCopyLimit(to) || (long) to.x() * to.y() * to.z() > limit) return false;
        Set<Long> next = new java.util.HashSet<>();
        if (isCuboid) {
            for (int x = 0; x < to.x(); x++)
                for (int y = 0; y < to.y(); y++)
                    for (int z = 0; z < to.z(); z++) if (!add(next, turn.rotate(min.plus(x, y, z)))) return false;
        } else {
            for (long key : sel.getSelectedBlocks()) {
                var pos = SelectionState.unpack(key).minus(originalMin);
                for (int x = boundary(pos.x(), from.x(), to.x()); x < boundary(pos.x() + 1, from.x(), to.x()); x++)
                    for (int y = boundary(pos.y(), from.y(), to.y()); y < boundary(pos.y() + 1, from.y(), to.y()); y++)
                        for (int z = boundary(pos.z(), from.z(), to.z());
                                z < boundary(pos.z() + 1, from.z(), to.z());
                                z++) if (!add(next, turn.rotate(min.plus(x, y, z)))) return false;
            }
        }
        if (next.isEmpty()) return false;
        if (autoEdit) next.addAll(prior);
        sel.applyOp(next, BooleanOp.REPLACE);
        cancel();
        return true;
    }

    private static boolean add(Set<Long> next, Vec3DInt p) {
        if (p.y() < 0 || p.y() > 255 || Math.abs(p.x()) >= 30000000 || Math.abs(p.z()) >= 30000000) return false;
        next.add(SelectionState.pack(p));
        return true;
    }

    public void applyBox(SelectionState sel, Vec3DInt min, Vec3DInt max) {
        Set<Long> next = SelectionState.aabbBlocks(min, max);
        if (autoEdit) next.addAll(prior);
        sel.applyOp(next, BooleanOp.REPLACE);
        if (autoEdit) editBox(sel, min, max, prior);
        else cancel();
    }

    // Orient the editable diagonal towards the corner nearest the cursor. Keep
    // both endpoints fixed for the duration of a drag, even across the opposite face.
    public void pickCorner(double x, double y) {
        if (!autoEdit || isAnyGizmoDragging()) return;
        double best = 75 * 75;
        cornerVisible = false;
        for (int mask = 0; mask < 8; mask++) {
            Vec3DInt corner = corner(originalMin, originalMax, mask);
            var pixel = centerAxis.getProjection().project(corner.toDouble().plus(.5));
            if (pixel == null) continue;
            double dx = pixel.x() - x, dy = pixel.y() - y, dist = dx * dx + dy * dy;
            if (dist >= best) continue;
            best = dist;
            cornerVisible = true;
            proposedMin = corner;
            proposedMax = corner(originalMin, originalMax, 7 - mask);
        }
    }

    static Vec3DInt corner(Vec3DInt lo, Vec3DInt hi, int mask) {
        return Vec3DInt.from(
                (mask & 1) == 0 ? lo.x() : hi.x(),
                (mask & 2) == 0 ? lo.y() : hi.y(),
                (mask & 4) == 0 ? lo.z() : hi.z());
    }

    /** True when the selection was a full AABB at activation — enables per-corner gizmos. */
    public boolean isCuboid = false;

    public long capturedSelVersion = -1;

    /** Bounds captured at activation. */
    public Vec3DInt originalMin = Vec3DInt.ZERO;

    public Vec3DInt originalMax = Vec3DInt.ZERO;

    /** Live-updated proposed bounds driven by gizmo drags. */
    public Vec3DInt proposedMin = Vec3DInt.ZERO;

    public Vec3DInt proposedMax = Vec3DInt.ZERO;

    /** Corner positions at the start of a center-gizmo drag. */
    public Vec3DInt centerDragBaseMin = Vec3DInt.ZERO;

    public Vec3DInt centerDragBaseMax = Vec3DInt.ZERO;

    // ── Gizmos ────────────────────────────────────────────────────────────────

    public final ViewPlaneGizmo centerViewPlane = new ViewPlaneGizmo();
    public final TranslationGizmo centerAxis = new TranslationGizmo();
    public final PlaneTranslationGizmo centerPlane = new PlaneTranslationGizmo();

    /** Gizmo at the min corner — only rendered/interacted when {@code isCuboid}. */
    public final TranslationGizmo minAxis = new TranslationGizmo(false);

    public final PlaneTranslationGizmo minPlane = new PlaneTranslationGizmo();

    /** Gizmo at the max corner — only rendered/interacted when {@code isCuboid}. */
    public final TranslationGizmo maxAxis = new TranslationGizmo(false);

    public final PlaneTranslationGizmo maxPlane = new PlaneTranslationGizmo();

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void activate(SelectionState sel) {
        if (!sel.hasSelection()) return;
        originalMin = sel.min();
        originalMax = sel.max();
        proposedMin = originalMin;
        proposedMax = originalMax;
        isCuboid = sel.size() == (long) sel.width() * sel.height() * sel.depth();
        capturedSelVersion = sel.renderVersion;
        resetGizmos();
        active = true;
        autoEdit = false;
        prior = Collections.emptySet();
        cornerVisible = true;
    }

    public void cancel() {
        active = false;
        autoEdit = false;
        prior = Collections.emptySet();
        resetGizmos();
    }

    // ── Gizmo positions ───────────────────────────────────────────────────────

    public Vec3DDouble centerWorldPos() {
        return proposedMin.toDouble().plus(proposedMax.toDouble()).plus(1.0).divide(2.0);
    }

    public Vec3DDouble minWorldPos() {
        return proposedMin.toDouble().plus(0.5);
    }

    public Vec3DDouble maxWorldPos() {
        return proposedMax.toDouble().plus(0.5);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public boolean isAnyGizmoDragging() {
        return rotation.isDragging()
                || scaling.isDragging()
                || centerViewPlane.isDragging()
                || centerAxis.isDragging()
                || centerPlane.isDragging()
                || minAxis.isDragging()
                || minPlane.isDragging()
                || maxAxis.isDragging()
                || maxPlane.isDragging();
    }

    /**
     * Apply an integer translation to proposedMin/Max, derived from a center-gizmo anchor update.
     * Clamps Y to [0, 255].
     */
    public void applyCenterDrag(Vec3DDouble anchor, boolean snap) {
        Vec3DDouble centerBase = centerDragBaseMin
                .toDouble()
                .plus(centerDragBaseMax.toDouble())
                .plus(1.0)
                .divide(2.0);
        Vec3DDouble delta = anchor.minus(centerBase);
        Vec3DInt intDelta = snap ? Vec3DInt.round(delta) : Vec3DInt.floor(delta);
        intDelta = SelectionState.clampTranslation(centerDragBaseMin, centerDragBaseMax, intDelta);
        proposedMin = centerDragBaseMin.plus(intDelta);
        proposedMax = centerDragBaseMax.plus(intDelta);
    }

    public void applyMinDrag(Vec3DDouble anchor, boolean snap) {
        Vec3DInt newMin = snap ? Vec3DInt.round(anchor.plus(-.5)) : Vec3DInt.floor(anchor);
        proposedMin = SelectionState.clampCorner(newMin);
    }

    public void applyMaxDrag(Vec3DDouble anchor, boolean snap) {
        Vec3DInt newMax = snap ? Vec3DInt.round(anchor.plus(-.5)) : Vec3DInt.floor(anchor);
        proposedMax = SelectionState.clampCorner(newMax);
    }

    /** Axis-flip hints so corner gizmos point outward from the selection. */
    public void configureMinGizmoFlips() {
        minAxis.pairedAxes = autoEdit ? coincidentAxes(proposedMin, proposedMax) : 0;
        minAxis.axisFlip[0] = proposedMin.x() <= proposedMax.x() ? -1f : 1f;
        minAxis.axisFlip[1] =
                proposedMin.y() < proposedMax.y() || (proposedMin.y() == proposedMax.y() && !autoEdit) ? -1f : 1f;
        minAxis.axisFlip[2] = proposedMin.z() <= proposedMax.z() ? -1f : 1f;
        System.arraycopy(minAxis.axisFlip, 0, minPlane.axisFlip, 0, 3);
    }

    static int coincidentAxes(Vec3DInt first, Vec3DInt second) {
        return (first.x() == second.x() ? 1 : 0)
                | (first.y() == second.y() ? 2 : 0)
                | (first.z() == second.z() ? 4 : 0);
    }

    public void configureMaxGizmoFlips() {
        maxAxis.axisFlip[0] = proposedMax.x() >= proposedMin.x() ? 1f : -1f;
        maxAxis.axisFlip[1] = proposedMax.y() >= proposedMin.y() ? 1f : -1f;
        maxAxis.axisFlip[2] = proposedMax.z() >= proposedMin.z() ? 1f : -1f;
        System.arraycopy(maxAxis.axisFlip, 0, maxPlane.axisFlip, 0, 3);
    }

    private void resetGizmos() {
        angles = Vec3DFloat.ZERO;
        rotation.reset();
        scaling.reset();
        centerViewPlane.reset();
        centerAxis.reset();
        centerPlane.reset();
        minAxis.reset();
        minPlane.reset();
        maxAxis.reset();
        maxPlane.reset();
    }
}

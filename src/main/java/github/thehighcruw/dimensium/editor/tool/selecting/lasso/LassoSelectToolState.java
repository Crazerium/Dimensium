/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.List;

public class LassoSelectToolState {

    public static final LassoSelectToolState INSTANCE = new LassoSelectToolState();

    public int lassoDepth = 8;
    public boolean lassoIncludeNonSolid = true;

    /** Screen-space polygon points [screenX, screenY] accumulated during RMB drag. */
    public final List<float[]> polygonPoints = new ArrayList<>();

    public boolean dragging = false;
    public boolean polygon, convex;
    public boolean manualFreehand;
    private boolean paused;

    public boolean waitForEnter() {
        return manualFreehand || paused;
    }

    final TranslationGizmo arrows = new TranslationGizmo();
    Vec3DInt moving;

    boolean editingPoint() {
        return convex && hull.editing >= 0 && hull.editing < hull.points.size();
    }

    Vec3DDouble center() {
        return (moving != null ? moving : hull.points.get(hull.editing))
                .toDouble()
                .plus(.5);
    }

    boolean beginMove(int x, int y) {
        if (!editingPoint() || arrows.hoveredAxis == TranslationGizmo.Axis.NONE) return false;
        arrows.startDrag(x, y, center(), center(), Vec3DFloat.ZERO);
        return arrows.isDragging();
    }

    public boolean releasePoint() {
        if (!arrows.isDragging()) return false;
        arrows.endDrag();
        if (moving != null && editingPoint() && !hull.points.contains(moving)) {
            int selected = hull.editing;
            hull.place(moving);
            hull.editing = selected;
        }
        moving = null;
        return true;
    }

    public boolean movingPoint() {
        return arrows.isDragging();
    }

    public void removePoint() {
        if (convex) {
            stopMoving();
            hull.removePoint();
        } else step(false);
    }

    public void stopMoving() {
        arrows.reset();
        moving = null;
    }

    final ConvexDraft hull = new ConvexDraft();
    public boolean closed = true;

    private final java.util.Deque<float[]> redo = new java.util.ArrayDeque<>();

    public void addPoint(float x, float y) {
        polygonPoints.add(new float[] {x, y});
        redo.clear();
        dragging = true;
    }

    public boolean editing() {
        if (convex) return hull.hasStep(false) || hull.hasStep(true);
        return !polygonPoints.isEmpty() || !redo.isEmpty();
    }

    public boolean hasStep(boolean forward) {
        if (convex) return hull.hasStep(forward);
        return forward ? !redo.isEmpty() : !polygonPoints.isEmpty();
    }

    public void step(boolean forward) {
        if (convex) {
            stopMoving();
            hull.step(forward);
            return;
        }
        if (!hasStep(forward)) return;
        if (!polygon) paused = true;
        if (forward) polygonPoints.add(redo.pop());
        else redo.push(polygonPoints.remove(polygonPoints.size() - 1));
        dragging = !polygonPoints.isEmpty();
    }

    public void resume() {
        dragging = !polygonPoints.isEmpty();
        if (!polygon && dragging) paused = true;
    }

    public int steps(boolean forward) {
        return convex ? hull.steps(forward) : forward ? redo.size() : polygonPoints.size();
    }

    public void cancel() {
        stopMoving();
        hull.reset();
        paused = false;
        redo.clear();
        dragging = false;
        polygonPoints.clear();
    }

    private LassoSelectToolState() {}
}

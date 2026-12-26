/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import java.util.ArrayList;
import java.util.List;

public class LassoSelectToolState {

    public static final LassoSelectToolState INSTANCE = new LassoSelectToolState();

    public int lassoDepth = 8;
    public boolean lassoIncludeNonSolid = false;

    /** Screen-space polygon points [screenX, screenY] accumulated during RMB drag. */
    public final List<float[]> polygonPoints = new ArrayList<>();

    public boolean dragging = false;
    public boolean polygon, convex;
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
        return polygon && (!polygonPoints.isEmpty() || !redo.isEmpty());
    }

    public boolean hasStep(boolean forward) {
        if (convex) return hull.hasStep(forward);
        return forward ? !redo.isEmpty() : !polygonPoints.isEmpty();
    }

    public void step(boolean forward) {
        if (convex) {
            hull.step(forward);
            return;
        }
        if (!hasStep(forward)) return;
        if (forward) polygonPoints.add(redo.pop());
        else redo.push(polygonPoints.remove(polygonPoints.size() - 1));
        dragging = !polygonPoints.isEmpty();
    }

    public void cancel() {
        hull.reset();
        redo.clear();
        dragging = false;
        polygonPoints.clear();
    }

    private LassoSelectToolState() {}
}

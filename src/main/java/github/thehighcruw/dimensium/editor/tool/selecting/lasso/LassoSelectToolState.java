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
    public boolean polygon;
    public boolean closed = true;

    public void cancel() {
        dragging = false;
        polygonPoints.clear();
    }

    private LassoSelectToolState() {}
}

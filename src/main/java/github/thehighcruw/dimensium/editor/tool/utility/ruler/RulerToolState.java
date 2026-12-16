/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.List;

public class RulerToolState {

    public static final RulerToolState INSTANCE = new RulerToolState();

    public enum Mode {
        DEFAULT("dimensium.ruler.mode.default"),
        CIRCLE("dimensium.ruler.mode.circle");

        public final String label;

        Mode(String l) {
            label = l;
        }
    }

    public final List<Vec3DInt> points = new ArrayList<>();
    public Mode mode = Mode.DEFAULT;
    public final List<List<Vec3DInt>> pinned = new ArrayList<>();

    public void pin() {
        if (points.size() >= 2) pinned.add(new ArrayList<>(points));
        points.clear();
    }

    public void removeLast() {
        if (!points.isEmpty()) points.remove(points.size() - 1);
    }

    public void clear() {
        pinned.clear();
        points.clear();
    }

    public static double distance(List<Vec3DInt> line) {
        double length = 0;
        for (int i = 1; i < line.size(); i++)
            length += line.get(i).minus(line.get(i - 1)).toDouble().length();
        return length;
    }
}

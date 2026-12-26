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
        CIRCLE("dimensium.ruler.mode.circle"),
        PROTRACTOR("dimensium.ruler.mode.protractor");

        public final String label;

        Mode(String l) {
            label = l;
        }
    }

    public final List<Vec3DInt> points = new ArrayList<>();
    public Mode mode = Mode.DEFAULT;

    public static final class Guide {

        public final Mode mode;
        public final List<Vec3DInt> points;
        public final int id;
        public String name = "";
        public boolean locked;
        public final float[] radii = {4, 4};
        public final float[] rotation = {0, 0, 0};
        public float screenX = .5f, screenY = .5f, radius = .18f, angle;

        private Guide(int id, Mode mode, List<Vec3DInt> source, boolean oval) {
            this.id = id;
            this.mode = mode;
            points = new ArrayList<>(source);
            if (mode == Mode.CIRCLE && source.size() >= 2) {
                var delta = source.get(1).minus(source.get(0));
                if (oval) {
                    radii[0] = Math.max(0.5f, Math.abs(delta.x()));
                    radii[1] = Math.max(0.5f, Math.abs(delta.z()));
                } else
                    radii[0] = radii[1] = Math.max(.5f, (float) delta.toDouble().length());
            }
        }
    }

    private int nextId = 1;
    public final List<Guide> pinned = new ArrayList<>();
    public Guide active;
    public boolean oval;

    public void pin() {
        if (points.size() >= 2 && mode != Mode.PROTRACTOR) {
            active = new Guide(nextId++, mode, points, oval);
            pinned.add(active);
        }
        points.clear();
        oval = false;
    }

    public void addPoint(Vec3DInt point, boolean ctrl) {
        if (mode == Mode.PROTRACTOR) {
            spawn(point);
            return;
        }
        points.add(point);
        if (mode == Mode.CIRCLE && points.size() == 2) {
            oval = ctrl;
            pin();
        }
    }

    public void spawn(Vec3DInt center) {
        points.clear();
        if (mode != Mode.PROTRACTOR) {
            points.add(center);
            points.add(center.plus(Vec3DInt.from(4, 0, 0)));
        }
        active = new Guide(nextId++, mode, points, false);
        pinned.add(active);
        points.clear();
    }

    public void remove(Guide guide) {
        if (guide == active) active = null;
        pinned.remove(guide);
    }

    public void removeLast() {
        if (!points.isEmpty()) points.remove(points.size() - 1);
    }

    public void clear() {
        active = null;
        nextId = 1;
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

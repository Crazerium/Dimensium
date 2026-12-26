/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState.Guide;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState.Mode;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import imgui.ImGui;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Measure in world space, hit-test in physical viewport pixels. */
public final class GuideManipulator {

    private static final RulerToolState STATE = RulerToolState.INSTANCE;
    private static final int[] COLORS = {0xff5959ff, 0xff69da56, 0xffffad56};
    private static final int MOVE = 1, TURN = 2, SIZE = 3;
    private static int mode = MOVE, axis = -1;
    private static Guide held, initial;
    private static float startX, startY;
    private static boolean oval;

    private GuideManipulator() {}

    public static boolean key(int key) {
        Guide guide = STATE.active;
        if (guide == null || guide.locked || !STATE.points.isEmpty()) return false;
        if (key == Keyboard.KEY_DELETE) {
            STATE.remove(guide);
            return true;
        }
        if (key == Keyboard.KEY_ESCAPE && held != null) {
            held.restore(initial);
            held = null;
            return true;
        }
        if (key == Keyboard.KEY_G) mode = MOVE;
        else if (key == Keyboard.KEY_R) mode = TURN;
        else if (key == Keyboard.KEY_S) mode = SIZE;
        else if (key == Keyboard.KEY_X || key == Keyboard.KEY_Y || key == Keyboard.KEY_Z) {
            axis = DimensiumConfig.mapAxis(key == Keyboard.KEY_X ? 0 : key == Keyboard.KEY_Y ? 1 : 2);
            return true;
        } else return false;
        axis = -1;
        return true;
    }

    private static Vec3DDouble center(Guide g) {
        var p = g.points.get(0).toDouble().plus(.5);
        return g.mode == Mode.CIRCLE
                ? p
                : p.lerp(g.points.get(g.points.size() - 1).toDouble().plus(.5), .5);
    }

    private static Vec3DDouble unit(int i) {
        return Vec3DInt.ZERO.withAxis(i, 1).toDouble();
    }

    private static void begin(Guide g, float x, float y) {
        held = STATE.active = g;
        initial = g.copy();
        STATE.remember();
        startX = x;
        startY = y;
    }

    static boolean mouse(boolean down, float x, float y, boolean panel) {
        if (!down) {
            boolean used = held != null;
            held = null;
            return used;
        }
        if (panel) return false;
        for (int i = STATE.pinned.size() - 1; i >= 0; i--) {
            Guide g = STATE.pinned.get(i);
            if (g.locked || g.mode == Mode.PROTRACTOR) continue;
            var center = center(g);
            var project = RulerToolRenderer.PROJECTION;
            var p = project.project(center);
            if (p == null) continue;
            float scale = RenderUtils.scaleFactor();
            double dx = x - p.x() * scale, dy = y - p.y() * scale;
            if (g == STATE.active)
                for (int a = 0; a < 3; a++) {
                    var d = project.computeAxisScreenDir(center, unit(a).toFloat())
                            .dir();
                    if (Math.hypot(dx - 54 * d.x(), dy - 54 * d.y()) < 10) {
                        axis = a;
                        oval = false;
                        begin(g, x, y);
                        return true;
                    }
                }
            if (Math.hypot(dx, dy) < 11) {
                if (g != STATE.active) {
                    mode = MOVE;
                    axis = -1;
                }
                oval = false;
                begin(g, x, y);
                return true;
            }
            if (g.mode == Mode.CIRCLE) {
                var local = onPlane(g, x, y, 1);
                if (local == null) continue;
                double u = local.x() / g.radii[0], v = local.z() / g.radii[1];
                double length = Math.hypot(u, v);
                if (length < .0001) continue;
                var point =
                        center.plus(matrix(g).mul(local.toFloat()).toDouble().divide(length));
                var edge = project.project(point);
                if (edge == null || Math.hypot(edge.x() * scale - x, edge.y() * scale - y) > 9) continue;
                mode = SIZE;
                oval = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
                axis = oval ? (Math.abs(u) > Math.abs(v) ? 0 : 2) : -1;
                begin(g, x, y);
                return true;
            }
        }
        return false;
    }

    private static Mat3DFloat matrix(Guide guide) {
        float[] r = guide.rotation;
        return Mat3DFloat.fromEulerDeg(r[0], r[1], r[2]);
    }

    private static Vec3DDouble onPlane(Guide g, float x, float y, int normalAxis) {
        var m = matrix(g);
        var c = center(g);
        var n = normalAxis < 0
                ? RulerToolRenderer.PROJECTION.eye().minus(c).normalize()
                : m.mul(unit(normalAxis).toFloat()).toDouble();
        float s = RenderUtils.scaleFactor();
        var ray = RulerToolRenderer.PROJECTION.unprojectRay(Math.round(x / s), Math.round(y / s));
        if (ray == null || Math.abs(n.dot(ray.dir())) < 1e-6) return null;
        double t = c.minus(ray.origin()).dot(n) / ray.dir().dot(n);
        if (t <= 0 || !Double.isFinite(t)) return null;
        var local = ray.origin().plus(ray.dir().times(t)).minus(c);
        return normalAxis < 0 ? local : m.mulTranspose(local.toFloat()).toDouble();
    }

    private static void update(float x, float y) {
        double dx = x - startX, dy = y - startY;
        var pivot = center(initial);
        if (mode == MOVE) {
            Vec3DDouble delta;
            if (axis < 0) {
                var from = onPlane(initial, startX, startY, -1);
                var to = onPlane(initial, x, y, -1);
                if (from == null || to == null) return;
                delta = to.minus(from);
            } else {
                var a = RulerToolRenderer.PROJECTION.computeAxisScreenDir(
                        pivot, unit(axis).toFloat());
                delta = unit(axis)
                        .times((dx * a.dir().x() + dy * a.dir().y())
                                / Math.max(.001, a.pixelsPerUnit() * RenderUtils.scaleFactor()));
            }
            for (int i = 0; i < held.points.size(); i++)
                held.points.set(i, initial.points.get(i).plus(delta.round()));
            return;
        }
        int a = axis < 0 ? 1 : axis;
        float angle = (float) (dx - dy) * .5f;
        double factor = Math.max(.01, Math.min(1000, Math.exp((dx - dy) / 120)));
        if (held.mode == Mode.CIRCLE) {
            if (mode == TURN) {
                held.rotation[a] = (initial.rotation[a] + angle) % 360;
                return;
            }
            var local = onPlane(initial, x, y, 1);
            var start = onPlane(initial, startX, startY, 1);
            if (local != null && start != null && start.length() > .1 && (axis < 0 || oval))
                factor = local.length() / start.length();
            for (int i = 0; i < 2; i++)
                if (axis < 0 || axis == 1 || i * 2 == axis)
                    held.radii[i] = (float) Math.max(.5, Math.min(30000000, initial.radii[i] * factor));
        } else {
            var angles = unit(a).times(angle);
            var rot = Mat3DFloat.fromEulerDeg((float) angles.x(), (float) angles.y(), (float) angles.z());
            for (int i = 0; i < held.points.size(); i++) {
                var offset = initial.points.get(i).toDouble().plus(.5).minus(pivot);
                var changed = mode == TURN ? rot.mul(offset.toFloat()).toDouble() : offset.times(factor);
                held.points.set(i, pivot.plus(changed).floor());
            }
        }
    }

    static void draw(float mx, float my) {
        Guide g = STATE.active;
        if (held != null && (g != held || held.locked || !Mouse.isButtonDown(0))) held = null;
        if (held != null) update(mx, my);
        if (g == null || g.locked || g.mode == Mode.PROTRACTOR) return;
        var p = center(g);
        var projection = RulerToolRenderer.PROJECTION;
        var c = projection.project(p);
        if (c == null) return;
        float x = (float) c.x() * RenderUtils.scaleFactor(), y = (float) c.y() * RenderUtils.scaleFactor();
        var draw = ImGui.getForegroundDrawList();
        draw.addCircleFilled(x, y, 5, 0xffffffff);
        draw.addText(x + 8, y + 7, 0xffffffff, mode == MOVE ? "G" : mode == TURN ? "R" : "S");
        for (int i = 0; i < 3; i++) {
            int a = DimensiumConfig.mapAxis(i);
            var d = projection.computeAxisScreenDir(p, unit(a).toFloat()).dir();
            float tx = x + 54 * (float) d.x(), ty = y + 54 * (float) d.y();
            int color = axis == a ? 0xffffffff : COLORS[i];
            draw.addLine(x, y, tx, ty, color, 2);
            draw.addCircleFilled(tx, ty, 5, color);
            draw.addText(tx + 5, ty - 7, color, "XYZ".substring(i, i + 1));
        }
    }
}

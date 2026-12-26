/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import imgui.ImGui;

/** Screen-space measurements stored relative to the active viewport. */
public final class ProtractorOverlay {

    private ProtractorOverlay() {}

    private static RulerToolState.Guide held;
    private static boolean pivot;

    public static boolean mouse(int button, boolean down, float x, float y, boolean panel) {
        if (button != 0) return false;
        boolean ruler = DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.RULER;
        if (!down && GuideManipulator.mouse(false, x, y, panel)) return true;
        if (!down) {
            boolean consumed = held != null;
            held = null;
            return consumed;
        }
        var view = ViewportRegistry.INSTANCE.active();
        if (panel || view == null || !ruler) return false;
        var state = RulerToolState.INSTANCE;
        for (int i = state.pinned.size() - 1; i >= 0; i--) {
            var g = state.pinned.get(i);
            if (g.mode != RulerToolState.Mode.PROTRACTOR || g.locked) continue;
            double dx = x - view.contentX - g.screenX * view.contentW,
                    dy = y - view.contentY - g.screenY * view.contentH;
            double radius = g.radius * Math.min(view.contentW, view.contentH);
            pivot = Math.hypot(dx, dy) <= 12;
            if (pivot || Math.hypot(dx - radius * Math.cos(g.angle), dy - radius * Math.sin(g.angle)) <= 12) {
                state.remember();
                held = state.active = g;
                return true;
            }
        }
        return GuideManipulator.mouse(true, x, y, false);
    }

    private static String title(RulerToolState.Guide g) {
        String type = I18n.format(g.mode.label);
        return g.name.isEmpty() ? type + " " + g.id : g.name + " (" + type + ")";
    }

    private static void worldHint(RulerToolState.Guide g, float mx, float my) {
        if (g.points.isEmpty()) return;
        var p = g.points.get(0).toDouble().plus(.5);
        boolean circle = g.mode == RulerToolState.Mode.CIRCLE;
        if (!circle)
            p = p.plus(g.points.get(g.points.size() - 1).toDouble().plus(.5)).times(.5);
        var screen = RulerToolRenderer.PROJECTION.project(p);
        if (screen == null) return;
        double scale = RenderUtils.scaleFactor();
        if (Math.hypot(mx - screen.x() * scale, my - screen.y() * scale) > 16) return;
        String size = circle
                ? String.format("%.1f × %.1f", 2 * g.radii[0], 2 * g.radii[1])
                : String.format("%.2f", RulerToolState.distance(g.points));
        ImGui.setTooltip(title(g) + String.format("\nXYZ  %.1f  %.1f  %.1f\n", p.x(), p.y(), p.z()) + size);
    }

    public static void render(float mouseX, float mouseY) {
        var state = RulerToolState.INSTANCE;
        if (held != null && (!state.pinned.contains(held) || held.locked || !org.lwjgl.input.Mouse.isButtonDown(0)))
            held = null;
        if (state.pinned.isEmpty()) return;
        var view = ViewportRegistry.INSTANCE.active();
        if (view == null || view.contentW < 1 || view.contentH < 1) return;
        var draw = ImGui.getForegroundDrawList();
        float left = view.contentX, top = view.contentY, w = view.contentW, h = view.contentH;
        draw.pushClipRect(left, top, left + w, top + h);
        for (var g : state.pinned) {
            if (g.mode != RulerToolState.Mode.PROTRACTOR) {
                worldHint(g, mouseX, mouseY);
                continue;
            }
            if (g == held && pivot) {
                g.screenX = Math.max(0, Math.min(1, (mouseX - left) / w));
                g.screenY = Math.max(0, Math.min(1, (mouseY - top) / h));
            }
            float x = left + w * g.screenX, y = top + h * g.screenY;
            if (g == held && !pivot) {
                g.angle = (float) Math.atan2(mouseY - y, mouseX - x);
                g.radius = Math.max(.06f, Math.min(1f, (float) Math.hypot(mouseX - x, mouseY - y) / Math.min(w, h)));
            }
            float radius = g.radius * Math.min(w, h);
            int color = state.active == g ? 0xfff0f0f0 : 0xff61dbff;
            float dx = (float) Math.cos(g.angle) * radius, dy = (float) Math.sin(g.angle) * radius;
            draw.addLine(x - dx, y - dy, x + dx, y + dy, color, 2);
            draw.addCircleFilled(x, y, 5, color);
            draw.addCircleFilled(x + dx, y + dy, 5, color);
            float lastX = x + dx, lastY = y + dy;
            for (int i = 0; i <= 180; i++) {
                double a = g.angle - Math.toRadians(i);
                float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                float px = x + cx * radius, py = y + cy * radius;
                float length = i % 10 == 0 ? 12 : i % 5 == 0 ? 8 : 4;
                draw.addLine(lastX, lastY, px, py, color, 1);
                draw.addLine(px, py, px - length * cx, py - length * cy, color, 1);
                if (i % 30 == 0) {
                    String label = Integer.toString(i);
                    draw.addText(
                            px + 15 * cx - ImGui.calcTextSizeX(label) / 2,
                            py + 15 * cy - ImGui.getFontSize() / 2,
                            color,
                            label);
                }
                lastX = px;
                lastY = py;
            }
            if (Math.hypot(mouseX - x, mouseY - y) < 12)
                draw.addText(x + 10, y + 10, color, title(g) + " · " + Math.round(radius * 2) + " px");
        }
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.RULER) GuideManipulator.draw(mouseX, mouseY);
        draw.popClipRect();
    }
}

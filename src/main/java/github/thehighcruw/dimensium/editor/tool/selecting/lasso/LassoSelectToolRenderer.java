/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.tool.ToolRenderer;
import github.thehighcruw.dimensium.editor.window.viewport.world.GizmoProjection;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class LassoSelectToolRenderer implements ToolRenderer {

    public static final LassoSelectToolRenderer INSTANCE = new LassoSelectToolRenderer();

    private LassoSelectToolRenderer() {}

    private static final GizmoProjection PROJECTION = new GizmoProjection();
    private static boolean captured;

    @Override
    public void renderWorldPreview(Minecraft mc, Vec3DDouble camPos) {
        if (LassoSelectToolState.INSTANCE.convex) {
            PROJECTION.capture(camPos);
            captured = true;
        }
    }

    private static void drawHull(ConvexDraft hull, float scale) {
        if (!captured) return;
        var draw = ImGui.getForegroundDrawList();
        for (int i = 0; i < hull.points.size(); i++) {
            var a = hull.points.get(i);
            var screen = PROJECTION.project(a.toDouble().plus(.5));
            if (screen == null) continue;
            float x = (float) screen.x() * scale, y = (float) screen.y() * scale;
            for (int j = 0; j < i; j++) {
                var b = hull.points.get(j);
                if (!hull.edge(a, b)) continue;
                var other = PROJECTION.project(b.toDouble().plus(.5));
                if (other != null)
                    draw.addLine(x, y, (float) other.x() * scale, (float) other.y() * scale, 0xffcbec65, 2f);
            }
            draw.addCircleFilled(x, y, 5f, i == hull.editing ? 0xff33bbff : 0xffffffff);
            draw.addText(x + 6, y + 5, 0xffffffff, "" + (i + 1));
        }
    }

    @Override
    public boolean isBlockAffected(Minecraft mc, Vec3DInt wc) {
        return false;
    }

    @Override
    public boolean renderHover(MovingObjectPosition mop, Vec3DDouble camPos) {
        return true;
    }

    public static void draw(float scale) {
        var lasso = LassoSelectToolState.INSTANCE;
        if (lasso.convex) {
            drawHull(lasso.hull, scale);
            return;
        }
        var points = lasso.polygonPoints;
        if (!lasso.dragging || points.isEmpty()) return;
        var draw = ImGui.getForegroundDrawList();
        int lineColor = InputHandler.isCtrlDown() ? 0xff0864ff : 0xffcbec65;
        float[] first = points.get(0), last = first;
        for (int i = 1; i <= points.size(); i++) {
            float[] next = i < points.size()
                    ? points.get(i)
                    : lasso.polygon && !lasso.closed
                            ? new float[] {FreecamState.INSTANCE.cursorX, FreecamState.INSTANCE.cursorY}
                            : first;
            draw.addLine(last[0] * scale, last[1] * scale, next[0] * scale, next[1] * scale, 0xb0000000, 4f);
            draw.addLine(last[0] * scale, last[1] * scale, next[0] * scale, next[1] * scale, lineColor, 2f);
            if (lasso.polygon) draw.addCircleFilled(last[0] * scale, last[1] * scale, 3.5f, 0xffffffff);
            last = next;
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.ToolRenderer;
import github.thehighcruw.dimensium.editor.window.viewport.world.BrushPreviewRenderer;
import github.thehighcruw.dimensium.editor.window.viewport.world.GizmoProjection;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.opengl.GL11;

@SideOnly(Side.CLIENT)
public class RulerToolRenderer implements ToolRenderer {

    @Override
    public boolean isBlockAffected(Minecraft mc, Vec3DInt wc) {
        return false;
    }

    @Override
    public void renderWorldPreview(Minecraft mc, Vec3DDouble camPos) {
        BrushPreviewRenderer.INSTANCE.render(this, mc, camPos);
    }

    /** Placed lines remain visible independently of the cursor hit and selected tool. */
    static final GizmoProjection PROJECTION = new GizmoProjection();

    public static void renderLines(Minecraft mc, Vec3DDouble camPos) {
        RulerToolState state = RulerToolState.INSTANCE;
        if (state.pinned.isEmpty() && state.points.size() < 2) return;
        if (!state.pinned.isEmpty()) PROJECTION.capture(camPos);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        for (var guide : state.pinned) {
            if (guide.mode == RulerToolState.Mode.CIRCLE) drawCircle(guide, camPos);
            else if (guide.mode == RulerToolState.Mode.DEFAULT) renderLine(mc, camPos, guide.points);
        }
        renderLine(mc, camPos, state.points);
        GL11.glPopAttrib();
    }

    private static void drawCircle(RulerToolState.Guide guide, Vec3DDouble camPos) {
        Vec3DDouble center = guide.points.get(0).toDouble().plus(.5).minus(camPos);
        float[] r = guide.rotation;
        var matrix = Mat3DFloat.fromEulerDeg(r[0], r[1], r[2]);
        var u = matrix.mul(Vec3DFloat.from(guide.radii[0], 0, 0)).toDouble();
        var v = matrix.mul(Vec3DFloat.from(0, 0, guide.radii[1])).toDouble();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glLineWidth(2f);
        if (guide == RulerToolState.INSTANCE.active) GL11.glColor4f(1, 1, 1, 1);
        else GL11.glColor4f(1, .85f, .1f, .95f);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        int segments = Math.max(64, Math.min(512, (int) Math.ceil(Math.max(guide.radii[0], guide.radii[1]) * 4)));
        for (int i = 0; i < segments; i++) {
            double angle = 2 * Math.PI * i / segments;
            double x = Math.cos(angle), z = Math.sin(angle);
            GL11.glVertex3d(
                    center.x() + x * u.x() + z * v.x(),
                    center.y() + x * u.y() + z * v.y(),
                    center.z() + x * u.z() + z * v.z());
        }
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void renderLine(Minecraft mc, Vec3DDouble camPos, List<Vec3DInt> points) {
        if (points.size() < 2) return;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glLineWidth(2f);
        GL11.glColor4f(1f, 0.85f, 0.1f, 0.95f);
        GL11.glBegin(GL11.GL_LINE_STRIP);
        for (Vec3DInt point : points) {
            Vec3DDouble p = point.toDouble().plus(0.5).minus(camPos);
            GL11.glVertex3d(p.x(), p.y(), p.z());
        }
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        for (int i = 1; i < points.size(); i++) {
            Vec3DInt from = points.get(i - 1), to = points.get(i);
            Vec3DDouble mid =
                    from.toDouble().plus(to.toDouble()).plus(1).times(0.5).minus(camPos);
            double distance = to.minus(from).toDouble().length();
            String label =
                    distance == (int) distance ? Integer.toString((int) distance) : String.format("%.2f", distance);
            float scale = (float) Math.max(0.008, mid.length() * 0.0022);
            GL11.glPushMatrix();
            GL11.glTranslated(mid.x(), mid.y(), mid.z());
            GL11.glRotatef(-mc.renderViewEntity.rotationYaw, 0, 1, 0);
            GL11.glRotatef(mc.renderViewEntity.rotationPitch, 1, 0, 0);
            GL11.glScalef(-scale, -scale, scale);
            mc.fontRenderer.drawStringWithShadow(label, -mc.fontRenderer.getStringWidth(label) / 2, -11, 0xFFDE60);
            GL11.glPopMatrix();
        }
    }

    @Override
    public boolean renderHover(MovingObjectPosition mop, Vec3DDouble camPos) {
        List<Vec3DInt> points = RulerToolState.INSTANCE.points;
        Vec3DInt hover = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);

        GL11.glPushMatrix();
        GL11.glTranslated(-camPos.x(), -camPos.y(), -camPos.z());
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(2.0f);
        GL11.glColor4f(1.0f, 0.85f, 0.1f, 0.9f);

        Vec3DDouble hd = hover.toDouble();
        Vec3DDouble hd1 = hd.plus(1.0);
        Vec3DDouble hc = hd.plus(0.5);

        GL11.glBegin(GL11.GL_LINES);

        // line from last point (or cursor cross) to cursor
        if (!points.isEmpty()) {
            Vec3DDouble lastCenter = points.get(points.size() - 1).toDouble().plus(0.5);
            GL11.glColor4f(1.0f, 0.85f, 0.1f, 0.45f);
            GL11.glVertex3d(lastCenter.x(), lastCenter.y(), lastCenter.z());
            GL11.glVertex3d(hc.x(), hc.y(), hc.z());
        }

        GL11.glEnd();

        // cursor cross — always visible so hover is never blank
        GL11.glBegin(GL11.GL_LINES);
        GL11.glColor4f(1.0f, 0.85f, 0.1f, 0.9f);
        GL11.glVertex3d(hd.x(), hc.y(), hc.z());
        GL11.glVertex3d(hd1.x(), hc.y(), hc.z());
        GL11.glVertex3d(hc.x(), hd.y(), hc.z());
        GL11.glVertex3d(hc.x(), hd1.y(), hc.z());
        GL11.glVertex3d(hc.x(), hc.y(), hd.z());
        GL11.glVertex3d(hc.x(), hc.y(), hd1.z());
        GL11.glEnd();

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glLineWidth(1.0f);
        GL11.glPopMatrix();

        return true;
    }
}

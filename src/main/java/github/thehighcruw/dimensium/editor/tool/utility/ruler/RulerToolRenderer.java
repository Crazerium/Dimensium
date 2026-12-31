/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.tool.ToolRenderer;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.viewport.world.BrushPreviewRenderer;
import github.thehighcruw.dimensium.editor.window.viewport.world.GizmoProjection;
import github.thehighcruw.dimensium.shared.SelectionState;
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
            label(mc, mid, label);
        }
    }

    static Vec3DFloat transformedEdge(Mat3DFloat rotation, Vec3DFloat local, Vec3DFloat scale, boolean world) {
        return world ? rotation.mul(local).times(scale) : rotation.mul(local.times(scale));
    }

    static float edgeScale(Mat3DFloat rotation, Vec3DFloat scale, int axis, boolean world) {
        if (!world) return axis == 0 ? scale.x() : axis == 1 ? scale.y() : scale.z();
        var direction = rotation.mul(Vec3DInt.ZERO.withAxis(axis, 1).toFloat());
        var edge = direction.times(scale);
        return Math.copySign(edge.length(), edge.dot(direction));
    }

    static String edgeLabel(int axis, double length, int delta, Float scale) {
        double rounded = Math.round(length * 100) / 100d;
        String name = "XYZ".charAt(axis) + " "
                + (rounded == (long) rounded ? Long.toString((long) rounded) : Double.toString(rounded));
        if (delta != 0) name += " (" + (delta > 0 ? "+" : "") + delta + ")";
        if (scale != null) name += String.format(java.util.Locale.ROOT, " ×%.2f", scale);
        return name;
    }

    static float labelScale(boolean ortho, float halfHeight, double distance) {
        return ortho ? halfHeight * .005f : (float) Math.max(.012, distance * .0033);
    }

    public static void measure(Minecraft mc, SelectionState sel, Vec3DDouble eye) {
        var stack = StackPlacement.INSTANCE;
        var paste = ClipboardPlacementState.INSTANCE;
        var move = MoveToolState.INSTANCE;
        var edit = MoveSelectionState.INSTANCE;
        boolean box = sel.boxConfirmed || sel.pendingPos1;
        if (!sel.hasSelection() && !box && !paste.active) return;
        Vec3DInt origin = paste.active ? paste.anchor : box ? sel.pendingPos.min(sel.pendingPos2) : sel.min();
        Vec3DInt size = paste.active
                ? paste.clipDim
                : box
                        ? sel.pendingPos.minus(sel.pendingPos2).abs().plus(1)
                        : sel.max().minus(sel.min()).plus(1);
        var factor = paste.active ? paste.scale : move.active ? move.scale : null;

        boolean extending = stack.active() && stack.expanding();
        boolean editing = edit.active && !paste.active && !move.active && !extending;
        var angles = paste.active ? paste.rot : editing ? edit.angles : Vec3DFloat.ZERO;
        var rotation = ShapeMath.buildRotationMatrix(angles.x(), angles.y(), angles.z());
        var initial = size;
        if (extending) {
            initial = sel.max().minus(sel.min()).plus(1);
            origin = sel.min().plus(stack.lowerOffset());
            size = stack.previewSize();
        } else if (editing) {
            initial = edit.originalMax.minus(edit.originalMin).abs().plus(1);
            origin = edit.proposedMin.min(edit.proposedMax);
            size = edit.proposedMax.minus(edit.proposedMin).abs().plus(1);
            if (!size.equals(initial)) factor = size.toFloat().divide(initial.toFloat());
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            for (int axis = 0; axis < 3; axis++) {
                int length = size.get(axis), delta = length - initial.get(axis);
                if (length <= 1 && delta == 0 && factor == null) continue;
                Float multiplier =
                        factor == null ? null : edgeScale(rotation, factor, axis, paste.active && paste.worldScale);
                double actual = paste.active ? length * Math.abs(multiplier) : length;
                String name = edgeLabel(axis, actual, delta, multiplier);
                for (int i = 0; i < 4; i++) {
                    double[] off = {0, 0, 0};
                    off[axis] = length * .5;
                    for (int j = 1; j < 3; j++) {
                        int side = (axis + j) % 3;
                        if ((i & (1 << (j - 1))) != 0) off[side] = size.get(side);
                    }
                    var point = origin.toDouble().plus(Vec3DDouble.from(off[0], off[1], off[2]));
                    String caption = name;
                    if (paste.active || editing) {
                        var local = Vec3DFloat.from((float) off[0], (float) off[1], (float) off[2])
                                .minus(size.toFloat().times(.5f));
                        point = paste.active
                                ? paste.center()
                                        .plus(transformedEdge(rotation, local, paste.scale, paste.worldScale)
                                                .toDouble())
                                : edit.centerWorldPos().plus(rotation.mul(local).toDouble());
                    } else if (move.active && !extending) {
                        var mid = move.corners.edgeCenter(axis, i);
                        if (mid != null) {
                            point = mid;
                            double span = move.corners.edgeLength(axis, i);
                            float scale = multiplier;
                            if (move.corners.free || move.corners.deformed()) {
                                var rot = ShapeMath.buildRotationMatrix(move.rot.x(), move.rot.y(), move.rot.z());
                                scale = Math.copySign(
                                        (float) (span / length), edgeScale(rot, move.scale, axis, move.worldScale));
                            }
                            caption = edgeLabel(axis, span, 0, scale);
                        }
                    }
                    label(mc, point.minus(eye), caption);
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void label(Minecraft mc, Vec3DDouble mid, String label) {
        var camera = FreecamState.INSTANCE;
        float scale = labelScale(camera.orthographic, camera.halfHeight, mid.length());
        GL11.glPushMatrix();
        GL11.glTranslated(mid.x(), mid.y(), mid.z());
        GL11.glRotatef(-mc.renderViewEntity.rotationYaw, 0, 1, 0);
        GL11.glRotatef(mc.renderViewEntity.rotationPitch, 1, 0, 0);
        GL11.glScalef(-scale, -scale, scale);
        mc.fontRenderer.drawStringWithShadow(label, -mc.fontRenderer.getStringWidth(label) / 2, -11, 0xFFDE60);
        GL11.glPopMatrix();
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

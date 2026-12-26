/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import imgui.type.ImInt;

/** Coordinates are local block offsets from the centre of the untransformed selection. */
public final class TransformPivot {

    private int mode;
    private final float[] offset = new float[3];

    public static int sourceIndex(int cell, float factor, int length) {
        int index = Math.min(length - 1, (int) (cell / Math.abs(factor)));
        return factor < 0 ? length - 1 - index : index;
    }

    public static Vec3DFloat dimensions(Vec3DInt dim, Vec3DFloat factor) {
        return dim.toFloat().times(factor.abs()).round().max(Vec3DInt.ONE).toFloat();
    }

    public Vec3DFloat shift(Vec3DInt dim, Vec3DFloat before, Vec3DFloat after, Vec3DFloat rotation) {
        if (mode == 0) return Vec3DFloat.ZERO;
        Vec3DFloat local = mode == 1
                ? dimensions(dim, after).minus(dimensions(dim, before)).times(.5f)
                : Vec3DFloat.from(offset[0], offset[1], offset[2]).times(before.minus(after));
        return Mat3DFloat.fromEulerDeg(rotation.x(), rotation.y(), rotation.z()).mul(local);
    }

    private boolean picking;
    public final TranslationGizmo arrows = new TranslationGizmo();

    public static TransformPivot editing() {
        var paste = ClipboardPlacementState.INSTANCE;
        var move = MoveToolState.INSTANCE;
        var p = paste.active ? paste.pivot : move.active ? move.pivot : null;
        return p != null && p.picking() ? p : null;
    }

    public Vec3DDouble point() {
        var paste = ClipboardPlacementState.INSTANCE;
        var move = MoveToolState.INSTANCE;
        return this == paste.pivot
                ? paste.center().plus(worldOffset(paste.scale, paste.rot).toDouble())
                : move.gizmoPos().plus(move.pivotOffset().toDouble());
    }

    public void stopPicking() {
        picking = false;
        arrows.reset();
    }

    public void drag(int x, int y) {
        if (!arrows.isDragging()) return;
        if (!org.lwjgl.input.Mouse.isButtonDown(0)) {
            stopPicking();
            return;
        }
        var p = arrows.updateDrag(x, y);
        if (p == null) return;
        var paste = ClipboardPlacementState.INSTANCE;
        var move = MoveToolState.INSTANCE;
        if (this == paste.pivot) pick(p.minus(paste.center()).toFloat(), paste.scale, paste.rot, false);
        else pick(p.minus(move.gizmoPos()).toFloat(), move.scale, move.rot, move.worldScale);
        picking = true;
    }

    public boolean picking() {
        return picking && custom();
    }

    public void pick(Vec3DFloat delta, Vec3DFloat scale, Vec3DFloat angles, boolean worldScale) {
        picking = false;
        if (delta == null || scale.x() == 0 || scale.y() == 0 || scale.z() == 0) return;
        var rot = Mat3DFloat.fromEulerDeg(angles.x(), angles.y(), angles.z());
        var local = worldScale
                ? rot.mulTranspose(delta.divide(scale))
                : rot.mulTranspose(delta).divide(scale);
        offset[0] = local.x();
        offset[1] = local.y();
        offset[2] = local.z();
    }

    public boolean custom() {
        return mode == 2;
    }

    public Vec3DFloat localOffset(Vec3DFloat scale) {
        return custom() ? Vec3DFloat.from(offset[0], offset[1], offset[2]).times(scale) : Vec3DFloat.ZERO;
    }

    public Vec3DFloat worldOffset(Vec3DFloat scale, Vec3DFloat rotation) {
        return Mat3DFloat.fromEulerDeg(rotation.x(), rotation.y(), rotation.z()).mul(localOffset(scale));
    }

    public Vec3DFloat rotate(Vec3DFloat previous, Vec3DFloat next, Vec3DFloat scale) {
        if (mode != 2) return Vec3DFloat.ZERO;
        Vec3DFloat pivot = localOffset(scale);
        return Mat3DFloat.fromEulerDeg(previous.x(), previous.y(), previous.z())
                .mul(pivot)
                .minus(Mat3DFloat.fromEulerDeg(next.x(), next.y(), next.z()).mul(pivot));
    }

    public String label() {
        if (!custom() || (offset[0] == 0 && offset[1] == 0 && offset[2] == 0)) return "";
        StringBuilder text = new StringBuilder("\n" + I18n.format("dimensium.pivot.custom"));
        for (int i = 0; i < 3; i++)
            if (offset[DimensiumConfig.mapAxis(i)] != 0)
                text.append(' ').append("XYZ".charAt(i)).append(' ').append(offset[DimensiumConfig.mapAxis(i)]);
        return text.toString();
    }

    public Vec3DFloat controls(Vec3DFloat scale) {
        ImInt selected = new ImInt(mode);
        String[] names = {
            I18n.format("dimensium.pivot.center"),
            I18n.format("dimensium.pivot.face"),
            I18n.format("dimensium.pivot.custom")
        };
        if (ImGui.combo(I18n.format("dimensium.pivot"), selected, names)) {
            stopPicking();
            mode = selected.get();
        }
        if (mode == 2) {
            if (ImGui.button(I18n.format(picking ? "dimensium.pivot.stop" : "dimensium.pivot.pick")))
                picking = !picking;
            ImGui.setNextItemWidth(Math.max(60, ImGui.getContentRegionAvailX() - ImGui.getFrameHeight() - 50));
            float[] display = new float[3];
            for (int i = 0; i < 3; i++) display[i] = offset[DimensiumConfig.mapAxis(i)];
            if (ImGui.inputFloat3("XYZ", display)) {
                for (int i = 0; i < 3; i++) offset[DimensiumConfig.mapAxis(i)] = display[i];
            }
            ImGui.sameLine();
            if (ImGui.smallButton("X##zeroOffset")) java.util.Arrays.fill(offset, 0);
        }
        for (int i = 0; i < 3; i++) {
            if (ImGui.button(I18n.format("dimensium.mirror.once", "XYZ".charAt(i)) + "##mirror" + i))
                scale = scale.times(
                        Vec3DInt.ONE.withAxis(DimensiumConfig.mapAxis(i), -1).toFloat());
        }
        var mirror = MirrorOrigin.current();
        if (mirror != null) mirror.controls();
        return scale;
    }
}

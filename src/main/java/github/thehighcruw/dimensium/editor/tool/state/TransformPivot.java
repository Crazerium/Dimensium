/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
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

    public Vec3DFloat controls(Vec3DFloat scale) {
        ImInt selected = new ImInt(mode);
        String[] names = {
            I18n.format("dimensium.pivot.center"),
            I18n.format("dimensium.pivot.face"),
            I18n.format("dimensium.pivot.custom")
        };
        if (ImGui.combo(I18n.format("dimensium.pivot"), selected, names)) mode = selected.get();
        if (mode == 2) ImGui.inputFloat3("XYZ", offset);
        for (int i = 0; i < 3; i++) {
            if (ImGui.button(I18n.format("dimensium.mirror.once", "XYZ".charAt(i)) + "##mirror" + i))
                return scale.times(
                        Vec3DInt.ONE.withAxis(DimensiumConfig.mapAxis(i), -1).toFloat());
        }
        var mirror = MirrorOrigin.current();
        if (mirror != null) mirror.controls();
        return scale;
    }
}

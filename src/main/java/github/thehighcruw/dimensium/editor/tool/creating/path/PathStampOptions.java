/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import java.util.Arrays;
import java.util.Random;

final class PathStampOptions {

    private final float[] angles = new float[3];
    private final float[] low = {0, 0, 0, 0, 0, 0, 1, 1, 1}, high = low.clone();
    private boolean random;
    private static final String[] LABELS = {"dimensium.path.rotate", "dimensium.path.position", "dimensium.path.scale"};

    PathStampOptions copy() {
        var copy = new PathStampOptions();
        copy.restore(this);
        return copy;
    }

    void restore(PathStampOptions saved) {
        System.arraycopy(saved.angles, 0, angles, 0, angles.length);
        System.arraycopy(saved.low, 0, low, 0, low.length);
        System.arraycopy(saved.high, 0, high, 0, high.length);
        random = saved.random;
    }

    String signature() {
        return Arrays.toString(angles) + random + Arrays.toString(low) + Arrays.toString(high);
    }

    private static Vec3DFloat vec(float[] values, int i) {
        return Vec3DFloat.from(values[i], values[i + 1], values[i + 2]);
    }

    @com.github.bsideup.jabel.Desugar
    record Transform(Mat3DFloat rotation, Vec3DFloat scale, Vec3DFloat shift) {}

    Transform sample(Mat3DFloat tangent, Vec3DInt shift, long seed) {
        float[] values = random ? low.clone() : new float[] {0, 0, 0, 0, 0, 0, 1, 1, 1};
        if (random) {
            var rng = new Random(seed);
            for (int i = 0; i < values.length; i++) values[i] += rng.nextFloat() * (high[i] - low[i]);
        }
        var a = vec(angles, 0).plus(vec(values, 0));
        var rot = tangent.mul(Mat3DFloat.fromEulerDeg(a.x(), a.y(), a.z()));
        return new Transform(rot, vec(values, 6), tangent.mul(shift.toFloat().plus(vec(values, 3))));
    }

    void render(PathToolState state) {
        for (int i = 0; i < 3; i++) slider(state, angles, i, "", -360, 360);
        if (ImGui.checkbox(I18n.format("dimensium.path.random"), random)) {
            state.remember();
            random = !random;
        }
        if (!random) return;
        for (int i = 0; i < 9; i++) {
            int min = i < 3 ? -360 : i < 6 ? DimensiumConfig.pathPositionMin : DimensiumConfig.pathScaleMin;
            int max = i < 3 ? 360 : i < 6 ? DimensiumConfig.pathPositionMax : DimensiumConfig.pathScaleMax;
            slider(state, low, i, " min", Math.min(min, max), Math.max(min, max));
            slider(state, high, i, " max", Math.min(min, max), Math.max(min, max));
        }
    }

    private static void slider(PathToolState state, float[] values, int i, String suffix, int min, int max) {
        int axis = DimensiumConfig.mapAxis(i % 3);
        int j = i / 3 * 3 + axis;
        float[] value = {values[j]};
        String label = I18n.format(LABELS[i / 3]) + " " + "XYZ".charAt(i % 3) + suffix;
        boolean changed = EditorSlider.sliderFloat(label, value, min, max, "%.2f");
        if (ImGui.isItemActivated()) state.remember();
        if (changed) values[j] = value[0];
    }
}

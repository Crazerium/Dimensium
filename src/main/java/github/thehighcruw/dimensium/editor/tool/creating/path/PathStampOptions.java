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

public final class PathStampOptions {

    private final float[] angles = new float[3];
    private final float[] low = {0, 0, 0, 0, 0, 0, 1, 1, 1}, high = low.clone();
    private final boolean[] random = new boolean[3];
    private boolean enabled = true;
    private boolean flipsEnabled = true;
    private final boolean[] flips = new boolean[3];

    private boolean hasFlips() {
        return flipsEnabled && (flips[0] || flips[1] || flips[2]);
    }

    public boolean enabled() {
        return enabled;
    }

    public void toggle() {
        enabled = !enabled;
    }

    public boolean hasVariation() {
        if (hasFlips()) return true;
        for (int i = 0; i < low.length; i++) {
            float neutral = i < 6 ? 0 : 1;
            if (random[i / 3] && (low[i] != neutral || high[i] != neutral)) return true;
        }
        return false;
    }

    private int radiusLimit = Integer.MAX_VALUE;
    private static final String[] LABELS = {"dimensium.path.rotate", "dimensium.path.position", "dimensium.path.scale"};

    public PathStampOptions copy() {
        var copy = new PathStampOptions();
        copy.restore(this);
        return copy;
    }

    public void restore(PathStampOptions saved) {
        enabled = saved.enabled;
        flipsEnabled = saved.flipsEnabled;
        System.arraycopy(saved.flips, 0, flips, 0, flips.length);
        radiusLimit = saved.radiusLimit;
        System.arraycopy(saved.angles, 0, angles, 0, angles.length);
        System.arraycopy(saved.low, 0, low, 0, low.length);
        System.arraycopy(saved.high, 0, high, 0, high.length);
        System.arraycopy(saved.random, 0, random, 0, 3);
    }

    /** Return the first changed transform group for a Stamp history label. */
    public String difference(PathStampOptions other) {
        if (enabled != other.enabled) return "dimensium.preview.settings";
        if (flipsEnabled != other.flipsEnabled || !Arrays.equals(flips, other.flips)) return "dimensium.stamp.flip";
        if (!Arrays.equals(angles, other.angles)) return "dimensium.preview.rotate";
        for (int i = 0; i < low.length; i++) {
            if (low[i] != other.low[i] || high[i] != other.high[i] || random[i / 3] != other.random[i / 3])
                return LABELS[i / 3];
        }
        return null;
    }

    String signature() {
        return enabled
                + Arrays.toString(flips)
                + flipsEnabled
                + Arrays.toString(angles)
                + Arrays.toString(random)
                + Arrays.toString(low)
                + Arrays.toString(high);
    }

    private static Vec3DFloat vec(float[] values, int i) {
        return Vec3DFloat.from(values[i], values[i + 1], values[i + 2]);
    }

    @com.github.bsideup.jabel.Desugar
    public record Transform(Mat3DFloat rotation, Vec3DFloat scale, Vec3DFloat shift) {}

    public Transform sample(Mat3DFloat tangent, Vec3DInt shift, long seed) {
        // Replaying the same point must reproduce every axis, even after toggling a different range.
        return sample(tangent, shift, new Random(seed));
    }

    private Transform sample(Mat3DFloat tangent, Vec3DInt shift, Random rng) {
        float[] values = {0, 0, 0, 0, 0, 0, 1, 1, 1};
        for (int i = 0; i < 9; i++) {
            float t = rng.nextFloat();
            if (!enabled || !random[i / 3]) continue;
            values[i] = low[i] + t * (high[i] - low[i]);
            if (i >= 3 && i < 6 && radiusLimit != Integer.MAX_VALUE)
                values[i] = Math.max(0, Math.min(radiusLimit, values[i]));
        }
        if (enabled && flipsEnabled) {
            for (int i = 0; i < 3; i++) {
                if (rng.nextBoolean() && flips[i]) values[6 + i] *= -1;
            }
        }
        var a = vec(angles, 0).plus(vec(values, 0));
        var rot = tangent.mul(Mat3DFloat.fromEulerDeg(a.x(), a.y(), a.z()));
        return new Transform(rot, vec(values, 6), tangent.mul(shift.toFloat().plus(vec(values, 3))));
    }

    Vec3DFloat baseAngles() {
        return vec(angles, 0);
    }

    void baseAngles(Vec3DFloat value) {
        angles[0] = value.x();
        angles[1] = value.y();
        angles[2] = value.z();
    }

    void render(PathToolState state) {
        for (int i = 0; i < 3; i++) slider(state, angles, i, "", -360, 360);
        if (ImGui.checkbox("##pathRandom", enabled)) {
            state.remember();
            toggle();
        }
        ImGui.sameLine();
        if (ImGui.collapsingHeader(I18n.format("dimensium.stamp.orientation")
                + (enabled && hasVariation() ? " [x]" : "") + "###pathOrientation")) {
            ImGui.beginDisabled(!enabled);
            if (ImGui.checkbox("##pathFlipEnabled", flipsEnabled)) {
                state.remember();
                flipsEnabled = !flipsEnabled;
            }
            ImGui.sameLine();
            if (ImGui.collapsingHeader(
                    I18n.format("dimensium.stamp.flip") + (hasFlips() ? " [x]" : "") + "###pathFlip")) {
                ImGui.beginDisabled(!flipsEnabled);
                for (int i = 0; i < 3; i++) {
                    int axis = DimensiumConfig.mapAxis(i);
                    if (ImGui.checkbox(
                            I18n.format("dimensium.stamp.random_" + "xyz".charAt(i) + "_flip"), flips[axis])) {
                        state.remember();
                        flips[axis] = !flips[axis];
                    }
                }
                ImGui.endDisabled();
            }
            renderRanges(state, Integer.MAX_VALUE);
            ImGui.endDisabled();
        }
    }

    public void limitOffsets(int radius) {
        radiusLimit = Math.max(0, Math.min(radius, DimensiumConfig.stampOffsetLimit));
        for (int i = 3; i < 6; i++) {
            low[i] = Math.max(0, Math.min(radiusLimit, low[i]));
            high[i] = Math.max(0, Math.min(radiusLimit, high[i]));
        }
    }

    public void renderRanges(PathToolState state, int radius) {
        if (state == null) limitOffsets(radius);
        else radiusLimit = Integer.MAX_VALUE;
        for (int group = 0; group < 3; group++) {
            ImGui.pushID(14000 + group);
            if (ImGui.checkbox("##enable", random[group])) {
                if (state != null) state.remember();
                random[group] = !random[group];
            }
            ImGui.sameLine();
            if (ImGui.collapsingHeader(I18n.format("dimensium.stamp.range" + group))) {
                ImGui.beginDisabled(!random[group]);
                int min = group == 0
                        ? -360
                        : group == 1
                                ? state == null ? 0 : DimensiumConfig.pathPositionMin
                                : DimensiumConfig.pathScaleMin;
                int max = group == 0
                        ? 360
                        : group == 1
                                ? state == null ? radiusLimit : DimensiumConfig.pathPositionMax
                                : DimensiumConfig.pathScaleMax;
                for (int i = group * 3; i < group * 3 + 3; i++) {
                    slider(state, low, i, " min", Math.min(min, max), Math.max(min, max));
                    slider(state, high, i, " max", Math.min(min, max), Math.max(min, max));
                }
                ImGui.endDisabled();
            }
            ImGui.popID();
        }
    }

    private static void slider(PathToolState state, float[] values, int i, String suffix, int min, int max) {
        int axis = DimensiumConfig.mapAxis(i % 3);
        int j = i / 3 * 3 + axis;
        float[] value = {values[j]};
        String label = I18n.format(LABELS[i / 3]) + " " + "XYZ".charAt(i % 3) + suffix;
        boolean changed = EditorSlider.sliderFloat(label, value, min, max, "%.2f");
        if (state != null && ImGui.isItemActivated()) state.remember();
        if (changed) values[j] = value[0];
    }
}

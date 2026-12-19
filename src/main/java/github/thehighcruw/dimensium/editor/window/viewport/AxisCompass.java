/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamUtils;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import imgui.ImDrawList;
import imgui.ImGui;

/** World axes projected onto the viewport, with positive ends labelled and negative ends hollow. */
final class AxisCompass {

    private static final String[] LABELS = {"X", "Y", "Z"};
    private static final Vec3DDouble[] AXES = {
        Vec3DDouble.from(1, 0, 0), Vec3DDouble.from(0, 1, 0), Vec3DDouble.from(0, 0, 1)
    };

    private AxisCompass() {}

    private static boolean visible() {
        if (ClipboardPlacementState.INSTANCE.active || SelectionState.INSTANCE.hasSelection()) return true;
        return switch (DimensiumEditorMode.INSTANCE.getSelectedTool()) {
            case SHATTER, DISTORT, MOVE, SHAPE, STAMP, PATH, MODIFY, RULER, SELECT, EXTRUDE, SLOPE -> true;
            default -> false;
        };
    }

    static void draw(ViewportState viewport) {
        if (!visible()) return;
        float unit = ImGui.getFontSize();
        float radius = 2.45f * unit;
        if (viewport.contentH < 3 * radius || viewport.contentW < 3 * radius) return;
        float cx = viewport.contentX + viewport.contentW - radius - 0.6f * unit;
        float cy = viewport.contentY + radius + 0.6f * unit;
        Vec3DDouble[] basis =
                FreecamUtils.cameraBasis(viewport.cameraEntity.rotationYaw, viewport.cameraEntity.rotationPitch);
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addCircleFilled(cx, cy, radius, ImGui.colorConvertFloat4ToU32(0.04f, 0.06f, 0.10f, 0.74f));
        float length = unit * 1.7f;
        float horizontal = ViewState.INSTANCE.flipCanvas ? length : -length;
        for (int pass = 0; pass < 2; pass++) {
            for (int axis = 0; axis < 3; axis++) {
                Vec3DDouble dir = AXES[axis];
                float dx = (float) basis[1].dot(dir) * horizontal;
                float dy = -(float) basis[2].dot(dir) * length;
                int color =
                        switch (axis) {
                            case 0 -> ImGui.colorConvertFloat4ToU32(1f, 0.37f, 0.4f, 1f);
                            case 1 -> ImGui.colorConvertFloat4ToU32(0.45f, 0.95f, 0.42f, 1f);
                            default -> ImGui.colorConvertFloat4ToU32(0.35f, 0.7f, 1f, 1f);
                        };
                if (pass == 0) {
                    draw.addLine(cx - dx, cy - dy, cx + dx, cy + dy, color, 1.8f);
                    draw.addCircle(cx - dx, cy - dy, 0.18f * unit, color, 12, 1.6f);
                } else {
                    draw.addCircleFilled(cx + dx, cy + dy, 0.57f * unit, color);
                    draw.addText(
                            cx + dx - ImGui.calcTextSizeX(LABELS[DimensiumConfig.mapAxis(axis)]) / 2,
                            cy + dy - unit / 2,
                            ImGui.colorConvertFloat4ToU32(0.02f, 0.03f, 0.06f, 1f),
                            LABELS[DimensiumConfig.mapAxis(axis)]);
                }
            }
        }
    }
}

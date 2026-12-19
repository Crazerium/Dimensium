/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState.Mode;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import imgui.type.ImInt;
import java.util.List;

@SideOnly(Side.CLIENT)
public class RulerSection implements ToolSection {

    private final RulerToolState state;
    private final ImInt modeIdx = new ImInt();
    private final Mode[] modes = Mode.values();
    private final String[] modeLabels;
    private final String sectionLabel;
    private final String modeComboLabel;
    private final String clearButtonLabel;
    private final String distanceLabel;
    private final String hintLabel;

    public RulerSection(RulerToolState state) {
        this.state = state;
        this.modeLabels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) modeLabels[i] = I18n.format(modes[i].label);
        this.sectionLabel = I18n.format("dimensium.ui.section.ruler");
        this.modeComboLabel = I18n.format("dimensium.ui.ruler.mode") + "##ruler_mode";
        this.clearButtonLabel = I18n.format("dimensium.ui.ruler.clear_points") + "##ruler_clear";
        this.distanceLabel = I18n.format("dimensium.ui.ruler.distance");
        this.hintLabel = I18n.format("dimensium.ui.ruler.hint");
    }

    @Override
    public void render() {
        ImGui.separator();
        ImGui.text(sectionLabel);

        modeIdx.set(state.mode.ordinal());
        if (ImGui.combo(modeComboLabel, modeIdx, modeLabels)) {
            state.mode = modes[modeIdx.get()];
        }

        ImGui.textWrapped(hintLabel);
        List<Vec3DInt> pts = state.points;
        if (!pts.isEmpty()) {
            if (ImGui.button(I18n.format("dimensium.ui.ruler.undo"))) state.removeLast();
            if (ImGui.button(clearButtonLabel)) pts.clear();
            if (pts.size() >= 2) {
                ImGui.text(distanceLabel + "  " + String.format("%.2f", RulerToolState.distance(pts)));
                Vec3DDouble abs =
                        pts.get(pts.size() - 1).minus(pts.get(0)).toDouble().abs();
                ImGui.textDisabled("(" + (int) abs.x() + ", " + (int) abs.y() + ", " + (int) abs.z() + ")");
                if (ImGui.button(I18n.format("dimensium.ui.ruler.pin"))) state.pin();
            }
        }
        if (!state.pinned.isEmpty()) {
            ImGui.separator();
            for (int i = 0; i < state.pinned.size(); i++) {
                ImGui.text("#" + (i + 1) + "   " + String.format("%.2f", RulerToolState.distance(state.pinned.get(i))));
                ImGui.sameLine();
                if (ImGui.smallButton("x##unpin_" + i)) {
                    state.pinned.remove(i);
                    break;
                }
            }
            if (ImGui.button(I18n.format("dimensium.ui.ruler.remove_all"))) state.pinned.clear();
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import imgui.ImGui;
import imgui.type.ImBoolean;

@SideOnly(Side.CLIENT)
public class LassoSelectSection implements ToolSection {

    private final LassoSelectToolState state;
    private final int[] depth = new int[1];
    private final ImBoolean nonSolid = new ImBoolean();

    public LassoSelectSection(LassoSelectToolState state) {
        this.state = state;
    }

    @Override
    public void render() {
        ImGui.separator();
        ImGui.text(I18n.format("dimensium.ui.section.lasso"));

        if (ImGui.checkbox(I18n.format("dimensium.lasso.convex"), state.convex)) {
            state.cancel();
            state.convex = !state.convex;
        }
        if (state.convex) {
            ImGui.textWrapped(I18n.format("dimensium.lasso.vertices"));
            if (!state.hull.ready()) ImGui.textWrapped(I18n.format("dimensium.lasso.limit"));
            int i = 0;
            for (var p : state.hull.points) {
                if (ImGui.selectable(++i + "  " + p.x() + ", " + p.y() + ", " + p.z(), state.hull.editing == i - 1)) {
                    state.hull.editing = state.hull.editing == i - 1 ? -1 : i - 1;
                }
            }
        } else {
            ImBoolean poly = new ImBoolean(state.polygon);
            if (ImGui.checkbox(I18n.format("dimensium.lasso.polygon"), poly)) {
                state.cancel();
                state.polygon = poly.get();
            }
            if (!state.polygon) {
                if (ImGui.checkbox(I18n.format("dimensium.lasso.manual"), state.manualFreehand))
                    state.manualFreehand = !state.manualFreehand;
                if (state.waitForEnter()) ImGui.textWrapped(I18n.format("dimensium.lasso.manual_hint"));
            }
            if (state.polygon) {
                ImBoolean closed = new ImBoolean(state.closed);
                if (ImGui.checkbox(I18n.format("dimensium.lasso.closed"), closed)) state.closed = closed.get();
                ImGui.textWrapped(I18n.format("dimensium.lasso.hint"));
            }
            depth[0] = state.lassoDepth;
            if (EditorSlider.sliderInt(I18n.format("dimensium.ui.lasso.depth") + "##lasso_depth", depth, 1, 64)) {
                state.lassoDepth = depth[0];
            }
        }
        nonSolid.set(state.lassoIncludeNonSolid);
        if (ImGui.checkbox(I18n.format("dimensium.ui.lasso.non_solid") + "##lasso_nonsolid", nonSolid)) {
            state.lassoIncludeNonSolid = nonSolid.get();
        }
    }
}

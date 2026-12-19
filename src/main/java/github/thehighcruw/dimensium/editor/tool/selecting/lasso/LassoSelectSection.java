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

        ImBoolean poly = new ImBoolean(state.polygon);
        if (ImGui.checkbox(I18n.format("dimensium.lasso.polygon"), poly)) {
            state.cancel();
            state.polygon = poly.get();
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

        nonSolid.set(state.lassoIncludeNonSolid);
        if (ImGui.checkbox(I18n.format("dimensium.ui.lasso.non_solid") + "##lasso_nonsolid", nonSolid)) {
            state.lassoIncludeNonSolid = nonSolid.get();
        }
    }
}

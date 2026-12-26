/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.box;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOpSection;
import imgui.ImGui;

@SideOnly(Side.CLIENT)
public class BoxSelectSection implements ToolSection {

    private final BoxSelectToolState state;
    private final BooleanOpSection booleanOpSection = new BooleanOpSection();

    public BoxSelectSection(BoxSelectToolState state) {
        this.state = state;
    }

    public static void drawReleaseOptions() {
        if (ImGui.checkbox(I18n.format("dimensium.settings.general.autoConfirmBox"), DimensiumConfig.autoConfirmBox)) {
            DimensiumConfig.autoConfirmBox = !DimensiumConfig.autoConfirmBox;
            DimensiumConfig.save();
        }
        ImGui.beginDisabled(!DimensiumConfig.autoConfirmBox);
        if (ImGui.checkbox(
                I18n.format("dimensium.settings.general.editBoxOnRelease"), DimensiumConfig.editBoxOnRelease)) {
            DimensiumConfig.editBoxOnRelease = !DimensiumConfig.editBoxOnRelease;
            DimensiumConfig.save();
        }
        ImGui.endDisabled();
    }

    @Override
    public void render() {
        booleanOpSection.render(state);
        ImGui.beginDisabled(!DimensiumConfig.autoConfirmBox || !DimensiumConfig.editBoxOnRelease);
        if (ImGui.checkbox(I18n.format("dimensium.box.post"), DimensiumConfig.postTypeSelectionEditing)) {
            DimensiumConfig.postTypeSelectionEditing = !DimensiumConfig.postTypeSelectionEditing;
            DimensiumConfig.save();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.box.post_hint"));
        ImGui.endDisabled();
    }
}

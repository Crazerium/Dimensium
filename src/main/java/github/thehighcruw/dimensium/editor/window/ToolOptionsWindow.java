/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImBoolean;

@SideOnly(Side.CLIENT)
public class ToolOptionsWindow extends ToggleableWindow {

    private final ToolWindow toolWindow;

    public ToolOptionsWindow(ToolWindow toolWindow) {
        super(true);
        this.toolWindow = toolWindow;
    }

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowToolOptionsPanelOpen(value);
    }

    public void render(int sh) {
        if (!open) return;
        float menuH = MenuBar.INSTANCE.height();
        float scale = ImGuiManager.INSTANCE.getUIScale();
        float physW = ToolWindow.INITIAL_WIDTH * scale;
        ImGui.setNextWindowPos(0, menuH + 100 * scale, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(physW, sh - menuH - 100 * scale, ImGuiCond.FirstUseEver);

        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f * scale, 8f * scale);
        ImBoolean pOpen = new ImBoolean(true);
        ImGui.begin(I18n.format("dimensium.ui.panel.tool_options"), pOpen, DetachedPanel.OPTIONS.flags());
        if (DetachedPanel.OPTIONS.inMain()) captureBounds();
        if (!pOpen.get()) {
            setOpen(false);
            ImGui.end();
            ImGui.popStyleVar();
            return;
        }

        if (ClipboardPlacementState.INSTANCE.active) {
            ImGui.pushID("pasteTransform");
            ImGui.text(I18n.format("dimensium.ui.section.move"));
            ClipboardWindow.placementOptions(ClipboardPlacementState.INSTANCE);
            ImGui.popID();
        } else {
            Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
            if (BrushLimits.TOOLS.contains(tool)) {
                if (ImGui.checkbox(
                        I18n.format("dimensium.settings.general.limitBrushToSelection"), BrushLimits.restricted())) {
                    if (!DimensiumConfig.limitBrushToSelection) {
                        String disabled = "";
                        for (Tool t : BrushLimits.TOOLS) if (t != tool) disabled = BrushLimits.toggle(disabled, t);
                        DimensiumConfig.unrestrictedBrushes = disabled;
                        DimensiumConfig.limitBrushToSelection = true;
                    } else
                        DimensiumConfig.unrestrictedBrushes =
                                BrushLimits.toggle(DimensiumConfig.unrestrictedBrushes, tool);
                    DimensiumConfig.save();
                }
            }
            ToolSection section = toolWindow.sectionMap.get(tool);
            if (section != null) {
                section.render();
            }
        }

        ImGui.end();
        ImGui.popStyleVar();
    }
}

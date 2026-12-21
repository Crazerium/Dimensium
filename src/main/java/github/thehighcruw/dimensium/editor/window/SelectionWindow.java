/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;

@SideOnly(Side.CLIENT)
public class SelectionWindow extends ToggleableWindow {

    public static final SelectionWindow INSTANCE = new SelectionWindow();

    private static final String WINDOW_ID = "###selection_window";

    private SelectionWindow() {}

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowSelectionOpen(value);
    }

    public void open() {
        setOpen(true);
    }

    public void renderImGui() {
        if (!open) return;

        ImBoolean pOpen = new ImBoolean(true);
        boolean visible =
                ImGui.begin(I18n.format("dimensium.ui.window.selection") + WINDOW_ID, pOpen, ImGuiWindowFlags.None);
        captureBounds();

        if (visible && pOpen.get()) {
            SelectionState sel = SelectionState.INSTANCE;
            boolean hasSel = sel.hasSelection();
            float w = ImGui.getContentRegionAvailX();

            if (!sel.pendingPos1 && !hasSel) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
            } else {
                if (sel.pendingPos1) {
                    ImGui.text(String.format(
                            "P1  %d, %d, %d", sel.pendingPos.x(), sel.pendingPos.y(), sel.pendingPos.z()));
                }
                if (hasSel) {
                    ImGui.text(String.format("Blocks  %d", sel.size()));
                    ImGui.text(String.format("Size  %d × %d × %d", sel.width(), sel.height(), sel.depth()));
                    var view = ViewState.INSTANCE;
                    if (ImGui.checkbox(I18n.format("dimensium.select.outline"), view.outlineOnly))
                        view.outlineOnly = !view.outlineOnly;
                    if (ImGui.checkbox(I18n.format("dimensium.select.hidden"), !view.showSelection))
                        view.showSelection = !view.showSelection;
                    SettingsModal.INSTANCE.bindingHint(SidebarAction.SHOW_SELECTION.label);
                }
            }

            ImGui.separator();

            ImGui.beginDisabled(!hasSel && !sel.boxConfirmed && !sel.pendingPos1);
            if (ImGui.button(I18n.format("dimensium.settings.keybind.focus"), w, 0)) CameraTarget.focus();
            ImGui.endDisabled();
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.focus");
            SidebarAction.CLEAR.button(w);
            ImGui.beginDisabled(!hasSel);

            ImGui.separator();

            SidebarAction.MOVE.button(w);
            SidebarAction.FILTER.button(w);

            ImGui.separator();

            if (StackPlacement.INSTANCE.active() && StackPlacement.INSTANCE.expanding()) {
                OperationsWindow.drawPlacement(StackPlacement.INSTANCE, w);
            } else SidebarAction.EXTEND.button(w);
            if (!SettingsModal.INSTANCE.compactSelection()) {
                SidebarAction.EXPAND.button(w);
                SidebarAction.SHRINK.button(w);
            }

            ImGui.separator();

            SidebarAction.DISTORT.button(w);
            SidebarAction.SMOOTH.button(w);

            ImGui.separator();

            SidebarAction.BOUNDS.button(w);
            SidebarAction.HULL.button(w);

            ImGui.endDisabled();
        }

        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }
}

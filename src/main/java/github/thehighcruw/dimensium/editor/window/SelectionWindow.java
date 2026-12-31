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
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectSection;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.type.ImBoolean;

@SideOnly(Side.CLIENT)
public class SelectionWindow extends ToggleableWindow {

    private java.util.Set<Long> savedZone;

    public void clearSavedZone() {
        savedZone = null;
    }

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
        boolean visible = ImGui.begin(
                I18n.format("dimensium.ui.window.selection") + WINDOW_ID, pOpen, DetachedPanel.SELECTION.flags());
        if (DetachedPanel.SELECTION.inMain()) captureBounds();

        if (visible && pOpen.get()) {
            SelectionState sel = SelectionState.INSTANCE;
            if (ImGui.checkbox(I18n.format("dimensium.select.measurements"), DimensiumConfig.showMeasurements)) {
                DimensiumConfig.showMeasurements = !DimensiumConfig.showMeasurements;
                DimensiumConfig.save();
            }
            boolean hasSel = sel.hasSelection();
            var paste = ClipboardPlacementState.INSTANCE;
            float w = ImGui.getContentRegionAvailX();

            if (!sel.pendingPos1 && !hasSel && !paste.active) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
            } else {
                if (sel.pendingPos1) {
                    ImGui.text(String.format(
                            "P1  %d, %d, %d", sel.pendingPos.x(), sel.pendingPos.y(), sel.pendingPos.z()));
                }
                if (hasSel) {
                    ImGui.text(String.format("Blocks  %d", sel.size()));
                    ImGui.text(String.format("Size  %d × %d × %d", sel.width(), sel.height(), sel.depth()));
                }
                if (paste.active) {
                    if (ImGui.checkbox(I18n.format("dimensium.select.outline"), paste.outlineOnly))
                        paste.outlineOnly = !paste.outlineOnly;
                    if (ImGui.checkbox(I18n.format("dimensium.select.hidden"), !paste.showPreview))
                        paste.showPreview = !paste.showPreview;
                } else if (hasSel) {
                    var view = ViewState.INSTANCE;
                    if (ImGui.checkbox(I18n.format("dimensium.select.outline"), view.outlineOnly))
                        view.outlineOnly = !view.outlineOnly;
                    if (ImGui.checkbox(I18n.format("dimensium.select.hidden"), !view.showSelection))
                        view.showSelection = !view.showSelection;
                    if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.select.hidden_hint"));
                    SettingsModal.INSTANCE.bindingHint(SidebarAction.SHOW_SELECTION.label);
                    BoxSelectSection.drawReleaseOptions();
                }
            }

            ImGui.separator();

            ImGui.beginDisabled(paste.active);
            ImGui.beginDisabled(!hasSel && !sel.boxConfirmed && !sel.pendingPos1);
            if (ImGui.button(I18n.format("dimensium.settings.keybind.focus"), w, 0)) CameraTarget.focus();
            ImGui.endDisabled();
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.focus");
            SidebarAction.CLEAR.button(w);
            ImGui.beginDisabled(!hasSel);
            if (ImGui.button(I18n.format("dimensium.select.copy_zone"), w, 0))
                savedZone = new java.util.HashSet<>(sel.getSelectedBlocks());
            ImGui.endDisabled();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.select.copy_zone_hint"));
            ImGui.beginDisabled(savedZone == null
                    || paste.active
                    || MoveToolState.INSTANCE.active
                    || StackPlacement.INSTANCE.active());
            if (ImGui.button(I18n.format("dimensium.select.paste_zone"), w, 0)) {
                sel.pendingPos1 = false;
                sel.boxConfirmed = false;
                sel.applyOp(savedZone, BooleanOp.REPLACE);
                MoveSelectionState.INSTANCE.activate(sel);
            }
            ImGui.endDisabled();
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
            ImGui.endDisabled();
        }

        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }
}

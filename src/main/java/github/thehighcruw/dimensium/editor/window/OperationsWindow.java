/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.history.SelectionExport;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.ImageImportPopup;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.popup.SignPopup;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.type.ImBoolean;

@SideOnly(Side.CLIENT)
public class OperationsWindow extends ToggleableWindow {

    public static final OperationsWindow INSTANCE = new OperationsWindow();

    private static final String WINDOW_ID = "###operations_window";

    private OperationsWindow() {}

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowOperationsOpen(value);
    }

    public void open() {
        setOpen(true);
    }

    static void drawPlacement(StackPlacement stack, float w) {
        ImGui.textWrapped(I18n.format(stack.expanding() ? "dimensium.select.extend_hint" : "dimensium.stack.hint"));
        ImGui.text(I18n.format(
                stack.expanding() ? "dimensium.select.extend_amount" : "dimensium.stack.copies", stack.count()));
        if (stack.typing()) ImGui.text(stack.input() + " _");
        if (!stack.expanding()) {
            if (!DimensiumConfig.stackSingleLayer
                    && ImGui.checkbox(I18n.format("dimensium.stack.line"), stack.vector() != null))
                stack.customLine(stack.vector() == null);
            if (stack.vector() != null) {
                if (ImGui.checkbox(I18n.format("dimensium.stack.rotate_copies"), stack.rotateCopies()))
                    stack.rotateCopies(!stack.rotateCopies());
                ImGui.textWrapped(I18n.format("dimensium.stack.vector"));
                if (stack.hasSelectionAxes()) {
                    ImGui.text(I18n.format("dimensium.stack.localAxes"));
                    for (int i = 0; i < 3; i++) {
                        ImGui.sameLine();
                        if (ImGui.smallButton("XYZ".substring(i, i + 1) + "##localStep"))
                            stack.alongAxis(DimensiumConfig.mapAxis(i));
                    }
                }
                for (int i = 0; i < 3; i++) {
                    int axis = DimensiumConfig.mapAxis(i);
                    var value = new imgui.type.ImInt(stack.vector().get(axis));
                    if (ImGui.inputInt("XYZ".substring(i, i + 1) + "##step", value)) stack.lineStep(axis, value.get());
                }
                var n = new imgui.type.ImInt(stack.lineCount());
                if (ImGui.inputInt(I18n.format("dimensium.stack.amount"), n)) stack.lineCount(n.get());
            } else {
                imgui.type.ImInt gap = new imgui.type.ImInt(stack.gap());
                if (ImGui.inputInt(I18n.format("dimensium.stack.gap"), gap)) stack.gap(gap.get());
            }
            if (ImGui.checkbox(I18n.format("dimensium.stack.air"), DimensiumConfig.stackIncludeAir)) {
                DimensiumConfig.stackIncludeAir = !DimensiumConfig.stackIncludeAir;
                DimensiumConfig.save();
                stack.refreshSource();
                if (!stack.active()) return;
            }
            ImGui.beginDisabled(stack.count() != 0 || stack.vector() != null);
            if (ImGui.checkbox(I18n.format("dimensium.stack.layer"), DimensiumConfig.stackSingleLayer)) {
                DimensiumConfig.stackSingleLayer = !DimensiumConfig.stackSingleLayer;
                DimensiumConfig.save();
                stack.restartLayer();
            }
            ImGui.endDisabled();
            if (ImGui.checkbox(I18n.format("dimensium.stack.keep"), DimensiumConfig.stackKeep)) {
                DimensiumConfig.stackKeep = !DimensiumConfig.stackKeep;
                DimensiumConfig.save();
            }
            if (ImGui.checkbox(I18n.format("dimensium.stack.undo"), DimensiumConfig.stackUndoResets)) {
                DimensiumConfig.stackUndoResets = !DimensiumConfig.stackUndoResets;
                DimensiumConfig.save();
            }
            ImBoolean preview = new ImBoolean(DimensiumConfig.liveStackPreview);
            if (ImGui.checkbox(I18n.format("dimensium.settings.general.liveStackPreview"), preview)) {
                DimensiumConfig.liveStackPreview = preview.get();
                DimensiumConfig.save();
            }
            ImBoolean auto = new ImBoolean(DimensiumConfig.stackConfirmRelease);
            if (ImGui.checkbox(I18n.format("dimensium.settings.stackConfirmRelease"), auto)) {
                DimensiumConfig.stackConfirmRelease = auto.get();
                DimensiumConfig.save();
            }
            if (ImGui.checkbox(I18n.format("dimensium.stack.deselect"), DimensiumConfig.deselectAfterStack)) {
                DimensiumConfig.deselectAfterStack = !DimensiumConfig.deselectAfterStack;
                DimensiumConfig.save();
            }
            ImGui.beginDisabled(DimensiumConfig.deselectAfterStack);
            ImBoolean select = new ImBoolean(DimensiumConfig.selectOnStack && !DimensiumConfig.deselectAfterStack);
            if (ImGui.checkbox(I18n.format("dimensium.settings.general.selectOnStack"), select)) {
                DimensiumConfig.selectOnStack = select.get();
                DimensiumConfig.save();
            }
            ImGui.endDisabled();
        } else {
            if (ImGui.checkbox(
                    I18n.format("dimensium.settings.general.expandOnRelease"), DimensiumConfig.expandOnRelease)) {
                DimensiumConfig.expandOnRelease = !DimensiumConfig.expandOnRelease;
                DimensiumConfig.save();
            }
            if (ImGui.checkbox(I18n.format("dimensium.stack.keep_expand"), DimensiumConfig.keepExpanding)) {
                DimensiumConfig.keepExpanding = !DimensiumConfig.keepExpanding;
                DimensiumConfig.save();
            }
        }
        if (stack.error() != null) ImGui.textWrapped(I18n.format(stack.error(), DimensiumConfig.maxStackBlocks));
        ImGui.beginDisabled(stack.count() == 0 || !stack.validInput() || stack.error() != null);
        if (ImGui.button(I18n.format(stack.expanding() ? "dimensium.select.extend" : "dimensium.stack.place"), w, 0))
            stack.confirm();
        ImGui.endDisabled();
        if (ImGui.button(I18n.format("dimensium.preview.cancel"), w, 0)) stack.cancel();
    }

    public void renderImGui() {
        if (!open) return;

        ImBoolean pOpen = new ImBoolean(true);
        boolean visible = ImGui.begin(
                I18n.format("dimensium.ui.window.operations") + WINDOW_ID, pOpen, DetachedPanel.OPERATIONS.flags());
        if (DetachedPanel.OPERATIONS.inMain()) captureBounds();

        if (visible && pOpen.get()) {
            boolean hasSel = SelectionState.INSTANCE.hasSelection();
            float w = ImGui.getContentRegionAvailX();

            StackPlacement stack = StackPlacement.INSTANCE;
            if (stack.active()) {
                drawPlacement(stack, w);
            } else SidebarAction.STACK.button(w);
            ImGui.separator();

            if (!hasSel && !SelectionState.INSTANCE.boxConfirmed) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
                ImGui.separator();
            }

            ImGui.beginDisabled(!hasSel || stack.active());

            if (ImGui.button(SidebarAction.operator("dimensium.ui.op.delete"), w, 0)) {
                EditorActions.erase();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.forceErase.hint"));
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.erase");
            ImGui.separator();
            if (ImGui.button(SidebarAction.operator("dimensium.ui.op.fill"), w, 0)) EditorActions.fillActive();
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.fill");
            SidebarAction.FILL_DIALOG.button(w);
            SidebarAction.NEAREST.button(w);
            ImGui.separator();
            SidebarAction.REPLACE.button(w);
            SidebarAction.TYPE_REPLACE.button(w);

            ImGui.separator();

            SidebarAction.AUTOSHADE.button(w);

            ImGui.separator();

            SidebarAction.DRAIN.button(w);
            SidebarAction.GRAVITY.button(w);
            SidebarAction.UPDATES.button(w);

            ImGui.separator();

            SidebarAction.HOLLOW.button(w);
            SidebarAction.GAPS.button(w);

            ImGui.separator();

            SidebarAction.COLOUR.button(w);
            ImGui.endDisabled();
            ImGui.beginDisabled(stack.active()
                    || ClipboardPlacementState.INSTANCE.active
                    || MoveToolState.INSTANCE.active
                    || ShapePlacementState.INSTANCE.active);
            if (ImGui.button(I18n.format("dimensium.image.title"), w, 0)) ImageImportPopup.INSTANCE.open();
            if (ImGui.button(I18n.format("dimensium.model.title"), w, 0)) ImageImportPopup.INSTANCE.open(true);
            if (ImGui.button(I18n.format("dimensium.obj.title"), w, 0)) SelectionExport.start();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.obj.progressHint"));
            if (DimensiumConfig.enableMiEx) {
                if (ImGui.button(I18n.format("dimensium.miex.title"), w, 0)) SelectionExport.start(true);
                if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.obj.progressHint"));
            }
            if (ImGui.button(I18n.format("dimensium.sign.title"), w, 0)) SignPopup.INSTANCE.open();
            ImGui.endDisabled();
            ImGui.beginDisabled(!hasSel || stack.active());
            SidebarAction.ANALYZE.button(w);

            ImGui.endDisabled();
        }

        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }
}

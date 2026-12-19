/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;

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
            imgui.type.ImInt gap = new imgui.type.ImInt(stack.gap());
            if (ImGui.inputInt(I18n.format("dimensium.stack.gap"), gap)) stack.gap(gap.get());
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
            ImBoolean select = new ImBoolean(DimensiumConfig.selectOnStack);
            if (ImGui.checkbox(I18n.format("dimensium.settings.general.selectOnStack"), select)) {
                DimensiumConfig.selectOnStack = select.get();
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
        boolean visible =
                ImGui.begin(I18n.format("dimensium.ui.window.operations") + WINDOW_ID, pOpen, ImGuiWindowFlags.None);
        captureBounds();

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

            if (ImGui.button(I18n.format("dimensium.ui.op.delete"), w, 0)) {
                SelectionState _sel = SelectionState.INSTANCE;
                EditorActions.erase();
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.erase");
            if (ImGui.button(I18n.format("dimensium.ui.op.fill"), w, 0)) {
                SelectionState _sel = SelectionState.INSTANCE;
                SelectedBlockState sbs = SelectedBlockState.INSTANCE;
                int bid = Block.getIdFromBlock(sbs.getPaintBlock());
                int meta = sbs.getPaintMeta();
                List<int[]> ops = new ArrayList<>(_sel.size());
                for (long key : _sel.getSelectedBlocks()) {
                    Vec3DInt cv = SelectionState.unpack(key);
                    ops.add(cv.toBlockOp(bid, meta));
                }
                BlockSender.sendChunked(ops, I18n.format("dimensium.action.fill"));
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.fill");

            ImGui.separator();

            SidebarAction.FILL_DIALOG.button(w);
            SidebarAction.NEAREST.button(w);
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
            SidebarAction.ANALYZE.button(w);

            ImGui.endDisabled();
        }

        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }
}

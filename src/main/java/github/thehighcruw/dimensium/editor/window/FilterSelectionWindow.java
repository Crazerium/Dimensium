/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

@SideOnly(Side.CLIENT)
public class FilterSelectionWindow extends ToggleableWindow {

    public static final FilterSelectionWindow INSTANCE = new FilterSelectionWindow();

    private boolean keepMatching = true;
    private boolean exactMeta = false;
    private final Set<Integer> selectedIndices = new HashSet<>();
    private final List<ItemStack> selectionBlocks = new ArrayList<>();

    private static final String WINDOW_ID = "###filter_selection_window";
    private static final int COLS = 18;
    private static final int MAX_ROWS = 4;

    private FilterSelectionWindow() {}

    public void open() {
        selectionBlocks.clear();
        selectedIndices.clear();
        scanSelectionBlocks();
        open = true;
    }

    private void scanSelectionBlocks() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        if (world == null) return;
        Set<String> seen = new HashSet<>();
        for (long key : sel.getSelectedBlocks()) {
            SelectionState.BlockInfo info = SelectionState.unpackBlock(key);
            if (info == null) continue;

            String uid = Item.getIdFromItem(info.item()) + ":" + info.meta();
            if (!seen.contains(uid)) {
                seen.add(uid);
                selectionBlocks.add(new ItemStack(info.item(), 1, info.meta()));
                if (selectionBlocks.size() >= COLS * MAX_ROWS) break;
            }
        }
    }

    public void close() {
        open = false;
    }

    public void renderImGui() {
        if (!open) return;

        float scale = ImGuiManager.INSTANCE.getUIScale();
        float cellSize = 20f * scale;
        float cellPad = 4f * scale;
        float gridW = COLS * (cellSize + cellPad);
        float w = gridW + ImGui.getStyle().getWindowPaddingX() * 2f;

        float vpW = ImGui.getIO().getDisplaySizeX(), vpH = ImGui.getIO().getDisplaySizeY();
        ImGui.setNextWindowPos((vpW - w) * 0.5f, vpH * 0.3f, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(w, 300f * scale, ImGuiCond.Appearing);

        ImBoolean pOpen = new ImBoolean(true);
        boolean visible = ImGui.begin(I18n.format("dimensium.select.filter.title") + WINDOW_ID, pOpen);
        captureBounds();

        if (visible) {
            boolean hasSel = SelectionState.INSTANCE.hasSelection();
            boolean canApply = !selectedIndices.isEmpty() && hasSel;

            float windowW = ImGui.getWindowWidth();
            float btnW = 70f * scale;
            float childH = Math.max(0f, ImGui.getContentRegionAvailY() - footerButtonHeight());
            ImGui.beginChild("##filter_body", 0f, childH);

            if (!hasSel) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
                ImGui.separator();
            }

            if (selectionBlocks.isEmpty()) {
                ImGui.textDisabled(I18n.format("dimensium.select.filter.no_block"));
            } else {
                for (int i = 0; i < selectionBlocks.size(); i++) {
                    ItemStack stack = selectionBlocks.get(i);
                    boolean selected = selectedIndices.contains(i);

                    if (DeferredItemRender.placeButton("##flt_blk_" + i, stack, cellSize, selected)) {
                        if (selected) selectedIndices.remove(i);
                        else selectedIndices.add(i);
                    }

                    if ((i + 1) % COLS != 0 && i < selectionBlocks.size() - 1) {
                        ImGui.sameLine(0f, cellPad);
                    }
                }
            }

            ImGui.spacing();

            if (ImGui.radioButton(I18n.format("dimensium.select.filter.keep") + "##flt_keep", keepMatching))
                keepMatching = true;
            ImGui.sameLine();
            if (ImGui.radioButton(I18n.format("dimensium.select.filter.remove") + "##flt_remove", !keepMatching))
                keepMatching = false;

            ImGui.spacing();
            ImBoolean cbExact = new ImBoolean(exactMeta);
            if (ImGui.checkbox(I18n.format("dimensium.select.filter.exact_meta") + "##flt_exact", cbExact))
                exactMeta = cbExact.get();

            ImGui.endChild();

            ImGui.separator();
            ImGui.setCursorPosX(windowW - ImGui.getStyle().getWindowPaddingX() - btnW);
            if (!canApply) ImGui.beginDisabled();
            if (ImGui.button(I18n.format("dimensium.select.apply") + "##flt_apply", btnW, 0)) {
                applyFilter();
            }
            if (!canApply) ImGui.endDisabled();
        }

        ImGui.end();
        if (!pOpen.get()) close();
    }

    boolean applyFilter() {
        if (selectedIndices.isEmpty()
                || selectionBlocks == null
                || selectedIndices.stream().anyMatch(i -> i < 0 || i >= selectionBlocks.size())) return false;
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.hasSelection()) {
            List<Block> targetBlocks = new ArrayList<>();
            List<Integer> targetMetas = new ArrayList<>();
            for (int idx : selectedIndices) {
                ItemStack stack = selectionBlocks.get(idx);
                Block block = Block.getBlockFromItem(stack.getItem());
                if (block != null) {
                    targetBlocks.add(block);
                    targetMetas.add(stack.getItemDamage());
                }
            }
            if (!targetBlocks.isEmpty()) {
                sel.applyOp(
                        SelectionTransforms.filterMultiple(
                                sel.getSelectedBlocks(),
                                Minecraft.getMinecraft().theWorld,
                                targetBlocks,
                                targetMetas,
                                keepMatching,
                                exactMeta),
                        BooleanOp.REPLACE);
            }
        }

        close();
        return true;
    }
}

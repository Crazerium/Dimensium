/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry.PaletteCategory;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.shared.InputHandler;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

final class PaletteItems {

    private final BitSet selected = new BitSet();
    private int anchor = -1, drag = -1;
    private double started;
    private PaletteCategory clipboard;
    private final Deque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    private interface Change {

        boolean apply(boolean forward);
    }

    void reset() {
        selected.clear();
        anchor = drag = -1;
    }

    void close() {
        reset();
        undo.clear();
        redo.clear();
        clipboard = null;
    }

    private void select(int i) {
        boolean ctrl = InputHandler.isCtrlDown();
        if (!ctrl) selected.clear();
        if (ImGui.getIO().getKeyShift() && anchor >= 0) selected.set(Math.min(anchor, i), Math.max(anchor, i) + 1);
        else {
            selected.flip(i);
            anchor = i;
        }
        drag = i;
        started = ImGui.getTime();
    }

    void grid(PaletteCategory cat, float size, int width) {
        int drop = -1;
        for (int i = 0; i < cat.blocks.size(); i++) {
            if (i % width != 0) ImGui.sameLine(0, 4);
            var stack = cat.blocks.get(i);
            if (DeferredItemRender.placeButton("##entry" + i, stack, size, selected.get(i))) select(i);
            if (ImGui.isItemHovered()) ImGui.setTooltip(stack.getDisplayName() + " (" + cat.weight(i) + ")");
            if (drag >= 0
                    && ImGui.getTime() - started >= DimensiumConfig.paletteDragMs / 1000d
                    && ImGui.isMouseHoveringRect(
                            ImGui.getItemRectMinX(),
                            ImGui.getItemRectMinY(),
                            ImGui.getItemRectMaxX(),
                            ImGui.getItemRectMaxY())) {
                drop = i;
                ImGui.getWindowDrawList()
                        .addRect(
                                ImGui.getItemRectMinX(),
                                ImGui.getItemRectMinY(),
                                ImGui.getItemRectMaxX(),
                                ImGui.getItemRectMaxY(),
                                0xff33bbff);
            }
        }
        if (ImGui.isMouseReleased(0) && drop >= 0 && drop != drag) move(cat, drop);
        if (!ImGui.isMouseDown(0)) drag = -1;
    }

    private void move(PaletteCategory cat, int target) {
        var updated = new PaletteCategory("");
        for (int i = 0; i < cat.blocks.size(); i++) {
            int src = i;
            if (i == target) src = drag;
            else if (i >= drag && i < target) src++;
            else if (i <= drag && i > target) src--;
            updated.add(cat.blocks.get(src), cat.weight(src));
        }
        replace(cat, updated);
        selected.set(target);
        anchor = target;
    }

    private PaletteCategory subset(PaletteCategory cat, boolean keep) {
        var result = new PaletteCategory("");
        for (int i = 0; i < cat.blocks.size(); i++)
            if (selected.get(i) == keep) result.add(cat.blocks.get(i), cat.weight(i));
        return result;
    }

    private void replace(PaletteCategory cat, PaletteCategory updated) {
        var before = new PaletteCategory("");
        before.replaceContents(cat);
        perform(forward -> {
            if (!PaletteRegistry.INSTANCE.getCategories().contains(cat)) return false;
            cat.replaceContents(forward ? updated : before);
            PaletteRegistry.INSTANCE.save();
            return true;
        });
    }

    private void perform(Change action) {
        if (!action.apply(true)) return;
        undo.push(action);
        if (undo.size() > 32) undo.removeLast();
        redo.clear();
        reset();
    }

    private void history(Deque<Change> from, Deque<Change> to) {
        if (!from.isEmpty() && from.peek().apply(from == redo)) {
            to.push(from.pop());
            reset();
        }
    }

    private static boolean fitsInventoryPacket(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return true;
        try {
            return net.minecraft.nbt.CompressedStreamTools.compress(stack.getTagCompound()).length <= 32000;
        } catch (java.io.IOException invalid) {
            return false;
        }
    }

    private void inventory(PaletteCategory cat) {
        var mc = Minecraft.getMinecraft();
        var player = mc.thePlayer;
        var list = selected.isEmpty() ? cat : subset(cat, true);
        int n = Math.min(36, list.blocks.size());
        ItemStack[] before = new ItemStack[n], after = new ItemStack[n];
        ItemStack[] previous = new ItemStack[n], supplied = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            before[i] = ItemStack.copyItemStack(player.inventory.mainInventory[i]);
            previous[i] = ItemStack.copyItemStack(PaletteTiles.fromInventory(player.inventory.mainInventory[i]));
            supplied[i] = list.blocks.get(i).copy();
            after[i] = supplied[i].copy();
            PaletteTiles.strip(after[i]);
            after[i].stackSize = 1;
            if (!fitsInventoryPacket(before[i]) || !fitsInventoryPacket(after[i])) {
                StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                return;
            }
        }
        perform(forward -> {
            if (player != mc.thePlayer
                    || !player.capabilities.isCreativeMode
                    || player.openContainer != player.inventoryContainer) return false;
            ItemStack[] expected = forward ? before : after, next = forward ? after : before;
            for (int i = 0; i < n; i++)
                if (!ItemStack.areItemStacksEqual(expected[i], player.inventory.mainInventory[i])) return false;
            for (int i = 0; i < n; i++) {
                ItemStack stack = ItemStack.copyItemStack(next[i]);
                PaletteTiles.link(stack, forward ? supplied[i] : previous[i]);
                player.inventory.setInventorySlotContents(i, stack);
                mc.playerController.sendSlotPacket(stack, i < 9 ? 36 + i : i);
            }
            return true;
        });
    }

    void actions(PaletteCategory cat) {
        boolean keys = !ImGui.getIO().getWantTextInput();
        boolean ctrl = keys && InputHandler.isCtrlDown();
        boolean shift = ImGui.getIO().getKeyShift();
        boolean empty = selected.isEmpty();
        ImGui.beginDisabled(empty);
        if (ImGui.smallButton(I18n.format("dimensium.library.copy"))
                || (!empty && ctrl && ImGui.isKeyPressed(ImGuiKey.C, false))) clipboard = subset(cat, true);
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.library.delete") + "##entries")
                || (!empty && keys && ImGui.isKeyPressed(ImGuiKey.Delete, false))) replace(cat, subset(cat, false));
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(clipboard == null);
        if (ImGui.smallButton(I18n.format("dimensium.library.paste"))
                || (clipboard != null && ctrl && ImGui.isKeyPressed(ImGuiKey.V, false))) {
            var updated = new PaletteCategory("");
            updated.replaceContents(cat);
            for (int i = 0; i < clipboard.blocks.size(); i++) updated.add(clipboard.blocks.get(i), clipboard.weight(i));
            replace(cat, updated);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!Minecraft.getMinecraft().thePlayer.capabilities.isCreativeMode || cat.blocks.isEmpty());
        if (ImGui.smallButton(I18n.format("dimensium.library.inventory"))) inventory(cat);
        ImGui.endDisabled();
        boolean z = ctrl && ImGui.isKeyPressed(ImGuiKey.Z, false);
        ImGui.beginDisabled(undo.isEmpty());
        if (ImGui.smallButton("Undo (" + undo.size() + ")") || (z && !shift)) history(undo, redo);
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(redo.isEmpty());
        if (ImGui.smallButton("Redo (" + redo.size() + ")")
                || (z && shift)
                || (ctrl && ImGui.isKeyPressed(ImGuiKey.Y, false))) history(redo, undo);
        ImGui.endDisabled();
    }
}

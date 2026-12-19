/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import imgui.ImGui;
import imgui.ImVec2;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

/**
 * Draws MC item icons via ImGui's draw list so they participate in
 * ImGui's z-ordering (including modal dimming) without any deferred GL pass.
 *
 * Each call to schedule / placeDummy / placeButton immediately submits an
 * addImage command to the active window's draw list. ItemIconCache supplies
 * the GL texture id, baking it on first access.
 *
 * UV coordinates are flipped (uv0Y=1, uv1Y=0) to correct for OpenGL FBO
 * row-0-at-bottom vs. ImGui UV-origin-at-top-left.
 */
@SideOnly(Side.CLIENT)
public final class DeferredItemRender {

    private DeferredItemRender() {}

    // Padding around the icon inside the button cell, in screen pixels.
    public static final float ITEM_PAD = 2f;
    private static final float BUTTON_CORNER_RADIUS = 3f;

    // Background colors in 0xAABBGGRR format.
    private static final int COL_BG_NORMAL = 0xCC1A2840; // dark navy, 80% alpha
    private static final int COL_BG_HOVERED = 0x50FF803D; // accent blue, 31% alpha
    private static final int COL_BG_SELECTED = 0x8CFF803D; // accent blue, 55% alpha
    private static final int COL_BG_SELECTED_HOVERED = 0xCCFF803D; // accent blue, 80% alpha

    /** Draw an item icon at the given ImGui screen-space position. */
    public static void schedule(ItemStack stack, float x, float y, float size) {
        if (stack == null) return;
        int texId = ItemIconCache.INSTANCE.getTexture(stack);
        if (texId == 0) return;
        ImGui.getWindowDrawList().addImage(texId, x, y, x + size, y + size, 0f, 1f, 1f, 0f);
    }

    public static void placeDummy(ItemStack stack, float size) {
        float renderSize = size * 2f;
        ImVec2 pos = new ImVec2();
        ImGui.getCursorScreenPos(pos);
        schedule(stack, pos.x, pos.y, renderSize);
        ImGui.dummy(renderSize, renderSize);
    }

    public static boolean placeButton(String id, ItemStack stack, float size) {
        return placeButton(id, stack, size, false);
    }

    public static boolean placeButton(String id, ItemStack stack, float size, boolean selected) {
        return placeButton(id, stack, size, selected, null, false);
    }

    /** Grouped picker cells share the icon renderer and expose their expand/collapse hint on hover. */
    public static boolean placeButton(
            String id, ItemStack stack, float size, boolean selected, String hint, boolean expanded) {
        float renderSize = size * 2f;
        float btnSize = renderSize + ITEM_PAD * 2f;
        ImVec2 pos = new ImVec2();
        ImGui.getCursorScreenPos(pos);
        ImGui.invisibleButton(id, btnSize, btnSize);
        boolean clicked = ImGui.isItemClicked();
        boolean hovered = ImGui.isItemHovered();

        int bg;
        if (selected && hovered) bg = COL_BG_SELECTED_HOVERED;
        else if (selected) bg = COL_BG_SELECTED;
        else if (hovered) bg = COL_BG_HOVERED;
        else if (hint != null) bg = expanded ? 0xFF76452C : 0xFF96562E;
        else bg = COL_BG_NORMAL;

        ImGui.getWindowDrawList()
                .addRectFilled(pos.x, pos.y, pos.x + btnSize, pos.y + btnSize, bg, BUTTON_CORNER_RADIUS);
        schedule(stack, pos.x + ITEM_PAD, pos.y + ITEM_PAD, renderSize);
        if (hint != null && !expanded) {
            ImGui.getWindowDrawList().addRect(pos.x, pos.y, pos.x + btnSize, pos.y + btnSize, 0xFFFFBB6C);
            ImGui.getWindowDrawList().addText(pos.x + btnSize - 14, pos.y - 4, 0xFFFFFFFF, "+");
        }

        if (hovered && stack != null) {
            String name = stack.getDisplayName();
            if (name != null && !name.isEmpty()) {
                ImGui.beginTooltip();
                ImGui.pushTextWrapPos(ImGui.getCursorPosX()
                        + Math.max(
                                1f,
                                Math.min(32 * ImGui.getFontSize(), ImGui.getIO().getDisplaySizeX() - 32)));
                ImGui.textUnformatted(name);
                Block block = Block.getBlockFromItem(stack.getItem());
                if (block != null && block != Blocks.air) {
                    ImGui.textDisabled(Block.blockRegistry.getNameForObject(block) + "   "
                            + Block.getIdFromBlock(block)
                            + ":"
                            + stack.getItemDamage());
                }
                if (hint != null) ImGui.textUnformatted(hint);
                ImGui.popTextWrapPos();
                ImGui.endTooltip();
            }
        }

        return clicked;
    }

    /** Like placeButton but for a raw GL texture (PNG icon). UV is 0,0→1,1, no FBO flip needed. */
    public static boolean placeIconButton(String id, int texId, float size, boolean selected) {
        float btnSize = size + ITEM_PAD * 2f;
        ImVec2 pos = new ImVec2();
        ImGui.getCursorScreenPos(pos);
        ImGui.invisibleButton(id, btnSize, btnSize);
        boolean clicked = ImGui.isItemClicked();
        boolean hovered = ImGui.isItemHovered();

        int bg;
        if (selected && hovered) bg = COL_BG_SELECTED_HOVERED;
        else if (selected) bg = COL_BG_SELECTED;
        else if (hovered) bg = COL_BG_HOVERED;
        else bg = COL_BG_NORMAL;

        ImGui.getWindowDrawList()
                .addRectFilled(pos.x, pos.y, pos.x + btnSize, pos.y + btnSize, bg, BUTTON_CORNER_RADIUS);
        if (texId != 0) {
            float ix = pos.x + ITEM_PAD;
            float iy = pos.y + ITEM_PAD;
            ImGui.getWindowDrawList().addImage(texId, ix, iy, ix + size, iy + size, 0f, 0f, 1f, 1f);
        }

        return clicked;
    }
}

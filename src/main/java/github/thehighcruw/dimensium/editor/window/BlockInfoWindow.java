/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class BlockInfoWindow extends ToggleableWindow {

    public static final BlockInfoWindow INSTANCE = new BlockInfoWindow();

    private static final String WINDOW_ID = "###block_info_window";
    private static final int FLAGS =
            ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse;

    private BlockInfoWindow() {}

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowBlockInfoOpen(value);
    }

    public void renderImGui() {
        if (!open) return;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) return;

        MovingObjectPosition mop = RenderUtils.raycastAtCursor();

        float scale = ImGuiManager.INSTANCE.getUIScale();
        ImGui.setNextWindowSizeConstraints(180 * scale, 0, 400 * scale, Float.MAX_VALUE);
        ImGui.setNextWindowPos(10 * scale, 30 * scale, ImGuiCond.FirstUseEver);

        ImBoolean openRef = new ImBoolean(true);
        ImGui.begin(I18n.format("dimensium.block_info.title") + WINDOW_ID, openRef, FLAGS);
        captureBounds();

        if (!openRef.get()) {
            ImGui.end();
            setOpen(false);
            return;
        }

        ItemStack hoveredStack = WorldUtils.blockStackFromMop(mc.theWorld, mop);
        if (hoveredStack != null) {
            Block block = Block.getBlockFromItem(hoveredStack.getItem());
            int meta = hoveredStack.getItemDamage();
            String displayName;
            try {
                displayName = hoveredStack.getDisplayName();
            } catch (Exception e) {
                displayName = block.getLocalizedName();
            }
            ImGui.text(displayName);

            String unloc = block.getUnlocalizedName();
            if (unloc != null) {
                float dim = 0.55f;
                ImGui.pushStyleColor(ImGuiCol.Text, dim, dim, dim, 1f);
                ImGui.text(unloc);
                ImGui.popStyleColor();
            }

            ImGui.separator();

            if (meta != 0) {
                ImGui.text(I18n.format("dimensium.block_info.meta") + " " + meta);
            }

            Vec3DInt mopPos = WorldUtils.mopToCoord(mop);
            ImGui.text(
                    I18n.format("dimensium.block_info.pos") + " " + mopPos.x() + ", " + mopPos.y() + ", " + mopPos.z());

            EntityLivingBase eye = mc.renderViewEntity;
            if (eye != null) {
                double dist = mopPos.toDouble()
                        .plus(0.5)
                        .minus(Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ))
                        .length();
                ImGui.text(I18n.format("dimensium.block_info.distance") + " " + String.format("%.1f", dist) + " m");
            }
        } else if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            float dim = 0.55f;
            ImGui.pushStyleColor(ImGuiCol.Text, dim, dim, dim, 1f);
            ImGui.text(I18n.format("dimensium.block_info.air"));
            ImGui.popStyleColor();
        } else {
            float dim = 0.55f;
            ImGui.pushStyleColor(ImGuiCol.Text, dim, dim, dim, 1f);
            ImGui.text(I18n.format("dimensium.block_info.no_target"));
            ImGui.popStyleColor();
        }

        ImGui.end();
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.type.ImBoolean;
import net.minecraft.client.Minecraft;

@SideOnly(Side.CLIENT)
public class MoveSection implements ToolSection {

    public MoveSection() {}

    @Override
    public void render() {
        ImGui.separator();
        ImGui.text(I18n.format("dimensium.ui.section.move"));
        if (!SelectionState.INSTANCE.hasSelection()) {
            ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
        } else {
            ImGui.textDisabled(I18n.format("dimensium.ui.move.hint"));
            MoveToolState move = MoveToolState.INSTANCE;
            if (ImGui.checkbox(I18n.format("dimensium.move.selectionOnly"), move.selectionOnly)) {
                move.cancel();
                move.selectionOnly = !move.selectionOnly;
                move.activate(SelectionState.INSTANCE, Minecraft.getMinecraft().theWorld);
            }
            if (!move.selectionOnly) {
                if (ImGui.button(I18n.format("dimensium.move.available")))
                    move.activateAvailable(SelectionState.INSTANCE);
                if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.move.available_hint"));
                if (move.skippedCount() > 0)
                    ImGui.textWrapped(I18n.format("dimensium.move.skipped", move.skippedCount()));
                if (move.failedVersion == SelectionState.INSTANCE.renderVersion) {
                    if (ImGui.button(I18n.format("dimensium.move.retry")))
                        move.activate(SelectionState.INSTANCE, Minecraft.getMinecraft().theWorld);
                    return;
                }
                if (ImGui.checkbox(I18n.format("dimensium.move.auto"), DimensiumConfig.moveAutoConfirm)) {
                    DimensiumConfig.moveAutoConfirm = !DimensiumConfig.moveAutoConfirm;
                    DimensiumConfig.save();
                }
                if (ImGui.checkbox(I18n.format("dimensium.move.keep"), DimensiumConfig.keepMoving)) {
                    DimensiumConfig.keepMoving = !DimensiumConfig.keepMoving;
                    DimensiumConfig.save();
                }
                if (ImGui.checkbox(I18n.format("dimensium.move.clear"), DimensiumConfig.clearAfterMove)) {
                    DimensiumConfig.clearAfterMove = !DimensiumConfig.clearAfterMove;
                    DimensiumConfig.save();
                }
            }
            var mirror = move.pivot.controls(move.scale);
            if (!mirror.equals(move.scale)) {
                move.resize(mirror);
                move.recordPose();
            }
            if (ImGui.checkbox(I18n.format("dimensium.move.world_scale"), move.worldScale)) {
                var before = move.pivotOffset();
                move.worldScale = !move.worldScale;
                move.delta = move.delta.plus(before.minus(move.pivotOffset()));
                move.recordPose();
                move.invalidateGhost();
            }
            if (ImGui.checkbox(I18n.format("dimensium.move.corners"), move.corners.enabled))
                move.corners.enabled = !move.corners.enabled;
            if (move.corners.enabled) {
                if (ImGui.checkbox(
                        I18n.format("dimensium.move.free_vertices"), move.corners.free || move.corners.deformed())) {
                    boolean off = move.corners.free || move.corners.deformed();
                    move.corners.free = !off;
                    if (off) move.corners.clear(move);
                    move.invalidateGhost();
                }
                if (move.corners.free || move.corners.deformed()) {
                    if (ImGui.checkbox(I18n.format("dimensium.move.edge_drag"), move.corners.edges)) {
                        move.corners.edges = !move.corners.edges;
                        move.invalidateGhost();
                    }
                    if (move.corners.deformed() && ImGui.smallButton(I18n.format("dimensium.move.reset_vertices")))
                        move.corners.clear(move);
                }
            }
            if (!move.selectionOnly && ImGui.checkbox(I18n.format("dimensium.move.hide"), move.hideSource)) {
                move.hideSource = !move.hideSource;
                move.updateMask();
                move.invalidateGhost();
            }
            ImBoolean axes = new ImBoolean(move.worldAxes);
            if (ImGui.checkbox(I18n.format("dimensium.preview.world_axes"), axes)) move.worldAxes = axes.get();
            ImBoolean rotate = new ImBoolean(move.worldRotation);
            if (ImGui.checkbox(I18n.format("dimensium.preview.world_rotation"), rotate))
                move.worldRotation = rotate.get();
            ImBoolean snap = new ImBoolean(move.snapToGround);
            if (ImGui.checkbox(I18n.format("dimensium.preview.snap_ground"), snap)) {
                move.snapToGround = snap.get();
                if (move.snapToGround) {
                    move.dropToGround(Minecraft.getMinecraft().theWorld);
                    move.recordPose();
                }
            }
        }
    }
}

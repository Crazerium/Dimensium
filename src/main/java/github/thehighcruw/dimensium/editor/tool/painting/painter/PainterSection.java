/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushSection;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.painting.MultiPaletteSection;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.ColourControls;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import imgui.ImGui;
import imgui.type.ImBoolean;
import net.minecraft.block.Block;

@SideOnly(Side.CLIENT)
public class PainterSection implements ToolSection {

    private final PainterToolState state;
    private final BrushSection brushSection;
    private final MultiPaletteSection palette = new MultiPaletteSection(PaletteState.INSTANCE);

    private final ImBoolean blend = new ImBoolean();
    private final ImBoolean maskSurface = new ImBoolean();
    private final ImBoolean typeReplace = new ImBoolean();

    public PainterSection(PainterToolState state, BrushState bs) {
        this.state = state;
        this.brushSection = new BrushSection(bs);
    }

    @Override
    public void render() {
        boolean ctrl = InputHandler.isCtrlDown();
        ImGui.beginDisabled(ctrl);
        if (ImGui.checkbox(I18n.format("dimensium.ui.sculpt.invert") + "##paint_inv", state.invert ^ ctrl))
            state.invert = !state.invert;
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))
            ImGui.setTooltip(I18n.format("dimensium.painter.restore"));
        int mode = state.rgb ? 2 : state.usePalette ? 1 : 0;
        String[] choices = {I18n.format("dimensium.painter.single"), I18n.format("dimensium.ui.painter.palette"), "RGB"
        };
        if (ImGui.beginCombo("##paintSource", choices[mode])) {
            for (int i = 0; i < choices.length; i++) {
                if (ImGui.selectable(choices[i], i == mode)) {
                    state.rgb = i == 2;
                    state.usePalette = i == 1;
                    if (state.rgb) {
                        state.blend = false;
                        state.painterTypeReplace = false;
                    }
                }
                if (i == 1 && ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.painter.weighted_hint"));
            }
            ImGui.endCombo();
        } else if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.painter.source"));
        if (state.rgb) {
            ColourControls.INSTANCE.controls();
            if (ImGui.checkbox(I18n.format("dimensium.blend.restrict"), state.restrictColor))
                state.restrictColor = !state.restrictColor;
        } else if (!state.usePalette && SelectedBlockState.INSTANCE.selectedBlock != null)
            DeferredItemRender.placeDummy(SelectedBlockState.INSTANCE.selectedBlock, 16);
        if (state.usePalette || state.rgb && state.restrictColor) {
            palette.render();
            if (PaletteState.INSTANCE.palette.isEmpty()) ImGui.textWrapped(I18n.format("dimensium.ui.painter.empty"));
        }
        brushSection.render(false);

        ImGui.separator();
        ImGui.text(I18n.format("dimensium.ui.section.options"));

        if (!state.rgb) {
            blend.set(state.blend);
            if (ImGui.checkbox(I18n.format("dimensium.ui.painter.blend"), blend)) state.blend = blend.get();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.blend.air"));
            if (state.blend) {
                if (ImGui.checkbox(I18n.format("dimensium.blend.single"), state.singleBlend))
                    state.singleBlend = !state.singleBlend;
                if (state.usePalette && !PaletteState.INSTANCE.palette.isEmpty()) {
                    ImBoolean restrict = new ImBoolean(state.restrictBlend);
                    if (ImGui.checkbox(I18n.format("dimensium.blend.restrict"), restrict))
                        state.restrictBlend = restrict.get();
                }
                ImBoolean local = new ImBoolean(state.blendNeighbours);
                if (ImGui.checkbox(I18n.format("dimensium.blend.neighbours"), local))
                    state.blendNeighbours = local.get();
                ImGui.textWrapped(I18n.format(
                        state.blendNeighbours ? "dimensium.ui.painter.blend_hint" : "dimensium.blend.gradient"));
            }
        }
        maskSurface.set(state.painterMaskSurface);
        if (ImGui.checkbox(I18n.format("dimensium.ui.painter.mask_surface") + "##paint_mask", maskSurface)) {
            state.painterMaskSurface = maskSurface.get();
        }

        if (state.rgb) return;
        Block paintBlock = SelectedBlockState.INSTANCE.getPaintBlock();
        int paintMeta = SelectedBlockState.INSTANCE.getPaintMeta();
        boolean canTypeReplace = state.usePalette
                ? BlockFamilyRegistry.allHaveFamily(PaletteState.INSTANCE.palette)
                : state.blend || BlockFamilyRegistry.hasFamily(Block.getIdFromBlock(paintBlock), paintMeta);
        if (canTypeReplace) {
            typeReplace.set(state.painterTypeReplace);
            if (ImGui.checkbox(I18n.format("dimensium.ui.paint.type_replace") + "##paint_type_replace", typeReplace)) {
                state.painterTypeReplace = typeReplace.get();
            }
        } else {
            state.painterTypeReplace = false;
        }
    }
}

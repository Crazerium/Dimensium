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
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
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
    private final ImBoolean usePalette = new ImBoolean();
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
        usePalette.set(state.usePalette);
        if (ImGui.checkbox(I18n.format("dimensium.ui.painter.palette"), usePalette))
            state.usePalette = usePalette.get();
        if (state.usePalette) {
            palette.render();
            if (PaletteState.INSTANCE.palette.isEmpty()) ImGui.textWrapped(I18n.format("dimensium.ui.painter.empty"));
        } else if (ImGui.button(I18n.format("dimensium.palette.browse"))) {
            PaletteBrowser.INSTANCE.openForPainter();
        }
        brushSection.render(false);

        ImGui.separator();
        ImGui.text(I18n.format("dimensium.ui.section.options"));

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
            if (ImGui.checkbox(I18n.format("dimensium.blend.neighbours"), local)) state.blendNeighbours = local.get();
            ImGui.textWrapped(I18n.format(
                    state.blendNeighbours ? "dimensium.ui.painter.blend_hint" : "dimensium.blend.gradient"));
        }
        maskSurface.set(state.painterMaskSurface);
        if (ImGui.checkbox(I18n.format("dimensium.ui.painter.mask_surface") + "##paint_mask", maskSurface)) {
            state.painterMaskSurface = maskSurface.get();
        }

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

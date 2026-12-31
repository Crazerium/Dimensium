/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.pipeline.PipelinePresets;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushSection;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.window.PipelineEditorWindow;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.PipelineLibraryPopup;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

@SideOnly(Side.CLIENT)
public class StampSection implements ToolSection {

    private final StampToolState state;
    private final BrushSection brushSection;
    private final float[] baseChance = new float[1];
    private final float[] minSpacing = new float[1];
    private final float[] entryChanBuf = new float[1];
    private final int[] entryOffY = new int[1];

    public StampSection(StampToolState state) {
        this.state = state;
        this.brushSection = new BrushSection(BrushState.INSTANCE);
        PipelinePresets.registerNodes();
    }

    @Override
    public void render() {
        var stamp = StampBrushInput.INSTANCE;
        if (!ImGui.isAnyItemActive()) stamp.rememberOptions();
        brushSection.render(false);

        ImGui.text(I18n.format("dimensium.ui.section.stamp.blueprints"));
        if (ImGui.checkbox(I18n.format("dimensium.stamp.partial"), state.allowPartial))
            state.allowPartial = !state.allowPartial;
        BlueprintBrowserPopup.stampOptions();
        ImGui.separator();

        int removeIdx = -1;
        for (int i = 0; i < state.blueprints.size(); i++) {
            StampEntry entry = state.blueprints.get(i);
            ImGui.pushID(i);

            BlueprintBrowserPopup.INSTANCE.miniature(entry.blueprint);
            ImGui.beginGroup();
            ImGui.textUnformatted(entry.displayName());
            ImGui.sameLine();
            if (ImGui.smallButton(I18n.format("dimensium.stamp.remove") + "##rm")) removeIdx = i;

            if (entry.isPipeline()) {
                ImGui.sameLine();
                if (ImGui.smallButton(I18n.format("dimensium.stamp.edit_pipeline") + "##ep")) {
                    PipelineEditorWindow.INSTANCE.open(entry.pipeline);
                }
            }

            entryChanBuf[0] = entry.chance;
            if (EditorSlider.sliderFloat(
                    I18n.format("dimensium.stamp.entry.chance") + "##ec",
                    entryChanBuf,
                    StampToolState.ENTRY_CHANCE_MIN,
                    StampToolState.ENTRY_CHANCE_MAX)) {
                entry.chance = entryChanBuf[0];
            }

            entryOffY[0] = entry.offsetY;
            if (EditorSlider.sliderInt(
                    I18n.format("dimensium.stamp.entry.offset_y") + "##ey",
                    entryOffY,
                    StampToolState.OFFSET_Y_MIN,
                    StampToolState.OFFSET_Y_MAX)) {
                entry.offsetY = entryOffY[0];
            }

            ImGui.endGroup();
            ImGui.popID();
            ImGui.spacing();
        }

        if (removeIdx >= 0) state.blueprints.remove(removeIdx);

        if (ImGui.button(I18n.format("dimensium.stamp.add_blueprint") + "##ab")) {
            BlueprintBrowserPopup.INSTANCE.openMany(
                    list -> list.forEach(bp -> state.blueprints.add(new StampEntry(bp))));
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.stamp.add_clipboard") + "##ac")) {
            addFromClipboard();
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.stamp.add_pipeline") + "##ap")) {
            PipelineLibraryPopup.INSTANCE.open(graph -> state.blueprints.add(new StampEntry(graph)));
        }

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.ui.section.stamp.options"));
        ImGui.separator();

        if (ImGui.checkbox(I18n.format("dimensium.stamp.scatter"), state.scatter)) state.scatter = !state.scatter;
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.stamp.scatter_hint"));
        ImGui.beginDisabled(!state.scatter);
        int[] radius = {BrushState.INSTANCE.brushRadius};
        if (EditorSlider.sliderInt(I18n.format("dimensium.stamp.radius"), radius, 1, 64))
            BrushState.INSTANCE.brushRadius = radius[0];
        ImGui.endDisabled();
        var seed = new imgui.type.ImInt((int) state.toolSeed);
        if (ImGui.inputInt("Seed##scatter", seed)) state.toolSeed = seed.get();
        if (ImGui.button(I18n.format("dimensium.stamp.reseed") + "##ts")) {
            state.toolSeed = ThreadLocalRandom.current().nextInt();
        }

        ImGui.beginDisabled(!state.scatter);
        baseChance[0] = state.baseChance;
        if (EditorSlider.sliderFloat(
                I18n.format("dimensium.stamp.base_chance") + "##bc",
                baseChance,
                StampToolState.BASE_CHANCE_MIN,
                StampToolState.BASE_CHANCE_MAX)) {
            state.baseChance = baseChance[0];
        }

        state.minSpacingPct = Math.min(state.minSpacingPct, radius[0]);
        minSpacing[0] = state.minSpacingPct;
        if (EditorSlider.sliderFloat(
                I18n.format("dimensium.stamp.min_spacing") + "##ms",
                minSpacing,
                StampToolState.MIN_SPACING_MIN,
                radius[0])) {
            state.minSpacingPct = minSpacing[0];
        }

        ImGui.spacing();

        ImGui.endDisabled();
        if (ImGui.checkbox("##stampRandom", state.options.enabled())) state.options.toggle();
        ImGui.sameLine();
        boolean flips = state.flipsEnabled && (state.randomXFlip || state.randomYFlip || state.randomZFlip);
        boolean active = state.options.enabled() && (flips || state.randomYaw || state.options.hasVariation());
        if (ImGui.collapsingHeader(
                I18n.format("dimensium.stamp.orientation") + (active ? " [x]" : "") + "###stampOrientation")) {
            ImGui.beginDisabled(!state.options.enabled());
            ImBoolean cbYaw = new ImBoolean(state.randomYaw);
            if (ImGui.checkbox(I18n.format("dimensium.stamp.random_yaw") + "##ry", cbYaw))
                state.randomYaw = cbYaw.get();

            if (ImGui.checkbox("##flipsEnabled", state.flipsEnabled)) state.flipsEnabled = !state.flipsEnabled;
            ImGui.sameLine();
            if (ImGui.collapsingHeader(I18n.format("dimensium.stamp.flip") + (flips ? " [x]" : "") + "###stampFlip")) {
                ImGui.beginDisabled(!state.flipsEnabled);
                ImBoolean cbFlipX = new ImBoolean(state.randomXFlip);
                if (ImGui.checkbox(I18n.format("dimensium.stamp.random_x_flip") + "##rx", cbFlipX))
                    state.randomXFlip = cbFlipX.get();

                ImBoolean cbFlipY = new ImBoolean(state.randomYFlip);
                if (ImGui.checkbox(I18n.format("dimensium.stamp.random_y_flip") + "##ryFlip", cbFlipY))
                    state.randomYFlip = cbFlipY.get();

                ImBoolean cbFlipZ = new ImBoolean(state.randomZFlip);
                if (ImGui.checkbox(I18n.format("dimensium.stamp.random_z_flip") + "##rz", cbFlipZ))
                    state.randomZFlip = cbFlipZ.get();
                ImGui.endDisabled();
            }
            state.options.renderRanges(null, radius[0]);
            ImGui.endDisabled();
        }
        ImBoolean cbKeep = new ImBoolean(state.keepExisting);
        if (ImGui.checkbox(I18n.format("dimensium.stamp.keep_existing") + "##ke", cbKeep))
            state.keepExisting = cbKeep.get();
        if (!ImGui.isAnyItemActive()) stamp.rememberOptions();
    }

    private void addFromClipboard() {
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.clipboard == null || sel.clipboard.isEmpty()) return;
        if (sel.tileCount > 0 && (sel.tileArchive == null || sel.tileArchive.length == 0)) {
            StatusBar.INSTANCE.showMessage(
                    sel.tileArchive == null ? "dimensium.stamp.pending" : "dimensium.work.tile_archive");
            return;
        }

        Blueprint bp = Blueprint.fromClipboard(
                I18n.format("dimensium.stamp.clipboard_name"), new ArrayList<>(), sel.clipboard, sel.clipDim, null);
        var entry = new StampEntry(bp);
        entry.usageName = sel.blueprintSource();
        state.blueprints.add(entry);
    }
}

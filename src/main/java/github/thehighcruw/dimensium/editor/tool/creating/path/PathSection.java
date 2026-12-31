/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState.CurveType;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState.PathFillMode;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState.PathInterp;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.SidebarAction;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

@SideOnly(Side.CLIENT)
public class PathSection implements ToolSection {

    private final PathToolState state;
    private final ImInt curveTypeIdx = new ImInt();
    private final ImInt interpIdx = new ImInt();
    private final ImInt fillModeIdx = new ImInt();
    private boolean radiusEditing;
    private final int[] radiusBuf = new int[1];
    private final float[] stampSpacingBuf = new float[1];

    public PathSection(PathToolState state) {
        this.state = state;
    }

    private boolean hasStairSlabSupport() {
        for (PathToolState.PathPoint point : state.points) {
            if (point.block != null) {
                int[] idMeta = BlockUtils.blockToIdMeta(point.block);
                if (idMeta != null && BlockFamilyRegistry.hasFamily(idMeta[0], idMeta[1])) return true;
            }
        }
        int[] activeIdMeta = BlockUtils.blockToIdMeta(SelectedBlockState.INSTANCE.selectedBlock);
        return activeIdMeta != null && BlockFamilyRegistry.hasFamily(activeIdMeta[0], activeIdMeta[1]);
    }

    @Override
    public void render() {
        ImGui.dummy(0f, 3f);
        ImGui.separator();
        ImGui.dummy(0f, 2f);
        ImGui.text(I18n.format("dimensium.ui.section.path"));

        CurveType[] curves = CurveType.values();
        String[] curveLabels = new String[curves.length];
        for (int i = 0; i < curves.length; i++) curveLabels[i] = I18n.format(curves[i].labelKey);
        curveTypeIdx.set(state.curveType.ordinal());
        if (ImGui.combo(I18n.format("dimensium.ui.path.curve_type") + "##path_curve", curveTypeIdx, curveLabels)) {
            state.curveType = curves[curveTypeIdx.get()];
        }

        ImBoolean looped = new ImBoolean(state.looped);
        if (ImGui.checkbox(I18n.format("dimensium.ui.path.looped") + "##path_loop", looped)) {
            state.looped = looped.get();
        }

        if (state.fillMode == PathFillMode.BLOCKS) {
            ImBoolean radius = new ImBoolean(state.sameRadius);
            if (ImGui.checkbox(I18n.format("dimensium.ui.path.same_radius"), radius)) state.linkRadii(radius.get());
            ImBoolean material = new ImBoolean(state.sameMaterial);
            if (ImGui.checkbox(I18n.format("dimensium.ui.path.same_material"), material))
                state.linkMaterials(material.get());
            if (ImGui.isItemHovered())
                ImGui.setTooltip(I18n.format(
                        "dimensium.path.link_hint",
                        SettingsModal.INSTANCE.shortcut("dimensium.settings.keybind.undo")));
            ImBoolean repeat = new ImBoolean(state.repeatMaterial);
            if (ImGui.checkbox(I18n.format("dimensium.path.repeat"), repeat)) state.repeatMaterial = repeat.get();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.path.repeat_hint"));
        }

        if (state.curveType == CurveType.CATENARY) {
            float[] catenarySlack = {state.catenarySlack};
            if (EditorSlider.sliderFloat(
                    I18n.format("dimensium.ui.path.catenary_slack") + "##path_slack", catenarySlack, 0.0f, 5.0f)) {
                state.catenarySlack = catenarySlack[0];
            }
        }

        if (state.fillMode == PathFillMode.BLOCKS) {
            PathInterp[] interps = PathInterp.values();
            String[] interpLabels = new String[interps.length];
            for (int i = 0; i < interps.length; i++) interpLabels[i] = I18n.format(interps[i].labelKey);
            interpIdx.set(state.interp.ordinal());
            if (ImGui.combo(I18n.format("dimensium.ui.path.interp") + "##path_interp", interpIdx, interpLabels)) {
                state.interp = interps[interpIdx.get()];
            }

            if (ImGui.button(I18n.format("dimensium.ui.path.randomize_seed") + "##path_seed")) {
                state.interpSeed = ThreadLocalRandom.current().nextLong();
            }
        }

        ImGui.dummy(0f, 3f);
        ImGui.separator();
        ImGui.dummy(0f, 2f);
        ImGui.text(I18n.format("dimensium.ui.path.fill"));

        PathFillMode[] fillModes = PathFillMode.values();
        String[] fillModeLabels = new String[fillModes.length];
        for (int i = 0; i < fillModes.length; i++) fillModeLabels[i] = I18n.format(fillModes[i].labelKey);
        fillModeIdx.set(state.fillMode.ordinal());
        if (ImGui.combo(I18n.format("dimensium.ui.path.fill_mode") + "##path_fill", fillModeIdx, fillModeLabels)) {
            state.fillMode = fillModes[fillModeIdx.get()];
            state.adjustStamp = false;
            state.invalidatePath();
        }

        ImBoolean keepExisting = new ImBoolean(state.keepExisting);
        if (ImGui.checkbox(I18n.format("dimensium.ui.path.keep_existing") + "##path_keep", keepExisting)) {
            state.keepExisting = keepExisting.get();
        }

        if (state.fillMode == PathFillMode.BLOCKS) {
            if (hasStairSlabSupport()) {
                ImBoolean useStairsAndSlabs = new ImBoolean(state.useStairsAndSlabs);
                if (ImGui.checkbox(
                        I18n.format("dimensium.ui.path.use_stairs_and_slabs") + "##path_stairs_slabs",
                        useStairsAndSlabs)) {
                    state.useStairsAndSlabs = useStairsAndSlabs.get();
                    state.invalidatePath();
                }
            }

            ImBoolean extendToGround = new ImBoolean(state.extendToGround);
            if (ImGui.checkbox(
                    I18n.format("dimensium.ui.path.extend_to_ground") + "##path_extend_ground", extendToGround)) {
                state.extendToGround = extendToGround.get();
                state.invalidatePath();
            }
        }

        if (state.fillMode == PathFillMode.STAMP) {
            if (ImGui.checkbox(I18n.format("dimensium.stamp.partial"), state.allowPartial)) {
                state.allowPartial = !state.allowPartial;
                state.invalidatePath();
            }
            BlueprintBrowserPopup.stampOptions();
            String stampLabel =
                    state.stampBlueprint != null && !state.stampBlueprint.name().isEmpty()
                            ? state.stampBlueprint.name()
                            : I18n.format("dimensium.ui.path.stamp_clipboard");
            if (state.stampBlueprint == null) ImGui.textDisabled(stampLabel);
            else
                for (int n = 0; n <= state.otherBlueprints.size(); n++) {
                    ImGui.pushID(n + 900);
                    BlueprintBrowserPopup.INSTANCE.miniature(
                            n == 0 ? state.stampBlueprint : state.otherBlueprints.get(n - 1));
                    boolean remove = ImGui.smallButton("x");
                    ImGui.sameLine();
                    ImGui.textUnformatted(
                            n == 0
                                    ? stampLabel
                                    : state.otherBlueprints.get(n - 1).name());
                    ImGui.popID();
                    if (remove) {
                        state.removeBlueprint(n);
                        break;
                    }
                }
            if (state.stampBlueprint == null
                    && (SelectionState.INSTANCE.clipboard == null || SelectionState.INSTANCE.clipboard.isEmpty())) {
                ImGui.textWrapped(I18n.format("dimensium.status.no_clipboard"));
            }

            if (ImGui.button(I18n.format("dimensium.ui.path.stamp_pick_blueprint") + "##path_stamp_bp")) {
                BlueprintBrowserPopup.INSTANCE.openMany(state::addBlueprints);
            }
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.ui.path.stamp_use_clipboard") + "##path_stamp_clip")) {
                SelectionState sel2 = SelectionState.INSTANCE;
                if (sel2.clipboard != null && !sel2.clipboard.isEmpty()) {
                    if (sel2.tileCount > 0 && (sel2.tileArchive == null || sel2.tileArchive.length == 0)) {
                        StatusBar.INSTANCE.showMessage(
                                sel2.tileArchive == null ? "dimensium.stamp.pending" : "dimensium.work.tile_archive");
                    } else {
                        state.remember();
                        state.clearBlueprints();
                        state.stampBlueprint = Blueprint.fromClipboard(
                                sel2.blueprintSource() == null ? "" : sel2.blueprintSource(),
                                new ArrayList<>(),
                                sel2.clipboard,
                                sel2.clipDim,
                                null);
                    }
                    state.invalidatePath();
                }
            }

            if (state.stampBlueprint != null && ImGui.button(I18n.format("dimensium.ui.path.clear_blueprint"))) {
                state.remember();
                state.clearBlueprints();
                state.invalidatePath();
            }
            ImBoolean move = new ImBoolean(state.adjustStamp);
            ImGui.beginDisabled(state.points.isEmpty());
            if (ImGui.checkbox(I18n.format("dimensium.ui.path.adjust_stamp"), move)) {
                state.adjustStamp = move.get();
                if (state.adjustStamp) state.selectedIndex = 0;
            }
            ImGui.endDisabled();
            if (!state.stampOffset.equals(Vec3DInt.ZERO)
                    && ImGui.button(I18n.format("dimensium.ui.path.reset_offset"))) {
                state.remember();
                state.stampOffset = Vec3DInt.ZERO;
                state.invalidatePath();
            }
            if (state.adjustStamp) state.options.render(state);
            stampSpacingBuf[0] = state.stampSpacing;
            boolean spacingChanged = EditorSlider.sliderFloat(
                    I18n.format("dimensium.ui.path.stamp_spacing") + "##path_stamp_sp",
                    stampSpacingBuf,
                    .5f,
                    64,
                    "%.1f");
            if (ImGui.isItemActivated()) state.remember();
            if (spacingChanged) {
                state.stampSpacing = Math.max(.5f, Math.round(stampSpacingBuf[0] * 2) * .5f);
                state.invalidatePath();
            }

        } else {
            if (ImGui.checkbox(I18n.format("dimensium.path.square"), state.square)) {
                state.remember();
                state.square = !state.square;
                state.invalidatePath();
            }
            if (ImGui.collapsingHeader(I18n.format("dimensium.path.rotation"))) state.options.render(state);
        }
        ImBoolean orientYaw = new ImBoolean(state.orientYaw);
        if (ImGui.checkbox(I18n.format("dimensium.ui.path.stamp_orient_yaw") + "##path_orient_yaw", orientYaw)) {
            state.remember();
            state.orientYaw = orientYaw.get();
            if (!state.orientYaw) state.orientPitch = false;
            state.invalidatePath();
        }

        if (state.orientYaw) {
            ImBoolean orientPitch = new ImBoolean(state.orientPitch);
            if (ImGui.checkbox(
                    I18n.format("dimensium.ui.path.stamp_orient_pitch") + "##path_orient_pitch", orientPitch)) {
                state.remember();
                state.orientPitch = orientPitch.get();
                state.invalidatePath();
            }
        }
        PathToolState.PathPoint sel = state.selectedPoint();
        if (sel != null) {
            ImGui.dummy(0f, 3f);
            ImGui.separator();
            ImGui.dummy(0f, 2f);
            ImGui.text(I18n.format("dimensium.ui.path.selected_point"));

            if (state.fillMode == PathFillMode.BLOCKS) {
                if (DeferredItemRender.placeButton(
                        "##path_pt_block", sel.block, 16f * ImGuiManager.INSTANCE.getUIScale())) {
                    OverlayRenderer.picker.open(picked -> state.setMaterial(sel, picked, null));
                }
                ImGui.sameLine();
                if (sel.palette != null)
                    ImGui.textDisabled(I18n.format("dimensium.ui.path.palette_size", sel.palette.palette.size()));
                else
                    ImGui.textDisabled(
                            sel.block != null
                                    ? sel.block.getDisplayName()
                                    : I18n.format("dimensium.ui.path.use_active_block"));

                if (ImGui.button(I18n.format("dimensium.palette.browse") + "##path_palette")) {
                    PaletteBrowser.INSTANCE.open(
                            sel.palette == null ? PaletteState.INSTANCE : sel.palette, category -> {
                                PaletteState loaded = new PaletteState();
                                category.applyTo(loaded);
                                state.setMaterial(sel, null, loaded);
                            });
                }
                if (sel.palette != null) {
                    ImGui.sameLine();
                    if (ImGui.button(I18n.format("dimensium.palette.clear_items") + "##path_clear"))
                        state.setMaterial(sel, null, null);
                }
                radiusBuf[0] = sel.radius;
                ImGui.setNextItemWidth(120f);
                if (EditorSlider.sliderInt(
                        I18n.format("dimensium.ui.path.point_radius") + "##path_pt_r", radiusBuf, 0, 16)) {
                    if (!radiusEditing) state.remember();
                    radiusEditing = true;
                    state.setRadius(sel, radiusBuf[0]);
                }
                if (!ImGui.isItemActive()) radiusEditing = false;
                if (ImGui.button(I18n.format("dimensium.ui.path.clear_point_block") + "##path_pt_clr")
                        && (sel.block != null || sel.palette != null)) {
                    state.setMaterial(sel, null, null);
                }
                ImGui.sameLine();
            }
            ImGui.pushStyleColor(ImGuiCol.Button, 0.65f, 0.10f, 0.10f, 1.0f);
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.80f, 0.20f, 0.20f, 1.0f);
            ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.50f, 0.05f, 0.05f, 1.0f);
            SidebarAction.PATH_REMOVE.button(0);
            ImGui.popStyleColor(3);
            SidebarAction.PATH_SPLIT.button(0);
            if (ImGui.checkbox(I18n.format("dimensium.ui.path.after"), state.insertAfter))
                state.insertAfter = !state.insertAfter;
        }
    }
}

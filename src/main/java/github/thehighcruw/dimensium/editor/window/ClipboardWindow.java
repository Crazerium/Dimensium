/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.viewport.world.ClipboardRenderer;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.type.ImBoolean;
import net.minecraft.client.Minecraft;

@SideOnly(Side.CLIENT)
public class ClipboardWindow extends ToggleableWindow {

    public static final ClipboardWindow INSTANCE = new ClipboardWindow();

    private static final String WINDOW_ID = "###clipboard_window";

    private boolean pendingBlueprintOpen = false;

    private final ClipboardRenderer clipRenderer = new ClipboardRenderer();

    private ClipboardWindow() {}

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowClipboardOpen(value);
    }

    public void open() {
        setOpen(true);
    }

    public void requestBlueprintOpen() {
        pendingBlueprintOpen = true;
    }

    /** Rebake clipboard FBO after ImGui has rendered. Also handles deferred PNG capture for blueprints. */
    public void prebake() {
        if (!CreateBlueprintPopup.INSTANCE.isOpen()) {
            clipRenderer.resolution(512);
            clipRenderer.maybeRebake(SelectionState.INSTANCE);
        }
        if (pendingBlueprintOpen) {
            pendingBlueprintOpen = false;
            clipRenderer.resetCamera();
            CreateBlueprintPopup.INSTANCE.open(clipRenderer);
        }
        CreateBlueprintPopup.INSTANCE.prebake();
    }

    public static void placementOptions(ClipboardPlacementState preview) {
        var mirror = preview.pivot.controls(preview.scale);
        if (!mirror.equals(preview.scale)) {
            preview.resize(mirror);
            preview.recordPose();
        }
        ImBoolean worldAxes = new ImBoolean(preview.worldAxes);
        if (ImGui.checkbox(I18n.format("dimensium.preview.world_axes"), worldAxes)) preview.worldAxes = worldAxes.get();
        ImBoolean rotate = new ImBoolean(preview.worldRotation);
        if (ImGui.checkbox(I18n.format("dimensium.preview.world_rotation"), rotate))
            preview.worldRotation = rotate.get();
        if (ImGui.checkbox(I18n.format("dimensium.move.world_scale"), preview.worldScale)) {
            var old = preview.pivotOffset();
            preview.worldScale = !preview.worldScale;
            preview.anchorF = preview.anchorF.plus(old.minus(preview.pivotOffset()));
            preview.anchor = preview.anchorF.floor();
            preview.rebuildPreview();
            preview.recordPose();
        }
        ImBoolean select = new ImBoolean(DimensiumConfig.selectOnPaste);
        if (ImGui.checkbox(I18n.format("dimensium.settings.general.selectOnPaste"), select))
            DimensiumConfig.selectOnPaste = select.get();
        ImBoolean snap = new ImBoolean(preview.snapToGround);
        if (ImGui.checkbox(I18n.format("dimensium.preview.snap_ground"), snap)) {
            preview.snapToGround = snap.get();
            if (preview.snapToGround) {
                preview.dropToGround(Minecraft.getMinecraft().theWorld);
                preview.recordPose();
            }
        }
    }

    public void renderImGui() {
        if (!open) return;

        ImBoolean pOpen = new ImBoolean(true);
        boolean visible = ImGui.begin(
                I18n.format("dimensium.ui.window.clipboard") + WINDOW_ID, pOpen, DetachedPanel.CLIPBOARD.flags());
        if (DetachedPanel.CLIPBOARD.inMain()) captureBounds();

        if (visible && pOpen.get()) {
            SelectionState sel = SelectionState.INSTANCE;
            boolean hasSel = EditorActions.canCopy();
            float w = ImGui.getContentRegionAvailX();
            float halfW = (w - 2) / 2;

            if (!hasSel) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
                ImGui.separator();
            }

            ImGui.beginDisabled(!hasSel);
            if (ImGui.button(I18n.format("dimensium.settings.keybind.cut"), w, 0)) {
                EditorActions.cut();
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.cut");
            if (ImGui.button(I18n.format("dimensium.settings.keybind.copy"), w, 0)) {
                EditorActions.copy();
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.copy");
            if (ImGui.button(I18n.format("dimensium.clipboard.available"), w, 0)
                    && EditorActions.prepareCopySelection()
                    && !RemoteSelection.copyAvailable()) StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.available_hint"));
            if (ImGui.button(I18n.format("dimensium.clipboard.cut_available"), w, 0)
                    && EditorActions.prepareCopySelection()
                    && !RemoteSelection.copyAvailable(true)) StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.cut_available_hint"));
            ImGui.endDisabled();

            ImGui.separator();

            ImGui.beginDisabled(!ClientEditHistory.INSTANCE.hasLastCut());
            if (ImGui.button(I18n.format("dimensium.clipboard.load_cut"), w, 0)) {
                ClientEditHistory.INSTANCE.loadLastCut();
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.clipboard.load_cut");
            ImGui.endDisabled();
            boolean hasClipboard = sel.clipboard != null && !sel.clipboard.isEmpty();
            boolean placing = ClipboardPlacementState.INSTANCE.active;
            ImGui.beginDisabled(!hasClipboard && !placing);
            if (ImGui.button(I18n.format(placing ? "dimensium.clipboard.confirm" : "dimensium.ui.op.paste"), w, 0)) {
                EditorActions.paste();
            }
            SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.paste");
            ImGui.endDisabled();

            ImGui.separator();

            ClipboardPlacementState preview = ClipboardPlacementState.INSTANCE;
            var report = preview.active ? preview.report : sel.clipboardReport();
            if (report.missing() + report.reset() > 0) {
                int gaps = preview.active ? preview.remainingGaps() : report.missing();
                ImGui.textWrapped(I18n.format("dimensium.clipboard.summary", gaps, report.reset()));
                if (ImGui.collapsingHeader(I18n.format("dimensium.clipboard.report"))) details(report);
            }
            if (preview.active) {
                if (ImGui.checkbox(I18n.format("dimensium.clipboard.protect_tiles"), preview.protectTiles))
                    preview.protectTiles = !preview.protectTiles;
                if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.protect_hint"));
                if (preview.missingTiles > 0) {
                    if (preview.offsets.isEmpty()) {
                        ImGui.textWrapped(I18n.format("dimensium.clipboard.unavailable", preview.missingTiles));
                    } else {
                        ImGui.textWrapped(I18n.format("dimensium.clipboard.ready", preview.offsets.size()));
                        if (ImGui.checkbox(I18n.format("dimensium.clipboard.partial"), preview.allowPartial))
                            preview.allowPartial = !preview.allowPartial;
                    }
                }
                placementOptions(preview);
                SidebarAction.CANCEL.button(w);
                ImGui.separator();
            }

            if (hasClipboard) {
                if (!placing && sel.tileCount > 0 && sel.tileArchive != null && sel.tileArchive.length != 0) {
                    if (ImGui.button(I18n.format("dimensium.clipboard.reload_tiles"), w, 0)) {
                        StatusBar.INSTANCE.showMessage(
                                Blueprint.reloadClipboard(sel)
                                        ? "dimensium.clipboard.tiles_sent"
                                        : "dimensium.work.tile_archive");
                    }
                    if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.reload_hint"));
                }
                ImGui.text(String.format("%d × %d × %d blocks", sel.clipDim.x(), sel.clipDim.y(), sel.clipDim.z()));
                int texId = clipRenderer.getTexture(sel);
                if (texId != -1) {
                    ImGui.image(texId, w, w, 0, 1, 1, 0);
                } else if (clipRenderer.failReason != null) {
                    ImGui.textColored(1f, 0.27f, 0.27f, 1f, I18n.format("dimensium.ui.hint.fbo_failed"));
                    ImGui.textColored(0.67f, 0.20f, 0.20f, 1f, clipRenderer.failReason);
                }
                if (ImGui.button(I18n.format("dimensium.blueprint.save") + "##bp_save", halfW, 0)) {
                    pendingBlueprintOpen = true;
                }
                SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.save_blueprint");
                ImGui.sameLine(0, 2);
                if (ImGui.button(I18n.format("dimensium.blueprint.browse") + "##bp_browse", halfW, 0)) {
                    BlueprintBrowserPopup.INSTANCE.open();
                }
                SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.blueprint_browser");
            } else {
                if (ImGui.button(I18n.format("dimensium.blueprint.browse") + "##bp_browse_only", w, 0)) {
                    BlueprintBrowserPopup.INSTANCE.open();
                }
                SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.blueprint_browser");
            }
        }

        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }

    private final java.util.Map<String, int[]> pages = new java.util.HashMap<>();

    private void details(ClipboardReport report) {
        var placement = ClipboardPlacementState.INSTANCE;
        if (placement.active && report.missing() > 0) {
            String action =
                    placement.allReplaced() ? "dimensium.clipboard.remove_all" : "dimensium.clipboard.substitute_all";
            if (ImGui.button(I18n.format(action))
                    && !placement.replaceMissing(null, SelectedBlockState.INSTANCE.selectedBlock))
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.substitute_hint");
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.substitute_hint"));
        }
        for (boolean defaults : new boolean[] {false, true}) {
            for (var group : report.groups(defaults).entrySet()) {
                var positions = group.getValue();
                String name = (defaults ? "+ " : "- ") + group.getKey();
                if (!ImGui.treeNode(name + " × " + positions.size())) continue;
                for (var reason : report.reasons(group.getKey())) {
                    if (defaults == (reason == ClipboardReport.Reason.DEFAULT))
                        ImGui.textWrapped(I18n.format(reason.key));
                }
                var paste = ClipboardPlacementState.INSTANCE;
                if (!defaults && paste.active) {
                    String key = paste.replaced(group.getKey())
                            ? "dimensium.clipboard.remove_substitute"
                            : "dimensium.clipboard.substitute";
                    if (ImGui.smallButton(I18n.format(key))
                            && !paste.replaceMissing(group.getKey(), SelectedBlockState.INSTANCE.selectedBlock))
                        StatusBar.INSTANCE.showMessage("dimensium.clipboard.substitute_hint");
                    if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.clipboard.substitute_hint"));
                }
                int start = 0;
                if (positions.size() > 12) {
                    int count = (positions.size() + 11) / 12;
                    int[] page = pages.computeIfAbsent(name, k -> new int[] {1});
                    page[0] = Math.max(1, Math.min(count, page[0]));
                    ImGui.setNextItemWidth(-1);
                    EditorSlider.sliderInt("##reportPage", page, 1, count, "%d / " + count);
                    start = (page[0] - 1) * 12;
                }
                for (int i = start; i < Math.min(positions.size(), start + 12); i++) {
                    var p = positions.get(i);
                    ImGui.textUnformatted(p.x() + ", " + p.y() + ", " + p.z());
                }
                ImGui.treePop();
            }
        }
    }
}

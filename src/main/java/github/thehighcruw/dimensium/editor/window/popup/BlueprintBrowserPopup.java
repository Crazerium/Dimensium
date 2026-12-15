/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintThumbnailCache;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@SideOnly(Side.CLIENT)
public class BlueprintBrowserPopup {

    private static final Logger LOGGER = LogManager.getLogger(BlueprintBrowserPopup.class);

    public static final BlueprintBrowserPopup INSTANCE = new BlueprintBrowserPopup();

    private static final String POPUP_ID = "bp_browser_modal";
    private static final String DELETE_CONFIRM_POPUP_ID = "bp_delete_confirm";

    private boolean open = false;
    private boolean pendingOpen = false;
    private final ImString nameSearchBuf = new ImString(256);
    private final ImString tagSearchBuf = new ImString(256);

    /** Blueprint pending deletion — set when user right-clicks Delete. */
    private File pendingDeleteFile = null;

    private String pendingDeleteName = null;

    private final BlueprintThumbnailCache thumbCache = new BlueprintThumbnailCache();

    /** Tag counts computed on open, sorted by count desc. */
    private final List<String> tagCloud = new ArrayList<>();

    private final Map<String, Integer> tagCounts = new HashMap<>();

    private static final float POPUP_W = 760f;
    private static final float POPUP_H = 540f;
    private static final float PAD = 8f;
    private static final float CELL = 120f;
    private static final float LABEL_H = 18f;
    private static final int COLS = (int) ((POPUP_W - PAD * 2) / CELL);
    private static final float SEARCH_AND_SEPARATOR_H = 86f;
    private static final float TAG_CLOUD_H = 26f;
    private static final float CELL_TOTAL = CELL + LABEL_H;
    private static final int MAX_LABEL_CHARS = 14;
    private static final int TRUNCATED_LABEL_CHARS = 12;

    private static final char[] SPINNER_CHARS = {'|', '/', '-', '\\'};

    /**
     * When set, called instead of loading the blueprint into the clipboard.
     * Cleared after each selection or close.
     */
    private Consumer<Blueprint> selectionCallback = null;

    // ── Open / close ──────────────────────────────────────────────────────────

    public void open() {
        open(null);
    }

    /** Opens the browser; {@code callback} receives the selected blueprint instead of loading it to clipboard. */
    public void open(Consumer<Blueprint> callback) {
        open = true;
        pendingOpen = true;
        selectionCallback = callback;
        nameSearchBuf.set("");
        tagSearchBuf.set("");
        BlueprintRegistry.INSTANCE.refresh();
        buildTagCloud();
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
        pendingOpen = false;
        selectionCallback = null;
    }

    // ── Render ────────────────────────────────────────────────────────────────

    public void renderImGui() {
        if (pendingOpen) {
            ImGui.openPopup(POPUP_ID);
            pendingOpen = false;
        }

        if (!open) return;

        ImVec2 display = new ImVec2();
        ImGui.getIO().getDisplaySize(display);
        ImGui.setNextWindowPos((display.x - POPUP_W) * 0.5f, (display.y - POPUP_H) * 0.5f, ImGuiCond.Always);
        ImGui.setNextWindowSize(POPUP_W, POPUP_H, ImGuiCond.Always);

        int flags = ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove;

        if (!ImGui.beginPopupModal(I18n.format("dimensium.blueprint.browser.title") + "###" + POPUP_ID, flags)) {
            open = false;
            return;
        }

        if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
            open = false;
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }

        renderSearchBar();
        renderTagCloud();
        ImGui.separator();

        List<Map.Entry<File, Blueprint>> filtered = getFiltered();
        boolean registryLoading = BlueprintRegistry.INSTANCE.isLoading();

        float usedH = SEARCH_AND_SEPARATOR_H + (tagCloud.isEmpty() ? 0f : TAG_CLOUD_H);
        float gridH = POPUP_H - usedH;
        ImGui.beginChild("##bb_grid", POPUP_W - PAD * 2, gridH, false);

        if (filtered.isEmpty()) {
            if (registryLoading) {
                ImGui.textDisabled(spinner() + " " + I18n.format("dimensium.blueprint.browser.loading"));
            } else {
                List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
                String msg = all.isEmpty()
                        ? I18n.format("dimensium.blueprint.browser.empty")
                        : I18n.format("dimensium.blueprint.browser.noresults");
                ImGui.textDisabled(msg);
            }
        } else {
            for (int i = 0; i < filtered.size(); i++) {
                Map.Entry<File, Blueprint> entry = filtered.get(i);
                File file = entry.getKey();
                Blueprint meta = entry.getValue();

                int col = i % COLS;
                if (col != 0) ImGui.sameLine(0, 2);

                ImVec2 pos = new ImVec2();
                ImGui.getCursorScreenPos(pos);

                ImGui.invisibleButton("##bb_cell_" + i, CELL, CELL_TOTAL);
                boolean clicked = ImGui.isItemClicked();
                boolean hovered = ImGui.isItemHovered();

                ImGui.getWindowDrawList()
                        .addRectFilled(
                                pos.x, pos.y, pos.x + CELL - 2, pos.y + CELL - 2, hovered ? 0xFF444433 : 0xFF332222);

                int texId = thumbCache.get(file);
                if (texId != -1) {
                    ImGui.getWindowDrawList().addImage(texId, pos.x + 1, pos.y + 1, pos.x + CELL - 3, pos.y + CELL - 3);
                } else {
                    String spin = String.valueOf(spinner());
                    ImGui.getWindowDrawList()
                            .addText(pos.x + CELL * 0.5f - 4, pos.y + CELL * 0.5f - 8, 0xFF888877, spin);
                }

                String label = meta.name();
                ImGui.getWindowDrawList()
                        .addText(
                                pos.x + 2,
                                pos.y + CELL,
                                hovered ? 0xFFFFEEDD : 0xFFAA9988,
                                label.length() > MAX_LABEL_CHARS
                                        ? label.substring(0, TRUNCATED_LABEL_CHARS) + ".."
                                        : label);

                if (clicked) {
                    try {
                        loadBlueprint(BlueprintIO.load(file));
                    } catch (Exception ignored) {
                    }
                    ImGui.closeCurrentPopup();
                    open = false;
                    ImGui.endChild();
                    ImGui.endPopup();
                    return;
                }

                if (ImGui.beginPopupContextItem("##bb_ctx_" + i)) {
                    if (ImGui.menuItem(I18n.format("dimensium.blueprint.browser.delete"))) {
                        pendingDeleteFile = file;
                        pendingDeleteName = meta.name();
                        ImGui.openPopup(DELETE_CONFIRM_POPUP_ID);
                    }
                    ImGui.endPopup();
                }
            }
        }

        ImGui.endChild();

        renderDeleteConfirmModal();

        ImGui.endPopup();
    }

    // ── Search bar ────────────────────────────────────────────────────────────

    private void renderSearchBar() {
        float halfW = (POPUP_W - PAD * 4 - 8f) * 0.5f;
        ImGui.setNextItemWidth(halfW);
        ImGui.inputText("##bb_name", nameSearchBuf);
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.blueprint.browser.search.name.tip"));
        ImGui.sameLine(0, 8f);
        ImGui.setNextItemWidth(halfW);
        ImGui.inputText("##bb_tag", tagSearchBuf);
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.blueprint.browser.search.tag.tip"));
        ImGui.separator();
    }

    // ── Tag cloud ─────────────────────────────────────────────────────────────

    private void renderTagCloud() {
        if (tagCloud.isEmpty()) return;
        String activeTag = tagSearchBuf.get().trim().toLowerCase();
        for (String tag : tagCloud) {
            int count = tagCounts.getOrDefault(tag, 0);
            boolean isActive = tag.equalsIgnoreCase(activeTag);
            String label = tag + " (" + count + ")##tc_" + tag;
            if (isActive) {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.24f, 0.50f, 1.00f, 0.85f);
            }
            if (ImGui.smallButton(label)) {
                tagSearchBuf.set(isActive ? "" : tag);
            }
            if (isActive) {
                ImGui.popStyleColor();
            }
            ImGui.sameLine(0, 4f);
        }
        ImGui.newLine();
    }

    // ── Filtering ─────────────────────────────────────────────────────────────

    private List<Map.Entry<File, Blueprint>> getFiltered() {
        List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
        String nameQ = nameSearchBuf.get().toLowerCase().trim();
        String tagQ = tagSearchBuf.get().toLowerCase().trim();
        if (nameQ.isEmpty() && tagQ.isEmpty()) return all;

        List<Map.Entry<File, Blueprint>> result = new ArrayList<>();
        for (Map.Entry<File, Blueprint> e : all) {
            Blueprint meta = e.getValue();
            boolean nameOk = nameQ.isEmpty() || meta.name().toLowerCase().contains(nameQ);
            boolean tagOk = tagQ.isEmpty() || hasMatchingTag(meta, tagQ);
            if (nameOk && tagOk) result.add(e);
        }
        return result;
    }

    private static boolean hasMatchingTag(Blueprint meta, String tagQ) {
        for (String tag : meta.tags()) {
            if (tag.toLowerCase().contains(tagQ)) return true;
        }
        return false;
    }

    // ── Tag cloud builder ─────────────────────────────────────────────────────

    private void buildTagCloud() {
        tagCloud.clear();
        tagCounts.clear();
        List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
        for (Map.Entry<File, Blueprint> e : all) {
            for (String tag : e.getValue().tags()) {
                tagCounts.put(tag, tagCounts.getOrDefault(tag, 0) + 1);
            }
        }
        tagCloud.addAll(tagCounts.keySet());
        tagCloud.sort((a, b) -> tagCounts.get(b) - tagCounts.get(a));
    }

    // ── Delete confirm modal ──────────────────────────────────────────────────

    private void renderDeleteConfirmModal() {
        if (!ImGui.beginPopupModal(
                I18n.format("dimensium.blueprint.browser.delete.confirm.title") + "###" + DELETE_CONFIRM_POPUP_ID,
                ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }

        ImGui.text(String.format(I18n.format("dimensium.blueprint.browser.delete.confirm.msg"), pendingDeleteName));
        ImGui.spacing();

        if (ImGui.button(I18n.format("dimensium.blueprint.browser.delete.confirm.yes"))) {
            if (pendingDeleteFile != null) {
                deleteBlueprint(pendingDeleteFile);
            }
            pendingDeleteFile = null;
            pendingDeleteName = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine(0, 8f);
        if (ImGui.button(I18n.format("dimensium.blueprint.browser.delete.confirm.no"))) {
            pendingDeleteFile = null;
            pendingDeleteName = null;
            ImGui.closeCurrentPopup();
        }

        ImGui.endPopup();
    }

    private void deleteBlueprint(File file) {
        File sidecar = BlueprintIO.sidecarFor(file);
        if (!file.delete()) {
            LOGGER.warn("Failed to delete blueprint file: {}", file);
        }
        if (sidecar.exists() && !sidecar.delete()) {
            LOGGER.warn("Failed to delete blueprint sidecar: {}", sidecar);
        }
        thumbCache.invalidate(file);
        BlueprintRegistry.INSTANCE.forceReload();
        buildTagCloud();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static char spinner() {
        int frame = (int) (System.currentTimeMillis() / 150) & 3;
        return SPINNER_CHARS[frame];
    }

    private void loadBlueprint(Blueprint bp) {
        if (selectionCallback != null) {
            Consumer<Blueprint> cb = selectionCallback;
            selectionCallback = null;
            cb.accept(bp);
            return;
        }
        SelectionState sel = SelectionState.INSTANCE;
        Map<Long, SelectionState.BlockData> clipboard =
                new HashMap<>(bp.offsets().size());
        for (ClipboardBlock o : bp.offsets()) {
            Block block = Block.getBlockFromName(o.registryName());
            if (block == null || block == Blocks.air) continue;
            clipboard.put(SelectionState.clipboardKey(o.offset()), new SelectionState.BlockData(block, o.meta()));
        }
        sel.clipboard = clipboard;
        sel.clipDim = bp.clipDim();
        sel.clipboardVersion++;
    }
}

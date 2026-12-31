/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.shared.InputHandler;
import imgui.ImGui;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class BlueprintShelf extends ToggleableWindow {

    public static final BlueprintShelf INSTANCE = new BlueprintShelf();
    private final ImString query = new ImString(256), tags = new ImString(4096);
    private final LibraryCompletion completion = new LibraryCompletion();
    private final BlueprintTransfers transfers = new BlueprintTransfers();
    private final Set<File> selected = transfers.selected;
    private final Set<String> cloud = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final Set<String> closed = new LinkedHashSet<>();
    private final Map<String, List<Map.Entry<File, Blueprint>>> folders = new TreeMap<>();
    private final Map<File, Blueprint> metadata = new java.util.HashMap<>();
    private String request;
    private int sortedBy = -1;
    private long sortedUsage = -1;
    private boolean showActions = true;
    private float actionsHeight, currentHeight;
    private long revision = -1, nextRefresh;

    private BlueprintShelf() {
        super(true);
    }

    public static String title() {
        return I18n.format("dimensium.shelf.title") + "###blueprint_shelf";
    }

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.shelfOpen = value;
        DimensiumConfig.save();
    }

    public void renderImGui() {
        if (!open) return;
        ImBoolean on = new ImBoolean(open);
        boolean visible = ImGui.begin(title(), on);
        if (!on.get()) setOpen(false);
        captureBounds();
        if (visible) {
            File ready = BlueprintBrowserPopup.INSTANCE.isOpen() ? null : transfers.poll();
            if (ready != null && !ClipboardPlacementState.INSTANCE.active) loadDropped(ready);
            refresh();
            renderSearch();
            var browser = BlueprintBrowserPopup.INSTANCE;
            if (sortedBy != browser.sortMode() || sortedBy == 3 && sortedUsage != BlueprintUsage.revision()) {
                sortedBy = browser.sortMode();
                sortedUsage = BlueprintUsage.revision();
                var order = browser.sortOrder();
                for (var entries : folders.values()) entries.sort(order);
            }
            renderTree();
            if (showActions) {
                ImGui.button("##actionDivider", -1, Math.max(4, ImGui.getFrameHeight() * .2f));
                if (ImGui.isItemActive()) {
                    float frame = ImGui.getFrameHeightWithSpacing();
                    actionsHeight =
                            Math.max(frame, currentHeight - ImGui.getIO().getMouseDeltaY());
                }
                if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) actionsHeight = 0;
            }
            BlueprintBrowserPopup.INSTANCE.dialogs(request);
            request = null;
            if (ImGui.smallButton((showActions ? "v " : "> ") + I18n.format("dimensium.shelf.actions")))
                showActions = !showActions;
            if (showActions) {
                ImGui.beginChild("##actionScroll", 0, 0, false);
                transfers.renderActions(this::load);
                ImGui.endChild();
            }
        }
        ImGui.end();
    }

    private void refresh() {
        var registry = BlueprintRegistry.INSTANCE;
        var dir = BlueprintIO.getBlueprintsDir();
        if (System.nanoTime() >= nextRefresh) {
            nextRefresh = System.nanoTime() + 1_000_000_000L;
            registry.refresh();
            transfers.refresh();
        }
        var root = dir.toPath().toAbsolutePath().normalize();
        BlueprintBrowserPopup.INSTANCE.prepareShelf(root);
        if (revision == registry.revision()) return;
        sortedBy = -1;
        revision = registry.revision();
        folders.clear();
        metadata.clear();
        cloud.clear();
        var entries = registry.getAll();
        Set<File> present = new LinkedHashSet<>();
        for (var entry : entries) {
            present.add(entry.getKey());
            String folder = root.relativize(
                            entry.getKey().toPath().toAbsolutePath().normalize().getParent())
                    .toString();
            folders.computeIfAbsent(folder, ignored -> new ArrayList<>()).add(entry);
            cloud.addAll(entry.getValue().tags());
            metadata.put(entry.getKey(), entry.getValue());
            ImGuiManager.INSTANCE.requestGlyphs(folder + entry.getValue().name());
        }
        selected.retainAll(present);
    }

    private void renderSearch() {
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint("##find", I18n.format("dimensium.blueprint.browser.search.name.tip"), query);
        ImGui.setNextItemWidth(-1);
        completion.input("##tags", I18n.format("dimensium.library.tags"), tags, cloud, true, false);
        if (!cloud.isEmpty()) {
            ImGui.beginChild(
                    "##shelfTags",
                    0,
                    ImGui.getFrameHeightWithSpacing() * 2,
                    false,
                    imgui.flag.ImGuiWindowFlags.HorizontalScrollbar);
            if (ImGui.isWindowHovered())
                ImGui.setScrollX(ImGui.getScrollX() - ImGui.getIO().getMouseWheel() * ImGui.getFontSize() * 3);
            var active = TagQuery.parse(tags.get());
            int i = 0;
            for (var option : cloud) {
                if (i > 0) ImGui.sameLine();
                ImGuiManager.INSTANCE.requestGlyphs(option);
                String prefix = active.contains(option.toLowerCase(Locale.ROOT)) ? "* " : "";
                if (ImGui.smallButton(prefix + option + "##shelfTag" + i++))
                    tags.set(TagQuery.toggle(
                            tags.get(),
                            option,
                            InputHandler.isCtrlDown() || ImGui.getIO().getKeyShift()));
            }
            ImGui.endChild();
        }
        ImGui.setNextItemWidth(-1);
        BlueprintBrowserPopup.INSTANCE.sortControls();
        if (ImGui.smallButton(I18n.format("dimensium.shelf.expand"))) closed.clear();
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.shelf.collapse"))) closed.addAll(folders.keySet());
    }

    private void renderTree() {
        String search = query.get().trim().toLowerCase(Locale.ROOT);
        var terms = TagQuery.parse(tags.get());
        float row = ImGui.getFrameHeightWithSpacing();
        float height = ImGui.getContentRegionAvailY();
        float max = Math.max(row, height - 3 * row);
        currentHeight = Math.min(max, actionsHeight == 0 ? transfers.height() : actionsHeight);
        float actions = row + (showActions ? currentHeight + row * .65f : 0);
        ImGui.beginChild("##tree", 0, Math.max(row, height - actions), true);
        int id = 0;
        for (var folder : folders.entrySet()) {
            String key = folder.getKey();
            List<File> files = new ArrayList<>();
            for (var entry : folder.getValue()) {
                if ((key + " " + entry.getValue().name())
                                .toLowerCase(Locale.ROOT)
                                .contains(search)
                        && TagQuery.matches(terms, entry.getValue().tags())) files.add(entry.getKey());
            }
            if (files.isEmpty()) continue;
            ImGui.pushID(id++);
            if (ImGui.smallButton(selected.containsAll(files) ? "[-]" : "[+]")) {
                transfers.toggleGroup(files);
            }
            ImGui.sameLine();
            if (ImGui.selectable(
                    (closed.contains(key) ? "> " : "v ") + (key.isEmpty() ? "/" : key) + " (" + files.size() + ")")) {
                if (!closed.remove(key)) closed.add(key);
            }
            if (!closed.contains(key)) renderGrid(files);
            ImGui.popID();
        }
        ImGui.endChild();
    }

    private void renderGrid(List<File> files) {
        float width = ImGui.getContentRegionAvailX();
        int count = BlueprintTransfers.columns(width);
        float size = BlueprintTransfers.cellSize(width, count);
        for (int i = 0; i < files.size(); i++) {
            if (i % count != 0) ImGui.sameLine(0, BlueprintTransfers.GAP);
            var file = files.get(i);
            var meta = metadata.get(file);
            String title = meta == null ? file.getName().replaceFirst("\\.(dbp\\.png|dblueprint)$", "") : meta.name();
            float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
            ImGui.invisibleButton("##shelf" + i, size, size);
            if (!ImGui.isItemVisible()) continue;
            var draw = ImGui.getWindowDrawList();
            draw.addRectFilled(x, y, x + size, y + size, 0xff272534);
            int texture = BlueprintBrowserPopup.INSTANCE.thumbnail(file, x, size);
            if (texture != -1) draw.addImage(texture, x + 2, y + 2, x + size - 2, y + size - 2);
            else {
                draw.pushClipRect(x + 2, y, x + size - 2, y + size, true);
                draw.addText(x + 4, y + size / 2 - ImGui.getTextLineHeight() / 2, 0xffcccccc, title);
                draw.popClipRect();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(title);
            if (meta != null) request = BlueprintBrowserPopup.INSTANCE.context(file, meta, request);
            if (ImGui.isItemClicked()) {
                transfers.select(file, InputHandler.isCtrlDown());
                if (ImGui.isMouseDoubleClicked(0)) load();
            }
            if (selected.contains(file) || ImGui.isItemHovered())
                draw.addRect(
                        x + 1,
                        y + 1,
                        x + size - 1,
                        y + size - 1,
                        selected.contains(file) ? 0xffff984c : 0xffcccccc,
                        0,
                        0,
                        2);
        }
    }

    private void loadDropped(File file) {
        try {
            EditorActions.loadBlueprint(BlueprintIO.load(file, 1000000), true);
        } catch (Exception e) {
            transfers.failure(e);
        }
    }

    private void load() {
        if (selected.size() != 1) return;
        try {
            EditorActions.loadBlueprint(BlueprintIO.load(selected.iterator().next()), false);
        } catch (Exception e) {
            transfers.failure(e);
        }
    }
}

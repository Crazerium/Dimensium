/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.SelectionState;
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
            if (ready != null && !ClipboardPlacementState.INSTANCE.active && loadDropped(ready)) EditorActions.paste();
            refresh();
            renderSearch();
            renderTree();
            transfers.renderActions(this::load);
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
        if (revision == registry.revision()) return;
        revision = registry.revision();
        folders.clear();
        cloud.clear();
        var root = dir.toPath().toAbsolutePath().normalize();
        var entries = registry.getAll();
        Set<File> present = new LinkedHashSet<>();
        for (var entry : entries) {
            present.add(entry.getKey());
            String folder = root.relativize(
                            entry.getKey().toPath().toAbsolutePath().normalize().getParent())
                    .toString();
            folders.computeIfAbsent(folder, ignored -> new ArrayList<>()).add(entry);
            cloud.addAll(entry.getValue().tags());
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
        if (ImGui.smallButton(I18n.format("dimensium.shelf.expand"))) closed.clear();
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.shelf.collapse"))) closed.addAll(folders.keySet());
    }

    private void renderTree() {
        String search = query.get().trim().toLowerCase(Locale.ROOT);
        var terms = TagQuery.parse(tags.get());
        ImGui.beginChild("##tree", 0, -transfers.height(), true);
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
            if (!closed.contains(key)) for (File file : files) renderRow(file);
            ImGui.popID();
        }
        ImGui.endChild();
    }

    private void renderRow(File file) {
        String name = file.getName();
        if (ImGui.selectable("    " + name.substring(0, name.lastIndexOf('.')), selected.contains(file))) {
            transfers.select(file, InputHandler.isCtrlDown());
            if (ImGui.isMouseDoubleClicked(0)) load();
        }
    }

    private boolean loadDropped(File file) {
        try {
            return BlueprintIO.load(file, 1000000).copyToClipboard(SelectionState.INSTANCE);
        } catch (Exception e) {
            transfers.failure(e);
            return false;
        }
    }

    private void load() {
        if (selected.size() != 1) return;
        try {
            if (BlueprintIO.load(selected.iterator().next()).copyToClipboard(SelectionState.INSTANCE))
                ClipboardPlacementState.INSTANCE.cancel();
        } catch (Exception e) {
            transfers.failure(e);
        }
    }
}

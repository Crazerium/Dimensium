/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintPack;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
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
    private final Set<File> selected = new LinkedHashSet<>();
    private final Set<String> cloud = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final Set<String> closed = new LinkedHashSet<>();
    private final Map<String, List<Map.Entry<File, Blueprint>>> folders = new TreeMap<>();
    private File[] archives;
    private File drop;
    private volatile File imported;
    private long revision = -1, nextRefresh;
    private volatile boolean busy;
    private volatile String message = "";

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
            if (drop == null) drop = BlueprintDrop.poll();
            if (imported != null && !busy) {
                var ready = imported;
                imported = null;
                selected.clear();
                selected.add(ready);
                if (!ClipboardPlacementState.INSTANCE.active && loadDropped(ready)) EditorActions.paste();
            }
            refresh();
            renderSearch();
            renderTree();
            renderActions();
        }
        ImGui.end();
    }

    private void refresh() {
        var registry = BlueprintRegistry.INSTANCE;
        var dir = BlueprintIO.getBlueprintsDir();
        if (System.nanoTime() >= nextRefresh) {
            nextRefresh = System.nanoTime() + 1_000_000_000L;
            registry.refresh();
            archives = new File(dir, "import").listFiles(file -> file.getName().endsWith(".zip"));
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
        if (ImGui.smallButton(I18n.format("dimensium.shelf.expand"))) closed.clear();
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.shelf.collapse"))) closed.addAll(folders.keySet());
    }

    private void renderTree() {
        String search = query.get().trim().toLowerCase(Locale.ROOT);
        var terms = TagQuery.parse(tags.get());
        ImGui.beginChild("##tree", 0, -(drop == null ? 3.3f : 4.7f) * ImGui.getFrameHeightWithSpacing(), true);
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
                if (selected.containsAll(files)) selected.removeAll(files);
                else selected.addAll(files);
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
            if (!InputHandler.isCtrlDown()) selected.clear();
            if (!selected.remove(file)) selected.add(file);
            if (ImGui.isMouseDoubleClicked(0)) load();
        }
    }

    private boolean loadDropped(File file) {
        try {
            return BlueprintIO.load(file, 1000000).copyToClipboard(SelectionState.INSTANCE);
        } catch (Exception e) {
            failure(e);
            return false;
        }
    }

    private void load() {
        if (selected.size() != 1) return;
        try {
            if (BlueprintIO.load(selected.iterator().next()).copyToClipboard(SelectionState.INSTANCE))
                ClipboardPlacementState.INSTANCE.cancel();
        } catch (Exception e) {
            failure(e);
        }
    }

    private void failure(Exception e) {
        Dimensium.logger.warn("Blueprint library operation failed", e);
        message = "!";
    }

    private void renderActions() {
        if (drop != null) {
            ImGui.beginDisabled(busy);
            if (ImGui.smallButton("X##drop")) drop = null;
            ImGui.sameLine();
            if (drop != null
                    && ImGui.smallButton(I18n.format("dimensium.library.import") + " " + drop.getName() + "###drop")) {
                acceptDrop(drop);
                drop = null;
            }
            ImGui.endDisabled();
        }
        ImGui.beginDisabled(busy || selected.size() != 1);
        if (ImGui.smallButton(I18n.format("dimensium.palette.use"))) load();
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(busy || selected.isEmpty());
        if (ImGui.smallButton("ZIP (" + selected.size() + ")")) transfer(null);
        if (ImGui.isItemHovered()) ImGui.setTooltip("blueprints/export");
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir")))
            EditorFiles.openLocal("dimensium/blueprints", true);
        ImGui.beginDisabled(busy);
        ImGui.setNextItemWidth(-1);
        if (ImGui.beginCombo("##import", I18n.format("dimensium.library.import") + " (blueprints/import)")) {
            if (ImGui.selectable(I18n.format("dimensium.library.pasteFiles")) && !BlueprintDrop.pasteFiles())
                message = I18n.format("dimensium.library.noFiles");
            if (archives != null) for (File file : archives) if (ImGui.selectable(file.getName())) transfer(file);
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        ImGui.textDisabled(busy ? "..." : message);
    }

    private void acceptDrop(File file) {
        var root = BlueprintIO.getBlueprintsDir().toPath();
        busy = true;
        var worker = new Thread(
                () -> {
                    try {
                        var result = BlueprintPack.importDrop(root, file.toPath());
                        message = result.getFileName().toString();
                        if (result.toFile().isFile()) imported = result.toFile();
                        BlueprintRegistry.INSTANCE.forceReload();
                    } catch (Exception e) {
                        failure(e);
                    } finally {
                        busy = false;
                    }
                },
                "Dimensium-blueprint-drop");
        worker.setDaemon(true);
        worker.start();
    }

    private void transfer(File archive) {
        var root = BlueprintIO.getBlueprintsDir().toPath();
        var files = new ArrayList<>(selected);
        busy = true;
        Thread worker = new Thread(
                () -> {
                    try {
                        message = archive == null
                                ? BlueprintPack.export(root, files)
                                : BlueprintPack.unpack(root, archive.toPath());
                        if (archive != null) BlueprintRegistry.INSTANCE.forceReload();
                    } catch (Exception e) {
                        failure(e);
                    } finally {
                        busy = false;
                    }
                },
                "Dimensium-blueprint-pack");
        worker.setDaemon(true);
        worker.start();
    }
}

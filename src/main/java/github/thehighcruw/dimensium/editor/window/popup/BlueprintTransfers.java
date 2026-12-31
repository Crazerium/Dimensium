/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintPack;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRecovery;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

final class BlueprintTransfers {

    final Set<File> selected = new LinkedHashSet<>();
    private File[] archives;
    private File drop;
    private volatile File imported;
    private volatile boolean busy;
    private volatile String message = "";

    void refresh() {
        archives = new File(BlueprintIO.getBlueprintsDir(), "import")
                .listFiles(file -> file.isFile() && file.getName().endsWith(".zip"));
    }

    File poll() {
        if (drop == null) drop = BlueprintDrop.poll();
        if (busy || imported == null) return null;
        File ready = imported;
        imported = null;
        selected.clear();
        selected.add(ready);
        return ready;
    }

    static final float GAP = 4f;

    static int columns(float width) {
        int desired = (int) Math.ceil((width + GAP) / (160 + GAP));
        return Math.max(1, Math.min(desired, (int) ((width + GAP) / (80 + GAP))));
    }

    static float cellSize(float width, int count) {
        return Math.max(80, Math.min(160, (width + GAP) / count - GAP));
    }

    float height() {
        float base = (drop == null ? 3.3f : 4.7f) * ImGui.getFrameHeightWithSpacing();
        if (selected.size() == 1) base += ImGui.getFrameHeightWithSpacing();
        if (BlueprintRegistry.INSTANCE.pendingFiles() > 0) base += ImGui.getFrameHeightWithSpacing();
        if (message.isEmpty()) return base;
        float width = Math.max(80, ImGui.getContentRegionAvailX());
        return base + (float) Math.ceil(ImGui.calcTextSizeX(message) / width) * ImGui.getTextLineHeight();
    }

    void select(File file, boolean additive) {
        if (!additive) selected.clear();
        if (!selected.remove(file)) selected.add(file);
    }

    void toggleGroup(java.util.Collection<File> files) {
        if (selected.containsAll(files)) selected.removeAll(files);
        else selected.addAll(files);
    }

    void failure(Exception e) {
        Dimensium.logger.warn("Blueprint library operation failed", e);
        message = "!";
    }

    void renderActions(Runnable use) {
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
        var registry = BlueprintRegistry.INSTANCE;
        if (registry.pendingFiles() > 0) {
            ImGui.beginDisabled(busy || registry.isLoading());
            if (ImGui.smallButton(I18n.format("dimensium.shelf.loadNew", registry.pendingFiles())))
                registry.forceReload();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.shelf.loadHint"));
            ImGui.endDisabled();
        }
        if (selected.size() == 1) {
            ImGui.beginDisabled(busy);
            if (ImGui.smallButton(I18n.format("dimensium.shelf.use"))) use.run();
            ImGui.endDisabled();
            ImGui.sameLine();
        }
        ImGui.beginDisabled(busy || selected.isEmpty());
        if (ImGui.smallButton("ZIP (" + selected.size() + ")")) transfer(null);
        if (ImGui.isItemHovered()) ImGui.setTooltip(".minecraft/dimensium/blueprints/export");
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir")))
            EditorFiles.openLocal("dimensium/blueprints", true);
        ImGui.beginDisabled(busy);
        ImGui.setNextItemWidth(-1);
        if (ImGui.beginCombo("##import", I18n.format("dimensium.library.import"))) {
            if (ImGui.selectable(I18n.format("dimensium.library.pasteFiles")) && !BlueprintDrop.pasteFiles())
                message = I18n.format("dimensium.library.noFiles");
            ImGui.textDisabled(".minecraft/dimensium/blueprints/import");
            if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir") + "##incoming"))
                EditorFiles.openLocal("dimensium/blueprints/import", true);
            if (archives != null) for (File file : archives) if (ImGui.selectable(file.getName())) transfer(file);
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        if (selected.size() == 1) {
            ImGui.beginDisabled(busy);
            if (ImGui.smallButton(I18n.format("dimensium.library.repair")))
                repair(selected.iterator().next());
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.library.repair.hint"));
            ImGui.endDisabled();
        }
        ImGui.textWrapped(busy ? "..." : message);
    }

    private void repair(File file) {
        var source = BlueprintRecovery.capture(SelectionState.INSTANCE);
        if (source == null) {
            message = I18n.format("dimensium.library.repair.source");
            return;
        }
        String mismatch = I18n.format("dimensium.library.repair.mismatch");
        String saved = I18n.format("dimensium.library.repair.saved");
        busy = true;
        var worker = new Thread(
                () -> {
                    try {
                        String copy = source.saveCopy(file);
                        message = copy == null ? mismatch : saved + " " + copy;
                        if (copy != null) BlueprintRegistry.INSTANCE.forceReload();
                    } catch (Exception error) {
                        failure(error);
                    } finally {
                        busy = false;
                    }
                },
                "Dimensium-blueprint-repair");
        worker.setDaemon(true);
        worker.start();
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
                                ? ".minecraft/dimensium/blueprints/export/" + BlueprintPack.export(root, files)
                                : BlueprintPack.unpack(root, archive.toPath());
                        if (archive != null) BlueprintRegistry.INSTANCE.forceReload();
                        else EditorFiles.exported(root.resolve("export"));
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

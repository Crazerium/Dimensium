/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.editor.blueprint.ExportNames;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;

/** Single producer and one outstanding disk batch. No world reads or GL calls on worker threads. */
final class ObjStream {

    private final Path root;
    private final SelectionExport.Cursor cursor = new SelectionExport.Cursor();
    private final ObjTextures textures;
    private CompletableFuture<Void> tail = CompletableFuture.completedFuture(null);
    private Path folder;
    private boolean started;

    final boolean includeObj;

    ObjStream(Path root, ObjTextures textures, boolean includeObj) {
        this.includeObj = includeObj;
        this.root = root;
        this.textures = textures;
    }

    boolean ready() {
        var part = textures.batch;
        if (part.boxes.size() < 1024 && part.polygons.size() < 4096) return true;
        if (!tail.isDone()) return false;
        if (tail.isCompletedExceptionally()) {
            EditorWork.cancel();
            return false;
        }
        submit();
        return true;
    }

    boolean empty() {
        return !started && textures.batch.boxes.isEmpty() && textures.batch.polygons.isEmpty();
    }

    private void submit() {
        var part = textures.batch;
        textures.batch = new ObjBatch();
        started = true;
        // MiEx has already retained each model and its sprite IDs in the region.
        if (!includeObj) return;
        tail = tail.thenRunAsync(() -> {
            try {
                if (folder == null) folder = Files.createTempDirectory(Files.createDirectories(root), "selection-");
                try (var obj = Files.newBufferedWriter(
                                folder.resolve("selection.obj.part"),
                                StandardOpenOption.CREATE,
                                StandardOpenOption.APPEND);
                        var mtl = Files.newBufferedWriter(
                                folder.resolve("selection.mtl.part"),
                                StandardOpenOption.CREATE,
                                StandardOpenOption.APPEND)) {
                    SelectionExport.writeBatch(part.boxes, obj, mtl, part, cursor);
                    part.polygons(obj, cursor);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    CompletableFuture<Path> finish(java.util.Map<Integer, String> names, MiExExport region, ObjEntities entities) {
        submit();
        return tail.thenApplyAsync(unused -> {
                    try {
                        if (!includeObj) {
                            folder = Files.createTempDirectory(Files.createDirectories(root), "selection-");
                        } else {
                            try (var mtl = Files.newBufferedWriter(
                                            folder.resolve("selection.mtl.part"), StandardOpenOption.APPEND);
                                    var ids = Files.newBufferedWriter(folder.resolve("block-ids.json"))) {
                                if (cursor.anonymous.contains(0)) mtl.write("newmtl untextured\nKd 0.7 0.7 0.7\n");
                                textures.write(folder, mtl, cursor);
                                new com.google.gson.Gson().toJson(names, ids);
                            }
                            entities.write(folder);
                            Files.move(folder.resolve("selection.mtl.part"), folder.resolve("selection.mtl"));
                            Files.move(folder.resolve("selection.obj.part"), folder.resolve("selection.obj"));
                        }
                        String export = region == null ? null : ExportNames.availableStem(folder, "miex");
                        if (region != null) region.write(folder, export);
                        return region == null
                                ? ExportNames.publish(folder, "model", "")
                                : Files.move(folder, folder.resolveSibling(export));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .whenComplete((path, error) -> textures.close());
    }

    void abort() {
        tail.whenCompleteAsync((unused, error) -> {
            textures.close();
            if (error != null) github.thehighcruw.dimensium.Dimensium.logger.warn("OBJ batch failed", error);
            if (folder == null) return;
            try {
                Files.deleteIfExists(folder.resolve("selection.obj.part"));
                Files.deleteIfExists(folder.resolve("selection.mtl.part"));
                Files.deleteIfExists(folder);
            } catch (IOException ex) {
                github.thehighcruw.dimensium.Dimensium.logger.warn("Cannot clear incomplete OBJ", ex);
            }
        });
    }
}

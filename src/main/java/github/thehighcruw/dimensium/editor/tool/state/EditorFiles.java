/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

public final class EditorFiles {

    private EditorFiles() {}

    private static final Map<String, File> paths = new HashMap<>();

    public static synchronized File path(String relative, String legacy) {
        return paths.computeIfAbsent(relative, key -> {
            File game = Minecraft.getMinecraft().mcDataDir;
            File target = new File(game, "dimensium/" + key);
            File old = new File(game, legacy);
            try {
                migrate(old.toPath(), target.toPath());
                return target;
            } catch (IOException failure) {
                Dimensium.logger.warn("Cannot migrate {} to {}", old, target, failure);
                return old.exists() && !target.exists() ? old : target;
            }
        });
    }

    public static void openLocal(String relative, boolean directory) {
        open(new File(Minecraft.getMinecraft().mcDataDir, relative), directory);
    }

    public static void exported(Path directory) {
        if (DimensiumConfig.openAfterExport) open(directory.toFile(), true);
    }

    private static void open(File target, boolean directory) {
        java.awt.EventQueue.invokeLater(() -> {
            try {
                if (directory) Files.createDirectories(target.toPath());
                java.awt.Desktop.getDesktop().open(target);
            } catch (IOException | RuntimeException error) {
                Dimensium.logger.warn("Cannot open {}", target, error);
            }
        });
    }

    // Keep originals for older installations. Never resurrect files deleted after migration.
    static void migrate(Path old, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        if (!Files.exists(old) || Files.isSymbolicLink(old)) return;
        Path marker = target.resolveSibling("." + target.getFileName() + ".migrated");
        if (Files.exists(marker)) return;
        if (Files.isDirectory(old)) {
            try (var stream = Files.walk(old)) {
                var iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path from = iterator.next();
                    if (Files.isSymbolicLink(from)) continue;
                    Path dest = target.resolve(old.relativize(from));
                    if (Files.isDirectory(from)) Files.createDirectories(dest);
                    else if (Files.isRegularFile(from) && !Files.exists(dest)) Files.copy(from, dest);
                }
            } catch (java.io.UncheckedIOException error) {
                throw error.getCause();
            }
        } else if (!Files.exists(target)) Files.copy(old, target);
        Files.createFile(marker);
    }

    public static File layout() {
        return path("internals/layout.ini", "dimensium_layout.ini");
    }
}

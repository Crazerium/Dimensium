/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

/** Human-readable export names chosen from a fixed neutral vocabulary. */
public final class ExportNames {

    private static final String[] COLORS = {
        "amber", "blue", "copper", "golden", "jade", "mint", "olive", "pearl", "red", "silver", "sunny", "violet",
        "winter", "coral", "warm", "azure"
    };
    private static final String[] THINGS = {
        "arch", "bay", "bridge", "cloud", "dawn", "dune", "field", "hill", "island", "lake", "leaf", "moon", "oak",
        "pine", "river", "tower", "valley", "star", "grove", "peak", "sky", "stone", "garden", "harbor"
    };

    private ExportNames() {}

    private static String stem(String prefix) {
        var rng = ThreadLocalRandom.current();
        return prefix + "-" + COLORS[rng.nextInt(COLORS.length)] + "-" + THINGS[rng.nextInt(THINGS.length)];
    }

    public static Path publish(Path staging, String prefix, String suffix) throws IOException {
        String name = stem(prefix);
        for (int i = 0; i < 10000; i++) {
            Path target = staging.resolveSibling(name + (i == 0 ? "" : "-" + i) + suffix);
            try {
                return Files.move(staging, target);
            } catch (FileAlreadyExistsException used) {
                /* keep existing exports */
            }
        }
        throw new IOException("No free export filename");
    }

    public static String availableStem(Path staging, String prefix) throws IOException {
        for (int i = 0; i < 100; i++) {
            String name = stem(prefix);
            if (Files.notExists(staging.resolveSibling(name))) return name;
        }
        throw new IOException("No free export folder name");
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public final class BlueprintUsage {

    private static final Map<String, Long> uses = new HashMap<>();
    private static boolean loaded;
    private static long revision;

    public static long revision() {
        return revision;
    }

    private BlueprintUsage() {}

    private static Path file() {
        return BlueprintIO.getBlueprintsDir().toPath().resolveSibling("blueprint-usage.json");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path path = file();
            if (Files.exists(path))
                try (var in = Files.newBufferedReader(path)) {
                    Map<String, Long> saved = new Gson().fromJson(in, new TypeToken<Map<String, Long>>() {}.getType());
                    if (saved != null)
                        saved.forEach((k, v) -> {
                            if (v != null && v > 0) uses.put(k, v);
                        });
                }
        } catch (IOException | RuntimeException error) {
            Dimensium.logger.warn("Cannot read blueprint counts", error);
        }
    }

    public static long count(String name) {
        load();
        return uses.getOrDefault(name, 0L);
    }

    public static void record(String name) {
        if (name != null) record(java.util.Collections.singletonMap(name, 1L));
    }

    private static void record(Map<String, Long> delta) {
        if (delta.isEmpty()) return;
        load();
        revision++;
        delta.forEach((key, value) -> uses.merge(key, value, Long::sum));
        try {
            var target = file();
            Path temp = target.resolveSibling("blueprint-usage.json.tmp");
            try (var out = Files.newBufferedWriter(temp)) {
                new Gson().toJson(uses, out);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException error) {
            Dimensium.logger.warn("Cannot save blueprint counts", error);
        }
    }

    // Overlap, clipping and destination masks may remove every block of a stamp.
    public static final class Batch {

        private final Map<Long, Integer> owners = new HashMap<>();
        private final Map<Integer, String> names = new HashMap<>();

        public void begin(int instance, String name) {
            if (name != null && !name.isEmpty()) names.put(instance, name);
        }

        public void mark(int instance, long key) {
            if (names.containsKey(instance)) owners.put(key, instance);
            else owners.remove(key);
        }

        public Map<String, Long> counts(List<int[]> rows, boolean once) {
            var ids = new HashSet<Integer>();
            var result = new HashMap<String, Long>();
            for (var row : rows) {
                Integer id = owners.get(ChangeProposal.packKey(row[0], row[1], row[2]));
                if (id != null && ids.add(id)) result.merge(names.get(id), 1L, (a, b) -> once ? 1L : a + b);
            }
            return result;
        }

        public Runnable accepted(List<int[]> rows, boolean once) {
            var delta = counts(rows, once);
            return () -> record(delta);
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/** Local, optional library metadata. The stable filename stays valid in saved routes. */
public final class ReelCatalog {

    private static final Gson JSON = new Gson();
    private final Map<String, Info> entries = new HashMap<>();
    private final Path file;
    private static final int LIMIT = 2 * 1024 * 1024;

    public static final class Info {

        public final String key, title, folder, tags;
        public final int turn;

        public Info(String key, String title, String folder, String tags, int turn) {
            this.key = key;
            this.title = title.trim();
            this.folder = folder.trim();
            this.tags = tags.trim();
            this.turn = turn;
        }

        public boolean matches(String needle) {
            return (key + " " + title + " " + folder + " " + tags)
                    .toLowerCase(java.util.Locale.ROOT)
                    .contains(needle);
        }

        public String label() {
            return title.isEmpty() ? key : title;
        }

        private boolean valid() {
            return key != null
                    && key.matches("[a-zA-Z0-9_-]{1,48}(?:\\.branim\\.png)?")
                    && title != null
                    && title.length() <= 96
                    && folder != null
                    && folder.length() <= 96
                    && tags != null
                    && tags.length() <= 256
                    && turn >= 0
                    && turn < 4;
        }
    }

    public ReelCatalog(Path root) throws IOException {
        file = root.resolve("library").resolve("index.json");
        if (!Files.exists(file)) return;
        if (Files.size(file) > LIMIT || Files.isSymbolicLink(file)) throw new IOException("Invalid Block Reel index");
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Info[] rows = JSON.fromJson(reader, Info[].class);
            if (rows == null) throw new IOException("Missing Block Reel index");
            for (Info row : rows) {
                if (row == null || !row.valid()) throw new IOException("Invalid recording metadata");
                entries.put(row.key, row);
            }
        }
    }

    public Info get(String name) {
        Info info = entries.get(name);
        return info == null ? new Info(name, "", "", "", 0) : info;
    }

    public void update(Info value) throws IOException {
        if (!value.valid()) throw new IOException("Invalid recording metadata");
        var result = new HashMap<>(entries);
        result.put(value.key, value);
        var bytes = JSON.toJson(result.values()).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT) throw new IOException("Block Reel index exceeds 2 MiB");
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), "index-", ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            entries.put(value.key, value);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

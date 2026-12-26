/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;

/** Language overrides are scoped to this mod. The default continues to use the game's resource packs. */
public final class I18n {

    private static String loaded = "";
    private static final Map<String, String> labels = new LinkedHashMap<>();

    private I18n() {}

    private static File folder() {
        return new File(Minecraft.getMinecraft().mcDataDir, "config/dimensium/lang");
    }

    private static boolean valid(String name) {
        return name != null && name.matches("[a-zA-Z0-9_-]{1,48}");
    }

    static void exportDefaults(java.nio.file.Path directory) throws IOException {
        Files.createDirectories(directory);
        for (String code : new String[] {"en_US", "ru_RU"}) {
            var destination = directory.resolve(code + ".lang");
            if (Files.exists(destination)) continue;
            try (InputStream source = I18n.class.getResourceAsStream("/assets/dimensium/lang/" + code + ".lang")) {
                if (source != null) Files.copy(source, destination);
            }
        }
    }

    public static List<String> languages() {
        try {
            exportDefaults(folder().toPath());
        } catch (IOException e) {
            Dimensium.logger.warn("Cannot export language templates", e);
        }
        loaded = null;
        var available = new TreeSet<String>();
        available.add("en_US");
        available.add("ru_RU");
        String[] files = folder().list();
        if (files != null)
            for (String path : files) {
                if (path.endsWith(".lang") && valid(path.substring(0, path.length() - 5)))
                    available.add(path.substring(0, path.length() - 5));
            }
        List<String> result = new ArrayList<>(available);
        result.add(0, "");
        return result;
    }

    static void read(InputStream data, Map<String, String> target) throws IOException {
        if (data == null) return;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(data, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int separator = line.indexOf('=');
                if (separator < 1) continue;
                String key = line.substring(0, separator).trim();
                if (key.startsWith("dimensium.") || key.startsWith("key.dimensium."))
                    target.put(key, line.substring(separator + 1));
            }
        }
    }

    private static void load(String code) {
        loaded = code;
        labels.clear();
        if (!valid(code)) return;
        try {
            read(I18n.class.getResourceAsStream("/assets/dimensium/lang/en_US.lang"), labels);
            if (!code.equals("en_US"))
                read(I18n.class.getResourceAsStream("/assets/dimensium/lang/" + code + ".lang"), labels);
            File custom = new File(folder(), code + ".lang");
            if (custom.isFile()) read(Files.newInputStream(custom.toPath()), labels);
        } catch (IOException e) {
            Dimensium.logger.warn("Cannot load Dimensium language {}", code, e);
        }
    }

    public static String format(String key, Object... values) {
        String code = DimensiumConfig.editorLanguage;
        if (!code.equals(loaded)) load(code);
        String label = labels.get(key);
        if (label != null) {
            try {
                return values.length == 0 ? label : String.format(Locale.ROOT, label, values);
            } catch (java.util.IllegalFormatException ignored) {
                // A broken user translation should not interrupt rendering.
            }
        }
        return net.minecraft.client.resources.I18n.format(key, values);
    }
}

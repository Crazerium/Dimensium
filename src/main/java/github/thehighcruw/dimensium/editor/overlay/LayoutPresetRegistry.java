/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import imgui.ImGui;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@SideOnly(Side.CLIENT)
public final class LayoutPresetRegistry {

    public static final LayoutPresetRegistry INSTANCE = new LayoutPresetRegistry();

    private static File directory() {
        return EditorFiles.path("presets", "dimensium_presets");
    }

    private static final String EXT = ".ini";
    private static final String WINDOWS_MARKER = ";;DimensiumWindows;;";

    private String activePreset = null;

    private final LinkedHashMap<String, BooleanSupplier> getters = new LinkedHashMap<>();
    private final LinkedHashMap<String, Consumer<Boolean>> setters = new LinkedHashMap<>();
    private final LinkedHashMap<String, Boolean> defaults = new LinkedHashMap<>();

    private LayoutPresetRegistry() {}

    public void registerWindow(String key, BooleanSupplier getter, Consumer<Boolean> setter, boolean defaultOpen) {
        getters.put(key, getter);
        setters.put(key, setter);
        defaults.put(key, defaultOpen);
    }

    public void resetToDefaults() {
        for (Map.Entry<String, Boolean> e : defaults.entrySet()) {
            Consumer<Boolean> setter = setters.get(e.getKey());
            if (setter != null) setter.accept(e.getValue());
        }
    }

    public List<String> list() {
        File dir = directory();
        if (!dir.isDirectory()) return Collections.emptyList();
        List<String> names = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return Collections.emptyList();
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(EXT)) {
                names.add(f.getName().substring(0, f.getName().length() - EXT.length()));
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    public String getActive() {
        return activePreset;
    }

    public void clearActive() {
        activePreset = null;
    }

    public boolean transfer(boolean importing) {
        var dir = directory().toPath();
        var path = dir.resolve(importing ? "import" : "export");
        try {
            java.nio.file.Files.createDirectories(path);
            if (!importing) {
                String name = "layout-" + System.currentTimeMillis();
                saveTo(path.resolve(name + EXT).toFile());
                EditorFiles.exported(path);
                return true;
            }
            boolean any = false;
            try (var files = java.nio.file.Files.newDirectoryStream(path, "*.ini")) {
                for (var file : files) {
                    if (java.nio.file.Files.isSymbolicLink(file)
                            || !java.nio.file.Files.isRegularFile(file)
                            || java.nio.file.Files.size(file) > 1048576) continue;
                    var dest = dir.resolve(file.getFileName());
                    if (java.nio.file.Files.exists(dest)) continue;
                    var contents = readFile(file.toFile());
                    if (contents == null || !contents.contains(WINDOWS_MARKER)) continue;
                    java.nio.file.Files.copy(file, dest);
                    any = true;
                }
            }
            return any;
        } catch (IOException error) {
            Dimensium.logger.warn("Layout transfer failed", error);
            return false;
        }
    }

    public void save(String name) {
        File dir = directory();
        if (!dir.exists() && !dir.mkdirs()) {
            Dimensium.logger.error("Failed to create presets directory '{}'", dir.getAbsolutePath());
            return;
        }

        try {
            saveTo(new File(dir, name + EXT));
            activePreset = name;
        } catch (IOException e) {
            Dimensium.logger.error("Failed to save layout preset '{}'", name, e);
        }
    }

    private void saveTo(File target) throws IOException {
        StringBuilder sb = new StringBuilder(ImGui.saveIniSettingsToMemory());
        sb.append('\n').append(WINDOWS_MARKER).append('\n');
        for (Map.Entry<String, BooleanSupplier> e : getters.entrySet()) {
            sb.append(e.getKey())
                    .append('=')
                    .append(e.getValue().getAsBoolean())
                    .append('\n');
        }

        try (OutputStreamWriter fw = new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8)) {
            fw.write(sb.toString());
        }
    }

    public void load(String name) {
        File f = new File(directory(), name + EXT);
        if (!f.isFile()) return;
        String content = readFile(f);
        if (content == null) return;
        ImGui.loadIniSettingsFromMemory(content);
        applyWindowStates(content);
        activePreset = name;
    }

    public void rename(String oldName, String newName) {
        File from = new File(directory(), oldName + EXT);
        File to = new File(directory(), newName + EXT);
        if (!from.isFile() || to.exists()) return;
        boolean ok = from.renameTo(to);
        if (ok && oldName.equals(activePreset)) activePreset = newName;
    }

    public void delete(String name) {
        boolean ok = new File(directory(), name + EXT).delete();
        if (ok && name.equals(activePreset)) activePreset = null;
    }

    private void applyWindowStates(String content) {
        int idx = content.indexOf(WINDOWS_MARKER);
        if (idx < 0) return;
        String block = content.substring(idx + WINDOWS_MARKER.length());
        Properties props = new Properties();
        try {
            props.load(new StringReader(block));
        } catch (IOException e) {
            Dimensium.logger.error("Failed to parse window states from preset", e);
            return;
        }
        for (Map.Entry<String, Consumer<Boolean>> e : setters.entrySet()) {
            String val = props.getProperty(e.getKey());
            if (val != null) e.getValue().accept(Boolean.parseBoolean(val));
        }
    }

    private static String readFile(File f) {
        try (InputStreamReader fr = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            char[] buf = new char[(int) f.length()];
            int n = fr.read(buf);
            return new String(buf, 0, n);
        } catch (IOException e) {
            Dimensium.logger.error("Failed to read layout preset '{}'", f.getName(), e);
            return null;
        }
    }
}

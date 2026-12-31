/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import imgui.ImGui;
import imgui.ImGuiStyle;
import imgui.flag.ImGuiCol;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Theme assets are read only on selection or explicit refresh, before submitting a new frame. */
public final class EditorThemes {

    private EditorThemes() {}

    private static final String[] BUILTIN = {"Dimensium", "Forest", "Copper", "Midnight"};
    private static boolean dirty;
    private static String[] names;
    private static File active;

    private static File root() {
        return new File(Minecraft.getMinecraft().mcDataDir, "dimensium/themes");
    }

    private static boolean valid(File file) {
        return file.isDirectory()
                && !Files.isSymbolicLink(file.toPath())
                && !file.getName().contains("##");
    }

    private static void list() {
        var result = new java.util.ArrayList<>(Arrays.asList(BUILTIN));
        File[] files = root().listFiles(EditorThemes::valid);
        if (files != null) {
            Arrays.sort(files);
            for (var file : files) if (!result.contains(file.getName())) result.add(file.getName());
        }
        names = result.toArray(new String[0]);
    }

    static File icon(String key) {
        if (active == null) return null;
        File file = new File(active, key + ".png");
        return file.isFile() && !Files.isSymbolicLink(file.toPath()) ? file : null;
    }

    static boolean refresh() {
        if (!dirty) return false;
        dirty = false;
        ToolIconCache.INSTANCE.clear();
        return true;
    }

    static void apply(ImGuiStyle style) {
        active = null;
        String name = DimensiumConfig.editorTheme;
        if (name.equals("Dimensium")) return;
        int accent = 0x558bdd, bg = 0x10151e;
        if (name.equals("Forest")) {
            accent = 0x4ac29a;
            bg = 0x101d19;
        } else if (name.equals("Copper")) {
            accent = 0xec975a;
            bg = 0x211913;
        } else if (name.equals("Midnight")) {
            accent = 0x9f8cf7;
            bg = 0x121025;
        } else {
            File[] matches = root().listFiles(f -> valid(f) && f.getName().equals(name));
            if (matches == null || matches.length != 1) return;
            active = matches[0];
            var config = new File(active, "theme.properties").toPath();
            if (Files.isRegularFile(config) && !Files.isSymbolicLink(config)) {
                try (var input = Files.newInputStream(config)) {
                    if (Files.size(config) > 65536) throw new IOException("Theme settings file too large");
                    var p = new Properties();
                    p.load(input);
                    accent = rgb(p.getProperty("accent", "558bdd"));
                    bg = rgb(p.getProperty("background", "10151e"));
                    color(style, ImGuiCol.Text, rgb(p.getProperty("text", "ffffff")), 1f);
                } catch (IOException | IllegalArgumentException invalid) {
                    Dimensium.logger.warn("Invalid UI theme {}", name, invalid);
                }
            }
        }
        for (int index : new int[] {
            ImGuiCol.WindowBg, ImGuiCol.PopupBg, ImGuiCol.MenuBarBg, ImGuiCol.TitleBg, ImGuiCol.TitleBgActive
        }) color(style, index, bg, .98f);
        for (int index : new int[] {ImGuiCol.Button, ImGuiCol.Header, ImGuiCol.FrameBg, ImGuiCol.Tab})
            color(style, index, accent, .18f);
        for (int index :
                new int[] {ImGuiCol.ButtonHovered, ImGuiCol.HeaderHovered, ImGuiCol.FrameBgHovered, ImGuiCol.TabHovered
                }) color(style, index, accent, .4f);
        for (int index : new int[] {
            ImGuiCol.HeaderActive,
            ImGuiCol.ButtonActive,
            ImGuiCol.SliderGrab,
            ImGuiCol.SliderGrabActive,
            ImGuiCol.CheckMark,
            ImGuiCol.TabActive,
            ImGuiCol.ScrollbarGrabActive,
            ImGuiCol.FrameBgActive
        }) color(style, index, accent, .86f);
    }

    static int rgb(String value) {
        if (!value.matches("#?[a-fA-F0-9]{6}")) throw new IllegalArgumentException("Expected RRGGBB");
        return Integer.parseInt(value.replace("#", ""), 16);
    }

    private static void color(ImGuiStyle style, int index, int rgb, float alpha) {
        style.setColor(index, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    public static boolean settings() {
        if (!ImGui.collapsingHeader(I18n.format("dimensium.theme.title"))) return false;
        if (names == null) list();
        boolean changed = false;
        if (ImGui.beginCombo("##theme", DimensiumConfig.editorTheme)) {
            for (var name : names)
                if (ImGui.selectable(name, name.equals(DimensiumConfig.editorTheme))) {
                    DimensiumConfig.editorTheme = name;
                    dirty = changed = true;
                }
            ImGui.endCombo();
        }
        if (ImGui.button(I18n.format("dimensium.theme.folder"))) EditorFiles.openLocal("dimensium/themes", true);
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.theme.refresh"))) {
            list();
            dirty = true;
        }
        ImGui.textWrapped(I18n.format("dimensium.theme.help"));
        float size = ImGui.getFontSize() * 1.6f;
        int i = 0;
        for (var tool : Tool.values()) {
            int id = ToolIconCache.INSTANCE.getTexture(tool);
            if (id <= 0) continue;
            if (i++ % 8 != 0) ImGui.sameLine();
            ImGui.image(id, size, size, 0, 0, 1, 1);
            if (ImGui.isItemHovered()) ImGui.setTooltip(tool.name().toLowerCase(java.util.Locale.ROOT) + ".png");
        }
        return changed;
    }
}

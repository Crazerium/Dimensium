/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import com.google.gson.Gson;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import imgui.ImGui;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/** Named RGB swatches kept separately from block palettes. */
final class ColourLibrary {

    static final class Group {

        String name, folder, tags;
        List<Integer> colors = new ArrayList<>();

        Group(String name, String folder, String tags) {
            this.name = name;
            this.folder = folder;
            this.tags = tags;
        }

        String label() {
            return folder.isEmpty() ? name : folder + " / " + name;
        }

        boolean matches(String filter) {
            return (label() + " " + tags)
                    .toLowerCase(Locale.ROOT)
                    .contains(filter.trim().toLowerCase(Locale.ROOT));
        }
    }

    private final ImString search = new ImString(256),
            name = new ImString(256),
            folder = new ImString(256),
            tags = new ImString(512);
    private final List<Group> groups = new ArrayList<>();
    private boolean loaded, failed;
    private Group selected;

    static List<Group> read(Path file) throws IOException {
        if (!Files.exists(file)) return new ArrayList<>();
        if (Files.size(file) > 4194304) throw new IOException("RGB library too large");
        try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Group[] entries = new Gson().fromJson(in, Group[].class);
            if (entries == null || entries.length > 512) throw new IOException("Invalid RGB library");
            for (Group group : entries) {
                if (group == null
                        || group.name == null
                        || group.tags == null
                        || group.folder == null
                        || group.colors == null
                        || group.colors.size() > 256
                        || group.colors.stream().anyMatch(c -> c == null || c < 0 || c > 0xffffff))
                    throw new IOException("Invalid RGB group");
            }
            return Arrays.asList(entries);
        }
    }

    static void write(Path file, List<Group> groups) throws IOException {
        var dir = Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(dir, "swatches-", ".tmp");
        try {
            try (var out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                new Gson().toJson(groups, out);
            }
            if (Files.size(temp) > 4194304) throw new IOException("RGB library too large");
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void select(Group group) {
        selected = group;
        name.set(group == null ? "" : group.name);
        folder.set(group == null ? "" : group.folder);
        tags.set(group == null ? "" : group.tags);
    }

    private void field(String id, String key, ImString value) {
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint(id, I18n.format("dimensium." + key), value);
    }

    private boolean details(ColourControls picker) {
        field("##rgbName", "palette.name", name);
        field("##rgbFolder", "library.folder", folder);
        field("##rgbTags", "library.tags", tags);
        if (ImGui.button(I18n.format("dimensium.swatch.new"))) select(null);
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.library.save"))
                && !name.get().trim().isEmpty()) {
            if (selected == null) {
                if (groups.size() >= 512) return false;
                selected = new Group("", "", "");
                selected.colors.add(picker.rgb());
                groups.add(selected);
            }
            selected.name = name.get().trim();
            selected.folder = folder.get().trim();
            selected.tags = tags.get().trim();
            groups.sort(Comparator.comparing(Group::label, String.CASE_INSENSITIVE_ORDER));
            return true;
        }
        if (selected == null) return false;
        ImGui.sameLine();
        if (ImGui.button(String.format("+ #%06X", picker.rgb()))
                && selected.colors.size() < 256
                && !selected.colors.contains(picker.rgb())) return selected.colors.add(picker.rgb());
        return false;
    }

    private boolean swatches(ColourControls picker, Group group) {
        boolean changed = false;
        String label = group.label();
        ImGuiManager.INSTANCE.requestGlyphs(label + " " + group.tags);
        if (ImGui.selectable(label + "###group", selected == group)) select(group);
        if (!group.tags.isEmpty() && ImGui.isItemHovered()) ImGui.setTooltip(group.tags);
        int columns = Math.max(1, (int) (ImGui.getContentRegionAvailX()
                / (ImGui.getFrameHeight() + ImGui.getStyle().getItemSpacingX())));
        for (int i = 0; i < group.colors.size(); i++) {
            int rgb = group.colors.get(i);
            if (i % columns != 0) ImGui.sameLine();
            if (ImGui.colorButton("##swatch" + i, (rgb >> 16) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1))
                picker.set(rgb);
            if (ImGui.isItemClicked(1)) {
                group.colors.remove(i);
                changed = true;
                break;
            }
        }
        if (group == selected
                && group.colors.isEmpty()
                && ImGui.smallButton(I18n.format("dimensium.palette.delete_category"))) {
            groups.remove(group);
            select(null);
            changed = true;
        }
        return changed;
    }

    void render(ColourControls picker) {
        if (!ImGui.collapsingHeader(I18n.format("dimensium.swatch.title"))) return;
        if (failed) {
            ImGui.textWrapped(I18n.format("dimensium.swatch.error"));
            return;
        }
        var file = Minecraft.getMinecraft().mcDataDir.toPath().resolve("dimensium/palettes/colors.json");
        try {
            if (!loaded) {
                groups.addAll(read(file));
                loaded = true;
            }
            boolean changed = details(picker);
            field("##rgbSearch", "palette.find", search);
            ImGui.textWrapped(I18n.format("dimensium.swatch.hint"));
            if (ImGui.beginChild("##savedRgb", 17 * ImGui.getFontSize(), 7 * ImGui.getFontSize(), true)) {
                for (int i = 0; i < groups.size(); i++) {
                    var group = groups.get(i);
                    if (!group.matches(search.get())) continue;
                    ImGui.pushID(i);
                    boolean edited = swatches(picker, group);
                    ImGui.popID();
                    if (edited) {
                        changed = true;
                        break;
                    }
                }
            }
            ImGui.endChild();
            if (changed) write(file, groups);
        } catch (IOException | com.google.gson.JsonParseException error) {
            failed = true;
            Dimensium.logger.warn("Cannot read or save RGB library {}", file, error);
        }
    }
}

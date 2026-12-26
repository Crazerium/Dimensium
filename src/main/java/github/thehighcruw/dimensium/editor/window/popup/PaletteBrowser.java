/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.painting.painter.PainterToolState;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry.PaletteCategory;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.shared.InputHandler;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.item.ItemStack;

/** The palette editor and weighted painting tools share the same named categories. */
public final class PaletteBrowser {

    public static final PaletteBrowser INSTANCE = new PaletteBrowser();
    private static final String ID = "palette_browser";
    private final ImString search = new ImString(256);
    private final ImString name = new ImString(256);
    private final LibraryCompletion tagEdit = new LibraryCompletion(), folderEdit = new LibraryCompletion();
    private final PaletteItems entries = new PaletteItems();
    private boolean pending;
    private boolean failed;
    private PaletteState source;
    private Consumer<PaletteCategory> load;

    private final java.util.Set<PaletteCategory> marked = new java.util.LinkedHashSet<>();
    private final ImString folder = new ImString(1024), tags = new ImString(4096);
    private String filter = "", result = "";
    private PaletteCategory removing;

    private void updateMarked(PaletteCategory cat) {
        entries.reset();
        if (!marked.remove(cat)) marked.add(cat);
        removing = null;
        failed = false;
        PaletteCategory single = marked.size() == 1 ? marked.iterator().next() : null;
        name.set(single == null ? "" : single.name);
        folder.set(single == null ? "" : single.folder);
        tags.set(single == null ? "" : single.tags);
    }

    private void merge(PaletteRegistry registry) {
        var combined = new PaletteState();
        StringBuilder base = new StringBuilder();
        for (var item : marked) {
            if (base.length() < 80) {
                if (base.length() > 0) base.append(" + ");
                base.append(
                        item.name,
                        0,
                        item.name.offsetByCodePoints(0, Math.min(5, item.name.codePointCount(0, item.name.length()))));
            }
            for (int i = 0; i < item.blocks.size(); i++) {
                combined.palette.add(item.blocks.get(i).copy());
                combined.paletteWeights.add(item.weight(i));
            }
        }
        String title = base.toString();
        int n = 2;
        java.util.Set<String> used = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var item : registry.getCategories()) used.add(item.name);
        while (used.contains(title)) title = base + " " + n++;
        if (!registry.storePalette(title, combined)) {
            result = I18n.format("dimensium.palette.failed");
            return;
        }
        marked.clear();
        updateMarked(registry.getCategories().get(registry.getCategories().size() - 1));
    }

    private void transfers(PaletteRegistry registry) {
        boolean empty = marked.isEmpty();
        ImGui.beginDisabled(empty);
        boolean export = ImGui.button(I18n.format("dimensium.library.export"));
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))
            ImGui.setTooltip(I18n.format("dimensium.palette.mark"));
        ImGui.sameLine();
        boolean all = ImGui.button(I18n.format("dimensium.palette.all"));
        ImGui.sameLine();
        boolean importing = ImGui.button(I18n.format("dimensium.library.import"));
        if (export || all || importing) {
            int n = registry.transfer(importing, all ? registry.getCategories() : marked);
            result = I18n.format("dimensium.palette.count", n);
        }
        ImGui.sameLine();
        ImGui.textDisabled(result);
        ImGui.textDisabled(".minecraft/dimensium/palettes/{import,export}/*.palette");
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir")))
            EditorFiles.openLocal("dimensium/palettes", true);
    }

    private int requestedInput = -1;
    private final LibraryCompletion plainInput = new LibraryCompletion();

    private void focusInput(int index) {
        if (requestedInput == index) {
            ImGui.setKeyboardFocusHere();
            requestedInput = -1;
        }
    }

    private void advanceInput(int index) {
        if (ImGui.isItemActive() && InputHandler.isCtrlDown() && ImGui.isKeyPressed(ImGuiKey.Tab)) {
            int fields = marked.size() == 1 ? 4 : marked.isEmpty() ? 2 : 1;
            requestedInput = Math.floorMod(index + (ImGui.getIO().getKeyShift() ? -1 : 1), fields);
        }
    }

    private void edit(PaletteCategory cat, PaletteRegistry registry) {
        focusInput(0);
        ImGui.setNextItemWidth(-1);
        boolean submit = plainInput.input(
                "##rename",
                I18n.format("dimensium.palette.name"),
                name,
                java.util.Collections.emptyList(),
                false,
                true);
        advanceInput(0);
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * .4f);
        var names = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        var availableTags = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (var entry : registry.getCategories()) {
            names.add(entry.folder);
            for (String option : entry.tags.split(",")) availableTags.add(option.trim());
        }
        focusInput(1);
        submit |= folderEdit.input("##folder", I18n.format("dimensium.library.folder"), folder, names, false, true);
        ImGui.sameLine();
        ImGui.setNextItemWidth(-1);
        advanceInput(1);
        focusInput(2);
        submit |= tagEdit.input("##tags", I18n.format("dimensium.library.tags"), tags, availableTags, true, true);
        advanceInput(2);
        ImGuiManager.INSTANCE.requestGlyphs(name.get() + folder.get() + tags.get());
        if (ImGui.button(I18n.format("dimensium.library.save")) || submit) {
            failed = !registry.update(
                    cat, name.get().trim(), folder.get().trim(), tags.get().trim());
            if (!failed) updateMarked(cat);
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format(removing == cat ? "dimensium.library.confirm" : "dimensium.library.delete"))) {
            if (removing == cat) {
                registry.removeCategory(registry.getCategories().indexOf(cat));
                updateMarked(cat);
            } else removing = cat;
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.palette.unmark"))) updateMarked(cat);
        if (failed) ImGui.textWrapped(I18n.format("dimensium.palette.failed"));
    }

    private PaletteBrowser() {}

    public void openForPainter() {
        open(PaletteState.INSTANCE, category -> {
            category.applyTo(PaletteState.INSTANCE);
            PainterToolState.INSTANCE.selectPalette(true);
        });
    }

    public void open(PaletteState palette) {
        open(palette, category -> category.applyTo(palette));
    }

    public void open(PaletteState palette, Consumer<PaletteCategory> callback) {
        entries.close();
        source = palette;
        marked.clear();
        requestedInput = -1;
        filter = result = "";
        removing = null;
        load = callback;
        name.set("");
        search.set("");
        pending = true;
        failed = false;
    }

    public boolean isOpen() {
        return source != null;
    }

    public void close() {
        entries.close();
        source = null;
        load = null;
        pending = false;
    }

    public void renderImGui() {
        if (!isOpen()) return;
        if (pending) {
            ImGui.openPopup(ID);
            pending = false;
        }
        float unit = ImGui.getFontSize();
        ImGui.setNextWindowSize(
                Math.min(42 * unit, ImGui.getIO().getDisplaySizeX() - 12),
                Math.min(33 * unit, ImGui.getIO().getDisplaySizeY() - 12));
        if (!ImGui.beginPopupModal(I18n.format("dimensium.palette.browse") + "###" + ID, ImGuiWindowFlags.NoResize)) {
            close();
            return;
        }

        boolean done = ImGui.isKeyPressed(ImGuiKey.Escape)
                || (ImGui.isMouseClicked(1)
                        && (ImGui.getMousePosX() < ImGui.getWindowPosX()
                                || ImGui.getMousePosY() < ImGui.getWindowPosY()
                                || ImGui.getMousePosX() > ImGui.getWindowPosX() + ImGui.getWindowWidth()
                                || ImGui.getMousePosY() > ImGui.getWindowPosY() + ImGui.getWindowHeight()));
        ImGui.setNextItemWidth(-1);
        int searchIndex = marked.size() == 1 ? 3 : marked.isEmpty() ? 1 : 0;
        focusInput(searchIndex);
        if (plainInput.input(
                "##find",
                I18n.format("dimensium.palette.find"),
                search,
                java.util.Collections.emptyList(),
                false,
                false)) ImGuiManager.INSTANCE.requestGlyphs(search.get());
        advanceInput(searchIndex);
        String query = search.get().trim().toLowerCase(Locale.ROOT);
        PaletteRegistry registry = PaletteRegistry.INSTANCE;
        List<PaletteCategory> categories = registry.getCategories();
        PaletteCategory selected = null;
        int shown = 0;
        var cloud = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        var folders = new java.util.TreeMap<String, List<PaletteCategory>>(String.CASE_INSENSITIVE_ORDER);
        for (var item : categories) {
            if (item.blocks.isEmpty() && !marked.contains(item) && item.name.isEmpty()) continue;
            boolean found = filter.isEmpty();
            for (String token : item.tags.split(",")) {
                String tag = token.trim();
                if (tag.isEmpty()) continue;
                cloud.add(tag);
                if (tag.equalsIgnoreCase(filter)) found = true;
            }
            if (found
                    && (item.name + " " + item.folder + " " + item.tags)
                            .toLowerCase(Locale.ROOT)
                            .contains(query))
                folders.computeIfAbsent(item.folder, key -> new java.util.ArrayList<>())
                        .add(item);
        }
        if (!cloud.isEmpty()) {
            ImGui.beginChild(
                    "##paletteTags",
                    0,
                    ImGui.getFrameHeightWithSpacing() * 2,
                    false,
                    ImGuiWindowFlags.HorizontalScrollbar);
            if (ImGui.isWindowHovered())
                ImGui.setScrollX(ImGui.getScrollX() - ImGui.getIO().getMouseWheel() * ImGui.getFontSize() * 3);
            boolean first = true;
            for (String tag : cloud) {
                if (!first) ImGui.sameLine();
                first = false;
                ImGuiManager.INSTANCE.requestGlyphs(tag);
                if (ImGui.smallButton((tag.equalsIgnoreCase(filter) ? "* " : "") + tag + "##cloud" + tag))
                    filter = tag.equalsIgnoreCase(filter) ? "" : tag;
            }
            ImGui.endChild();
        }
        ImGui.beginChild(
                "##saved_palettes", 0, -ImGui.getFrameHeightWithSpacing() * (marked.size() == 1 ? 8.6f : 6.3f), true);
        for (var group : folders.entrySet()) {
            if (!group.getKey().isEmpty()) {
                ImGuiManager.INSTANCE.requestGlyphs(group.getKey());
                if (filter.isEmpty() && query.isEmpty()) {
                    if (!ImGui.collapsingHeader(group.getKey() + "##paletteFolder")) continue;
                } else ImGui.textUnformatted(group.getKey());
            }
            for (var cat : group.getValue()) {
                int i = shown++;
                float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
                float end = x + ImGui.getContentRegionAvailX();
                if (marked.contains(cat))
                    ImGui.getWindowDrawList().addRectFilled(x, y, end, y + ImGui.getFrameHeight(), 0x6634baff);
                ImGuiManager.INSTANCE.requestGlyphs(cat.name);
                ImGui.beginDisabled(cat.blocks.isEmpty());
                if (ImGui.button(I18n.format("dimensium.palette.use") + "##use" + i)) selected = cat;
                ImGui.endDisabled();
                ImGui.sameLine();
                ImGui.textUnformatted(cat.name + " (" + cat.blocks.size() + ") " + cat.tags);
                boolean grid = marked.size() == 1 && marked.contains(cat);
                float rowEnd = ImGui.getCursorScreenPosY();
                if (grid)
                    entries.grid(
                            cat, unit * .8f, Math.max(1, (int) (ImGui.getContentRegionAvailX() / (unit * 1.6f + 15))));
                else if (!cat.blocks.isEmpty()) {
                    float size = unit * 0.8f;
                    int count = Math.min(
                            cat.blocks.size(),
                            Math.max(1, (int) (ImGui.getContentRegionAvailX() / (size * 2 + 5)) - 1));
                    for (int j = 0; j < count; j++) {
                        if (j > 0) ImGui.sameLine(0, 5);
                        ItemStack stack = cat.blocks.get(j);
                        DeferredItemRender.placeDummy(stack, size);
                        if (ImGui.isItemHovered())
                            ImGui.setTooltip(stack.getDisplayName() + " (" + cat.weight(j) + ")");
                    }
                    if (count < cat.blocks.size()) {
                        ImGui.sameLine();
                        ImGui.textDisabled("+" + (cat.blocks.size() - count));
                    }
                }
                if (ImGui.isMouseClicked(0)
                        && selected == null
                        && ImGui.isWindowHovered()
                        && ImGui.getMousePosX() >= x
                        && ImGui.getMousePosX() <= end
                        && ImGui.getMousePosY() >= y
                        && ImGui.getMousePosY() < (grid ? rowEnd : ImGui.getCursorScreenPosY())) {
                    if (!InputHandler.isCtrlDown()) marked.clear();
                    updateMarked(cat);
                }
                ImGui.separator();
            }
        }
        if (shown == 0) ImGui.textWrapped(I18n.format("dimensium.palette.empty"));
        ImGui.endChild();

        if (selected != null && !done) {
            registry.used(selected);
            load.accept(selected);
            done = true;
        }
        if (marked.size() == 1) {
            var item = marked.iterator().next();
            edit(item, registry);
            if (marked.contains(item)) entries.actions(item);
        } else if (!marked.isEmpty()) {
            ImGui.text(I18n.format("dimensium.palette.count", marked.size()));
            if (ImGui.button(I18n.format("dimensium.palette.combine"))) merge(registry);
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.palette.unmark"))) {
                marked.clear();
                name.set("");
            }
        } else {
            ImGui.setNextItemWidth(-1);
            focusInput(0);
            if (plainInput.input(
                    "##name",
                    I18n.format("dimensium.palette.name"),
                    name,
                    java.util.Collections.emptyList(),
                    false,
                    false)) {
                ImGuiManager.INSTANCE.requestGlyphs(name.get());
                failed = false;
            }
            advanceInput(0);
            boolean submit =
                    (ImGui.isItemActive() || ImGui.isItemDeactivated()) && CreateBlueprintPopup.submitPressed();
            String title = name.get().trim();
            boolean duplicate = categories.stream().anyMatch(cat -> cat.name.equalsIgnoreCase(title));
            boolean canSave = !title.isEmpty() && !duplicate && !source.palette.isEmpty();
            ImGui.beginDisabled(!canSave);
            if ((ImGui.button(I18n.format("dimensium.palette.store", source.palette.size())) || submit)
                    && canSave
                    && !done) {
                failed = !registry.storePalette(title, source);
                done = !failed;
            }
            ImGui.endDisabled();
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.settings.close"))) done = true;
            if (failed || duplicate)
                ImGui.textWrapped(I18n.format(failed ? "dimensium.palette.failed" : "dimensium.palette.duplicate"));
        }
        ImGui.separator();
        transfers(registry);
        if (done) {
            close();
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }
}

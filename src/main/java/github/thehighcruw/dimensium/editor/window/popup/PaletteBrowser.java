/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.painting.painter.PainterToolState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry.PaletteCategory;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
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
    private boolean pending;
    private boolean failed;
    private PaletteState source;
    private Consumer<PaletteCategory> load;

    private PaletteBrowser() {}

    public void openForPainter() {
        open(PaletteState.INSTANCE, category -> {
            category.applyTo(PaletteState.INSTANCE);
            PainterToolState.INSTANCE.usePalette = true;
        });
    }

    public void open(PaletteState palette) {
        open(palette, category -> category.applyTo(palette));
    }

    public void open(PaletteState palette, Consumer<PaletteCategory> callback) {
        source = palette;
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
                Math.min(34 * unit, ImGui.getIO().getDisplaySizeX() - 12),
                Math.min(24 * unit, ImGui.getIO().getDisplaySizeY() - 12));
        if (!ImGui.beginPopupModal(I18n.format("dimensium.palette.browse") + "###" + ID, ImGuiWindowFlags.NoResize)) {
            close();
            return;
        }

        boolean done = ImGui.isKeyPressed(ImGuiKey.Escape);
        ImGui.setNextItemWidth(-1);
        if (ImGui.inputTextWithHint("##find", I18n.format("dimensium.palette.find"), search))
            ImGuiManager.INSTANCE.requestGlyphs(search.get());
        String query = search.get().trim().toLowerCase(Locale.ROOT);
        PaletteRegistry registry = PaletteRegistry.INSTANCE;
        List<PaletteCategory> categories = registry.getCategories();
        PaletteCategory selected = null;
        int shown = 0;
        ImGui.beginChild("##saved_palettes", 0, -ImGui.getFrameHeightWithSpacing() * 3.2f, true);
        for (int i = 0; i < categories.size(); i++) {
            PaletteCategory cat = categories.get(i);
            if (!cat.name.toLowerCase(Locale.ROOT).contains(query)) continue;
            shown++;
            ImGuiManager.INSTANCE.requestGlyphs(cat.name);
            ImGui.beginDisabled(cat.blocks.isEmpty());
            if (ImGui.button(I18n.format("dimensium.palette.use") + "##use" + i)) selected = cat;
            ImGui.endDisabled();
            ImGui.sameLine();
            ImGui.textUnformatted(cat.name + " (" + cat.blocks.size() + ")");
            if (!cat.blocks.isEmpty()) {
                float size = unit * 0.8f;
                int count = Math.min(
                        cat.blocks.size(), Math.max(1, (int) (ImGui.getContentRegionAvailX() / (size * 2 + 5)) - 1));
                for (int j = 0; j < count; j++) {
                    if (j > 0) ImGui.sameLine(0, 5);
                    ItemStack stack = cat.blocks.get(j);
                    DeferredItemRender.placeDummy(stack, size);
                    if (ImGui.isItemHovered()) ImGui.setTooltip(stack.getDisplayName() + " (" + cat.weight(j) + ")");
                }
                if (count < cat.blocks.size()) {
                    ImGui.sameLine();
                    ImGui.textDisabled("+" + (cat.blocks.size() - count));
                }
            }
            ImGui.separator();
        }
        if (shown == 0) ImGui.textWrapped(I18n.format("dimensium.palette.empty"));
        ImGui.endChild();

        if (selected != null && !done) {
            load.accept(selected);
            done = true;
        }
        ImGui.setNextItemWidth(-1);
        if (ImGui.inputTextWithHint("##name", I18n.format("dimensium.palette.name"), name)) {
            ImGuiManager.INSTANCE.requestGlyphs(name.get());
            failed = false;
        }
        boolean submit = (ImGui.isItemActive() || ImGui.isItemDeactivated()) && CreateBlueprintPopup.submitPressed();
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
        if (done) {
            close();
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }
}

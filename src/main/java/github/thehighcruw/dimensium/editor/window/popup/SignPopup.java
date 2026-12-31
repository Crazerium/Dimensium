/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.editor.clipboard.BlockPatterns;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import imgui.type.ImString;
import net.minecraft.item.ItemStack;

public final class SignPopup {

    public static final SignPopup INSTANCE = new SignPopup();
    private final ImString text = new ImString(1024);
    private final int[] height = {12};
    private boolean bold, stairs, palette, open, failed, pending;

    private SignPopup() {}

    private ItemStack block;
    private boolean picking;
    private PaletteRegistry.PaletteCategory selected;
    private java.lang.ref.WeakReference<Object> last = new java.lang.ref.WeakReference<>(null);
    private String previewKey;
    private java.awt.image.BufferedImage preview;
    private github.thehighcruw.dimensium.tool.ChangeProposal live;
    private long due;
    private boolean inWorld = true;
    private PaletteRegistry.PaletteCategory shownCategory;

    public github.thehighcruw.dimensium.tool.ChangeProposal live() {
        return open && !ClipboardPlacementState.INSTANCE.active ? live : null;
    }

    private PaletteState colors() {
        if (!palette) return null;
        if (selected == null) return PaletteState.INSTANCE;
        var colors = new PaletteState();
        selected.applyTo(colors);
        return colors;
    }

    private void invalidate() {
        live = null;
        due = System.nanoTime() + 125_000_000L;
        failed = false;
    }

    private void renderLive() {
        if (ImGui.checkbox(I18n.format("dimensium.sign.live"), inWorld)) {
            inWorld = !inWorld;
            invalidate();
        }
        if (!inWorld || preview == null) return;
        if ((long) preview.getWidth() * preview.getHeight() > 4L * BlockPatterns.LIVE_TEXT_CELLS) {
            ImGui.textWrapped(I18n.format("dimensium.sign.large", BlockPatterns.LIVE_TEXT_CELLS));
            return;
        }
        if (due != 0 && System.nanoTime() >= due) {
            due = 0;
            live = BlockPatterns.signPreview(preview, stairs, colors(), block);
        }
    }

    public void cancelPlacement() {
        if (last.get() != null && last.get() == ClipboardPlacementState.INSTANCE.offsets) open();
        last.clear();
    }

    private void swatches() {
        if (!palette) {
            if (block == null) block = SelectedBlockState.INSTANCE.selectedBlock;
            String name = block == null ? I18n.format("dimensium.sign.pick") : block.getDisplayName();
            if (ImGui.button(name + "###textBlock")) {
                OverlayRenderer.picker.open(next -> block = next, block);
                close();
                picking = true;
            }
            return;
        }
        var list = PaletteRegistry.INSTANCE.getCategories();
        if (!list.contains(selected)) selected = null;
        var current = I18n.format("dimensium.sign.current");
        if (ImGui.beginCombo("##textPalette", selected == null ? current : selected.name)) {
            if (ImGui.selectable(current, selected == null)) selected = null;
            for (var cat : list)
                if (!cat.blocks.isEmpty() && ImGui.selectable(cat.name, cat == selected)) selected = cat;
            ImGui.endCombo();
        }
    }

    private void renderSample() {
        String key = height[0] + ":" + bold + ":" + text.get();
        if (!key.equals(previewKey)) {
            invalidate();
            previewKey = key;
            preview = BlockPatterns.raster(text.get(), height[0], bold);
        }
        if (preview == null) return;
        float w = 22 * ImGui.getFontSize();
        float unit = Math.min(w / preview.getWidth(), 6 * ImGui.getFontSize() / preview.getHeight());
        float h = preview.getHeight() * unit;
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + w, y + h, 0xff171717);
        int stride = Math.max(1, (int) (1 / unit));
        for (int j = 0; j < preview.getHeight(); j += stride) {
            int start = -1;
            for (int i = 0; i < preview.getWidth() + stride; i += stride) {
                boolean ink = i < preview.getWidth() && (preview.getRGB(i, j) & 255) > 0;
                if (ink && start == -1) start = i;
                if (!ink && start >= 0) {
                    draw.addRectFilled(
                            x + start * unit,
                            y + j * unit,
                            x + Math.min(i, preview.getWidth()) * unit,
                            y + (j + stride) * unit,
                            0xffffffff);
                    start = -1;
                }
            }
        }
        ImGui.dummy(w, h);
        ImGui.text(preview.getWidth() / 2 + " × " + preview.getHeight() / 2);
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = pending = true;
        invalidate();
        failed = false;
    }

    public void close() {
        open = pending = picking = false;
        live = null;
    }

    public void render() {
        if (picking && !OverlayRenderer.picker.isOpen()) {
            picking = false;
            open();
        }
        if (!open) return;
        String title = I18n.format("dimensium.sign.title") + "###dimensium_sign";
        if (pending) {
            ImGui.openPopup(title);
            pending = false;
        }
        if (!ImGui.beginPopupModal(title, imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            close();
            return;
        }
        ImGui.setNextItemWidth(22 * ImGui.getFontSize());
        if (ImGui.inputText("##caption", text)) ImGuiManager.INSTANCE.requestGlyphs(text.get());
        EditorSlider.sliderInt(I18n.format("dimensium.image.height"), height, 2, 256);
        if (ImGui.checkbox(I18n.format("dimensium.sign.bold"), bold)) bold = !bold;
        if (ImGui.checkbox(I18n.format("dimensium.sign.steps"), stairs)) {
            stairs = !stairs;
            invalidate();
        }
        if (ImGui.checkbox(I18n.format("dimensium.ui.painter.palette"), palette)) {
            palette = !palette;
            invalidate();
        }
        swatches();
        if (shownCategory != selected) {
            shownCategory = selected;
            invalidate();
        }
        renderSample();
        renderLive();
        if (failed) ImGui.textWrapped(I18n.format("dimensium.sign.limit", BlockPatterns.MAX_TEXT_CELLS));
        if (ImGui.button(I18n.format("dimensium.model.preview"))) {
            failed = !BlockPatterns.sign(text.get(), height[0], bold, stairs, colors(), block);
            if (!failed) {
                last = new java.lang.ref.WeakReference<>(ClipboardPlacementState.INSTANCE.offsets);
                close();
            }
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.settings.close")) || ImGui.isKeyPressed(ImGuiKey.Escape, false))
            close();
        if (!open) ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }
}

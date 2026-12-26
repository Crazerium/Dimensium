/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.editor.clipboard.BlockPatterns;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import imgui.type.ImString;

public final class SignPopup {

    public static final SignPopup INSTANCE = new SignPopup();
    private final ImString text = new ImString(1024);
    private final int[] height = {12};
    private boolean bold, stairs, palette, open, failed, pending;

    private SignPopup() {}

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = pending = true;
        failed = false;
    }

    public void close() {
        open = pending = false;
    }

    public void render() {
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
        EditorSlider.sliderInt(I18n.format("dimensium.image.height"), height, 2, 128);
        if (ImGui.checkbox(I18n.format("dimensium.sign.bold"), bold)) bold = !bold;
        if (ImGui.checkbox(I18n.format("dimensium.sign.steps"), stairs)) stairs = !stairs;
        if (ImGui.checkbox(I18n.format("dimensium.ui.painter.palette"), palette)) palette = !palette;
        if (failed) ImGui.textWrapped(I18n.format("dimensium.pattern.limit"));
        if (ImGui.button(I18n.format("dimensium.model.preview"))) {
            failed = !BlockPatterns.sign(text.get(), height[0], bold, stairs, palette);
            if (!failed) close();
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.settings.close")) || ImGui.isKeyPressed(ImGuiKey.Escape, false))
            close();
        if (!open) ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }
}

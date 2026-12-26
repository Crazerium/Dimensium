/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;

/**
 * Modal popup shown when undo/redo detects that the world has changed since the
 * history entry was recorded. Offers three choices: apply regardless, skip the
 * entry (move pointer without touching the world), or cancel.
 */
@SideOnly(Side.CLIENT)
public class ConflictPopup {

    public static final ConflictPopup INSTANCE = new ConflictPopup();

    private boolean pendingOpen = false;
    private boolean open = false;
    private String message = "";
    private Runnable onApply;
    private Runnable onSkip;

    // ── Open / close ──────────────────────────────────────────────────────────

    public void show(int mismatchCount, Runnable onApply, Runnable onSkip) {
        open = true;
        pendingOpen = true;
        ImGuiManager.INSTANCE.suppressEscapeOnce();
        message = mismatchCount == 1
                ? I18n.format("dimensium.popup.conflict.message.single")
                : I18n.format("dimensium.popup.conflict.message.plural", mismatchCount);
        this.onApply = onApply;
        this.onSkip = onSkip;
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
        pendingOpen = false;
        onApply = null;
        onSkip = null;
    }

    // ── Render ────────────────────────────────────────────────────────────────

    public void renderImGui() {
        if (!open) return;

        String title = I18n.format("dimensium.popup.conflict.title") + "###conflict_modal";
        if (pendingOpen) {
            ImGui.openPopup(title);
            pendingOpen = false;
        }

        String explanation = I18n.format("dimensium.popup.conflict.explain");
        float width = Math.min(ImGui.getIO().getDisplaySizeX() * .95f, ImGui.getFontSize() * 33);
        float wrap = Math.max(1, width - 2 * ImGui.getStyle().getWindowPaddingX());
        float height = ImGui.calcTextSize(message, false, wrap).y
                + ImGui.calcTextSize(explanation, false, wrap).y
                + 2 * ImGui.getFrameHeightWithSpacing()
                + 2 * ImGui.getStyle().getWindowPaddingY()
                + 4 * ImGui.getStyle().getItemSpacingY()
                + 4;
        float displayHeight = ImGui.getIO().getDisplaySizeY();
        height = Math.min(displayHeight * .95f, height);
        float top = DimensiumConfig.centerConflict
                ? (displayHeight - height) * .5f
                : Math.min(displayHeight * .1f, displayHeight - height);
        ImGui.setNextWindowPos((ImGui.getIO().getDisplaySizeX() - width) * .5f, top, imgui.flag.ImGuiCond.Always);
        ImGui.setNextWindowSize(width, height);
        ImBoolean pOpen = new ImBoolean(true);
        if (ImGui.beginPopupModal(
                title, pOpen, ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoMove)) {

            if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
                close();
                ImGui.closeCurrentPopup();
                ImGui.endPopup();
                return;
            }

            ImGui.textWrapped(message);
            ImGui.textWrapped(explanation);
            ImGui.separator();

            if (ImGui.button(I18n.format("dimensium.popup.conflict.apply") + "##conflict_apply")
                    || ImGui.isKeyPressed(ImGuiKey.Enter, false)
                    || ImGui.isKeyPressed(ImGuiKey.KeypadEnter, false)) {
                Runnable cb = onApply;
                close();
                if (cb != null) cb.run();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.popup.conflict.skip") + "##conflict_skip")) {
                Runnable cb = onSkip;
                close();
                if (cb != null) cb.run();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.popup.conflict.cancel") + "##conflict_cancel")) {
                close();
                ImGui.closeCurrentPopup();
            }

            ImGui.endPopup();
        }

        // If user clicked outside (ImGui closed the popup), sync our state.
        if (!pOpen.get()) {
            close();
        }
    }
}

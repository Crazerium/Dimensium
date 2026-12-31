/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import imgui.ImGui;
import imgui.ImGuiInputTextCallbackData;
import imgui.callback.ImGuiInputTextCallback;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiKey;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

final class LibraryCompletion extends ImGuiInputTextCallback {

    private final List<String> options = new ArrayList<>();
    private boolean multi;
    private int index;
    private int capacity;
    private String previous = "";
    private Collection<String> candidates;

    boolean input(String id, String hint, ImString value, Collection<String> choices, boolean tags, boolean submit) {
        multi = tags;
        capacity = value.getBufferSize();
        candidates = choices;
        int flags = ImGuiInputTextFlags.CallbackCompletion | ImGuiInputTextFlags.CallbackHistory;
        if (submit) flags |= ImGuiInputTextFlags.EnterReturnsTrue;
        boolean changed = ImGui.inputTextWithHint(id, hint, value, flags, this);
        if (ImGui.isItemActive()) {
            String current = value.get();
            int start = update(current);
            if (!options.isEmpty()) {
                String suffix = options.get(index)
                        .substring(current.substring(start).trim().length());
                if (!multi) suffix += " [" + (index + 1) + "/" + options.size() + "]";
                float x = ImGui.getItemRectMinX()
                        + ImGui.getStyle().getFramePaddingX()
                        + ImGui.calcTextSizeX(current)
                        + 2;
                if (x + ImGui.calcTextSizeX(suffix)
                        < ImGui.getItemRectMaxX() - ImGui.getStyle().getFramePaddingX()) {
                    ImGui.getWindowDrawList()
                            .addText(
                                    x,
                                    ImGui.getItemRectMinY() + ImGui.getStyle().getFramePaddingY(),
                                    ImGui.getColorU32(imgui.flag.ImGuiCol.TextDisabled),
                                    suffix);
                }
                ImGui.beginTooltip();
                for (int i = Math.max(0, index - 2); i < Math.min(index + 3, options.size()); i++) {
                    if (i == index)
                        ImGui.textUnformatted("Tab  " + options.get(i) + " [" + (i + 1) + "/" + options.size() + "]");
                    else ImGui.textDisabled(options.get(i));
                }
                ImGui.endTooltip();
            }
        }
        return changed;
    }

    private int update(String current) {
        if (!previous.equals(current)) index = 0;
        previous = current;
        int start = multi ? current.lastIndexOf(',') + 1 : 0;
        String term = current.substring(start).trim();
        options.clear();
        if (!term.isEmpty())
            for (String option : candidates) {
                if (multi && option.equalsIgnoreCase(term)) options.add(0, option);
                else if (option.length() > term.length() && option.regionMatches(true, 0, term, 0, term.length()))
                    options.add(option);
            }
        if (index >= options.size()) index = 0;
        return start;
    }

    static String complete(String current, int start, String value, boolean tags) {
        return current.substring(0, start) + (start == 0 ? "" : " ") + value + (tags ? ", " : "");
    }

    @Override
    public void accept(ImGuiInputTextCallbackData data) {
        if (ImGui.getIO().getKeyCtrl()) return;
        String current = data.getBuf();
        int start = update(current);
        if (options.isEmpty()) return;
        if (data.getEventFlag() == ImGuiInputTextFlags.CallbackCompletion) {
            String result = complete(current, start, options.get(index), multi);
            if (result.getBytes(java.nio.charset.StandardCharsets.UTF_8).length >= capacity) return;
            data.deleteChars(0, data.getBufTextLen());
            data.insertChars(0, result);
        } else index = Math.floorMod(index + (data.getEventKey() == ImGuiKey.UpArrow ? -1 : 1), options.size());
    }
}

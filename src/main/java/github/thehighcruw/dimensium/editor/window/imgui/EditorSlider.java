/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiSliderFlags;

/** Give only the slider being drawn ImGui's native Ctrl-click text entry on a double click. */
public final class EditorSlider {

    private EditorSlider() {}

    public static boolean sliderInt(String label, int[] value, int min, int max) {
        return sliderInt(label, value, min, max, "%d");
    }

    public static boolean sliderInt(String label, int[] value, int min, int max, String format) {
        ImGuiIO io = beginDoubleClick();
        try {
            return ImGui.sliderInt(label, value, min, max, format, ImGuiSliderFlags.AlwaysClamp);
        } finally {
            if (io != null) io.setKeyCtrl(false);
        }
    }

    public static boolean sliderFloat(String label, float[] value, float min, float max) {
        return sliderFloat(label, value, min, max, "%.3f");
    }

    public static boolean sliderFloat(String label, float[] value, float min, float max, String format) {
        ImGuiIO io = beginDoubleClick();
        try {
            return ImGui.sliderFloat(label, value, min, max, format, ImGuiSliderFlags.AlwaysClamp);
        } finally {
            if (io != null) io.setKeyCtrl(false);
        }
    }

    private static ImGuiIO beginDoubleClick() {
        if (!ImGui.isMouseDoubleClicked(0)) return null;
        ImGuiIO io = ImGui.getIO();
        if (io.getKeyCtrl()) return null;
        io.setKeyCtrl(true);
        return io;
    }
}

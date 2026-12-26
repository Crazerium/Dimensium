/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import github.thehighcruw.dimensium.editor.overlay.I18n;
import imgui.ImGui;
import imgui.flag.ImGuiColorEditFlags;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiKey;
import imgui.type.ImBoolean;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

public final class ColourControls {

    public static final ColourControls INSTANCE = new ColourControls();
    private final List<Integer> colors = new ArrayList<>(java.util.Collections.singletonList(0x808080));
    private final ColourLibrary library = new ColourLibrary();
    private int cursor;
    private long due;
    private final ImBoolean open = new ImBoolean();
    private final MagicSelectToolState state = MagicSelectToolState.INSTANCE;

    private ColourControls() {}

    public int rgb() {
        var c = state.color;
        return Math.round(c[0] * 255) << 16 | Math.round(c[1] * 255) << 8 | Math.round(c[2] * 255);
    }

    private void commit() {
        due = 0;
        int value = rgb();
        if (value == colors.get(cursor)) return;
        colors.subList(cursor + 1, colors.size()).clear();
        colors.add(value);
        if (colors.size() > 64) colors.remove(0);
        cursor = colors.size() - 1;
    }

    private void assign(int value) {
        for (int i = 0; i < 3; i++) state.color[i] = (value >> (16 - 8 * i) & 255) / 255f;
    }

    public void set(int value) {
        commit();
        assign(value);
        commit();
    }

    private void step(int direction) {
        commit();
        int next = cursor + direction;
        if (next < 0 || next >= colors.size()) return;
        cursor = next;
        assign(colors.get(cursor));
    }

    public boolean isOpen() {
        return open.get();
    }

    public void close() {
        commit();
        open.set(false);
        state.finish(false);
    }

    private void pick() {
        if (ImGui.button(I18n.format("dimensium.magic_compare.pick"))) state.picking = true;
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.picker.pick_hint"));
    }

    public void controls() {
        float[] c = state.color;
        if (ImGui.colorButton("##rgb", c[0], c[1], c[2], 1)) open.set(true);
        ImGui.sameLine();
        if (ImGui.button(String.format("#%06X", rgb()))) open.set(true);
        pick();
    }

    public void render() {
        if (state.picking && state.sampled >= 0) {
            float x = ImGui.getMousePosX() + 16, y = ImGui.getMousePosY() + 16;
            int col = state.sampled;
            ImGui.getForegroundDrawList().addRectFilled(x - 1, y - 1, x + 26, y + 26, 0xffffffff);
            ImGui.getForegroundDrawList()
                    .addRectFilled(
                            x, y, x + 25, y + 25, 0xff000000 | ((col & 255) << 16) | (col & 65280) | (col >> 16));
        }
        if (!isOpen()) return;
        ImGui.setNextWindowSize(19 * ImGui.getFontSize(), 0, ImGuiCond.FirstUseEver);
        if (ImGui.begin("RGB###dimensium_rgb", open, imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.setNextItemWidth(17 * ImGui.getFontSize());
            if (ImGui.colorPicker3(
                    "##wheel", state.color, ImGuiColorEditFlags.NoInputs | ImGuiColorEditFlags.NoSidePreview))
                due = System.nanoTime() + 500_000_000L;
            channels();
            if (due != 0 && (ImGui.isMouseReleased(0) || (!ImGui.isMouseDown(0) && System.nanoTime() >= due))) commit();
            pick();
            ImGui.sameLine();
            if (ImGui.smallButton("Undo")) step(-1);
            ImGui.sameLine();
            if (ImGui.smallButton("Redo")) step(1);
            if (ImGui.getIO().getKeyCtrl() && !ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyPressed(ImGuiKey.Z, false)) step(ImGui.getIO().getKeyShift() ? 1 : -1);
                if (ImGui.isKeyPressed(ImGuiKey.Y, false)) step(1);
            }
            int index = 0;
            for (int i = colors.size() - 1; i >= Math.max(0, colors.size() - 10); i--) {
                if (index++ % 5 != 0) ImGui.sameLine();
                int col = colors.get(i);
                if (ImGui.colorButton(
                        "##prev" + i, ((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f, 1)) {
                    set(col);
                    break;
                }
            }
            library.render(this);
        }
        ImGui.end();
        if (!open.get()) close();
    }

    private void channels() {
        int value = rgb();
        float[] hsv = Color.RGBtoHSB(value >> 16, (value >> 8) & 255, value & 255, null);
        for (int i = 0; i < 6; i++) {
            int max = i < 3 ? 255 : i == 3 ? 360 : 100;
            int[] current = {Math.round(max * (i < 3 ? state.color[i] : hsv[i - 3]))};
            ImGui.setNextItemWidth(15 * ImGui.getFontSize());
            boolean change = ImGui.sliderInt("RGBHSV".substring(i, i + 1), current, 0, max);
            float wheel = ImGui.getIO().getMouseWheel();
            if (ImGui.isItemHovered() && wheel != 0) {
                current[0] += wheel > 0 ? 1 : -1;
                change = true;
            }
            if (!change) continue;
            float ratio = Math.max(0, Math.min(max, current[0])) / (float) max;
            if (i < 3) state.color[i] = ratio;
            else {
                hsv[i - 3] = ratio;
                assign(Color.HSBtoRGB(hsv[0], hsv[1], hsv[2]));
            }
            due = System.nanoTime() + 500_000_000L;
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.ToolRegistry;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.ToolStates;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.imgui.ToolIconCache;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.util.UIUtils;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.type.ImBoolean;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public class ToolWindow extends ToggleableWindow {

    static final int INITIAL_WIDTH = 400;
    private Tool hoveredTool;
    private long hoverStart;

    public ToolWindow() {
        super(true);
    }

    public void setOpen(boolean value) {
        hoveredTool = null;
        open = value;
        DimensiumConfig.setWindowToolPanelOpen(value);
    }

    // ── Tool grid ─────────────────────────────────────────────────────────────

    // Display order — categories grouped. Column count from DimensiumConfig.toolGridColumns.
    static final Tool[] GRID_TOOLS = {
        // selecting
        Tool.POINTER,
        Tool.SELECT,
        Tool.MAGIC_SELECT,
        Tool.FREEHAND_SELECT,
        Tool.LASSO_SELECT,
        // creating
        Tool.FREEHAND_DRAW,
        Tool.SCULPT_DRAW,
        Tool.SHAPE,
        Tool.FILL,
        Tool.STAMP,
        Tool.PATH,
        Tool.MODELLING,
        Tool.ROCK,
        // painting
        Tool.PAINTER,
        Tool.NOISE,
        Tool.GRADIENT,
        // manipulating
        Tool.SMOOTH,
        Tool.WELD,
        Tool.MELT,
        Tool.ROUGHEN,
        Tool.EXTRUDE,
        Tool.MOVE,
        Tool.ELEVATION,
        Tool.SLOPE,
        Tool.DISTORT,
        Tool.SHATTER,
        Tool.MODIFY,
        // utility
        Tool.RULER,
    };

    // ── Per-tool section cache ────────────────────────────────────────────────

    private static Map<Tool, ToolSection> buildSectionMap() {
        ToolStates s = ToolStates.INSTANCE;
        Map<Tool, ToolSection> map = new EnumMap<>(Tool.class);
        for (Tool t : Tool.values()) {
            ToolSection section = ToolRegistry.createSection(t, s);
            if (section != null) map.put(t, section);
        }
        return map;
    }

    final Map<Tool, ToolSection> sectionMap = buildSectionMap();

    public void render(int sh) {
        if (!open) return;
        float menuH = MenuBar.INSTANCE.height();
        float scale = ImGuiManager.INSTANCE.getUIScale();
        float physW = INITIAL_WIDTH * scale;
        ImGui.setNextWindowPos(0, menuH, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(physW, sh - menuH, ImGuiCond.FirstUseEver);

        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f * scale, 8f * scale);
        ImBoolean pOpen = new ImBoolean(true);
        ImGui.begin(I18n.format("dimensium.ui.panel.tools"), pOpen, DetachedPanel.TOOLS.flags());
        if (DetachedPanel.TOOLS.inMain()) captureBounds();
        if (!pOpen.get()) {
            setOpen(false);
            ImGui.end();
            ImGui.popStyleVar();
            return;
        }

        renderToolGrid();

        ImGui.end();
        ImGui.popStyleVar();
    }

    private void renderToolGrid() {
        float available = ImGui.getContentRegionAvailX();
        int cols = Math.max(
                1, Math.min(Math.min(DimensiumConfig.toolGridColumns, DimensiumConfig.toolGridColumnsMax), (int)
                        (available / Math.max(28f, ImGui.getFrameHeight() * 1.3f))));
        float gap = 2f;
        float iconSize = Math.max(1f, (available - gap * (cols - 1)) / cols - DeferredItemRender.ITEM_PAD * 2f);
        Tool selectedTool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        Tool hovered = null;

        for (int i = 0; i < GRID_TOOLS.length; i++) {
            int col = i % cols;
            if (col != 0) ImGui.sameLine(0f, gap);
            Tool tool = GRID_TOOLS[i];
            int texId = ToolIconCache.INSTANCE.getTexture(tool);
            if (DeferredItemRender.placeIconButton("##tool" + i, texId, iconSize, tool == selectedTool)) {
                DimensiumEditorMode.INSTANCE.selectTool(tool);
            }
            if (ImGui.isItemHovered()) hovered = tool;
            if (ImGui.isItemClicked(1)) SettingsModal.INSTANCE.bindTool(tool);
        }
        if (ReelSupport.AVAILABLE) {
            if (GRID_TOOLS.length % cols != 0) ImGui.sameLine(0f, gap);
            ReelPanel.toolButton(iconSize);
        }
        renderToolTooltip(DimensiumEditorMode.INSTANCE.isInputSuspended() ? null : hovered);
    }

    private void renderToolTooltip(Tool tool) {
        long now = System.nanoTime();
        if (hoveredTool != tool) {
            hoveredTool = tool;
            hoverStart = now;
        }
        if (tool == null) return;

        ImGui.beginTooltip();
        ImGui.textUnformatted(I18n.format(tool.label));
        KeyBinding binding = Dimensium.toolKeybinds.get(tool);
        if (binding != null && binding.getKeyCode() != Keyboard.KEY_NONE) {
            ImGui.sameLine();
            ImGui.textDisabled(
                    UIUtils.getKeyShortcutName(binding.getKeyCode(), Dimensium.toolKeybindMods.getOrDefault(tool, 0)));
        }
        if (binding != null && binding.getKeyCode() == Keyboard.KEY_NONE) {
            ImGui.sameLine();
            ImGui.textDisabled(I18n.format("dimensium.settings.bind_new"));
        }
        if (binding != null && binding.getKeyCode() != Keyboard.KEY_NONE)
            ImGui.textDisabled(I18n.format("dimensium.settings.bind_tool"));
        if (now - hoverStart >= DimensiumConfig.toolDescriptionDelayMs * 1_000_000L) {
            ImGui.separator();
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 18f);
            ImGui.textUnformatted(I18n.format(tool.label + ".description"));
            if (tool == Tool.MOVE
                    || (DimensiumConfig.selectionTransforms
                            && (tool == Tool.SELECT
                                    || tool == Tool.MAGIC_SELECT
                                    || tool == Tool.FREEHAND_SELECT
                                    || tool == Tool.LASSO_SELECT)))
                ImGui.textUnformatted(I18n.format("dimensium.settings.transform_motion"));
            ImGui.popTextWrapPos();
        }
        ImGui.endTooltip();
    }
}

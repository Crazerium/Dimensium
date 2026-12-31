/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.BlockSender;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImBoolean;
import java.util.List;

@SideOnly(Side.CLIENT)
public class HistoryWindow extends ToggleableWindow {

    public static final HistoryWindow INSTANCE = new HistoryWindow();

    private boolean skipFirstFrame = false;

    public void setOpen(boolean value) {
        open = value;
        if (value) skipFirstFrame = true;
        DimensiumConfig.setWindowHistoryOpen(value);
    }

    private static final float[] C_CURRENT = {0.87f, 0.93f, 1.0f, 1.0f};
    private static final float[] C_REDO = {0.55f, 0.70f, 0.55f, 0.80f};
    private static final float[] C_PAST = {0.55f, 0.55f, 0.60f, 1.0f};
    private static final float[] C_DANGER = {1.0f, 0.35f, 0.35f, 1.0f};
    private static final float[] C_SEP = {1.0f, 1.0f, 1.0f, 0.06f};

    private HistoryWindow() {}

    public void renderImGui() {
        if (!open) return;

        float scale = ImGuiManager.INSTANCE.getUIScale();

        ClientEditHistory history = ClientEditHistory.INSTANCE;
        history.ensureLoaded();
        List<String> names = history.actionNames();
        ImGui.setNextWindowSize(400f * scale, 500f * scale, ImGuiCond.FirstUseEver);

        ImBoolean openBool = new ImBoolean(open);
        boolean visible =
                ImGui.begin(I18n.format("dimensium.ui.window.history"), openBool, DetachedPanel.HISTORY.flags());
        if (!openBool.get()) setOpen(false);
        else open = true;
        if (DetachedPanel.HISTORY.inMain()) captureBounds();
        if (!visible || !openBool.get() || skipFirstFrame) {
            skipFirstFrame = false;
            ImGui.end();
            return;
        }

        ClipboardPlacementState preview = ClipboardPlacementState.INSTANCE;
        int pointer = history.pointer;
        int size = names.size();

        // ── Header: total size + Clear button ────────────────────────────────
        long totalBytes = history.totalBytes();
        String totalStr = I18n.format("dimensium.ui.history.total", formatBytes(totalBytes));
        ImGui.text(totalStr);
        int pending = BlockSender.pendingCount();
        boolean waiting = pending != 0 && !history.busy();
        if (EditorWork.active() || history.busy() || waiting || history.showCompletion()) {
            ImGui.textColored(
                    1f,
                    0.8f,
                    0.3f,
                    1f,
                    EditorWork.active()
                            ? I18n.format("dimensium.work.preparing") + "  " + EditorWork.progress()
                            : waiting ? I18n.format("dimensium.work.waiting", pending) : history.progressText());
            ImGui.pushStyleColor(ImGuiCol.PlotHistogram, 1f, .72f, .16f, 1f);
            ImGui.progressBar(
                    EditorWork.active() ? EditorWork.fraction() : waiting ? 0 : history.fraction(),
                    -1,
                    Math.max(1f, ImGui.getTextLineHeight() * DimensiumConfig.progressBarHeight),
                    "");
            ImGui.popStyleColor();
        }
        ImGui.beginDisabled(EditorActions.stepName(false) == null);
        if (ImGui.button(I18n.format("dimensium.settings.keybind.undo") + "##hist_undo")) EditorActions.undo();
        SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.undo");
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(EditorActions.stepName(true) == null);
        if (ImGui.button(I18n.format("dimensium.settings.keybind.redo") + "##hist_redo")) EditorActions.redo();
        SettingsModal.INSTANCE.bindingHint("dimensium.settings.keybind.redo");
        ImGui.endDisabled();
        ImGui.beginDisabled(!EditorWork.active() && !history.canCancel());
        if (ImGui.button(I18n.format("dimensium.work.cancel") + "##hist_cancel")) {
            if (EditorWork.active()) EditorWork.cancel();
            else history.requestCancel();
        }
        SettingsModal.INSTANCE.bindingHint("dimensium.work.cancel");
        ImGui.endDisabled();
        if (renderDraft(history, preview)) {
            ImGui.end();
            return;
        }
        if (ImGui.getContentRegionAvailX() > 270 * scale) ImGui.sameLine();
        String clearLabel = I18n.format("dimensium.ui.history.clear") + "##hist_clear";
        ImGui.pushStyleColor(ImGuiCol.Button, C_DANGER[0] * 0.4f, C_DANGER[1] * 0.4f, C_DANGER[2] * 0.4f, 0.9f);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered, C_DANGER[0] * 0.6f, C_DANGER[1] * 0.6f, C_DANGER[2] * 0.6f, 0.9f);
        ImGui.beginDisabled(size == 0 || history.busy());
        boolean doClear = ImGui.button(clearLabel);
        SettingsModal.INSTANCE.bindingHint("dimensium.ui.history.clear");
        ImGui.endDisabled();
        ImGui.popStyleColor(2);
        if (doClear) {
            history.clear();
            ImGui.end();
            return;
        }

        ImGui.separator();

        if (size == 0) {
            ImGui.textDisabled(I18n.format("dimensium.ui.history.empty"));
            ImGui.end();
            return;
        }

        // ── Column setup ─────────────────────────────────────────────────────
        // Col 0: index (fixed) Col 1: marker (fixed) Col 2: action (fill) Col 3: size (fixed)
        float fullContentW = ImGui.getContentRegionAvailX();
        float col0W = 46f * scale;
        float col1W = 18f * scale;
        float col3W = 68f * scale;
        if (fullContentW < col0W + col1W + col3W + 1f) {
            ImGui.end();
            return;
        }
        ImGui.columns(4, "##hist_cols", false);
        float col2W = fullContentW - col0W - col1W - col3W;
        ImGui.setColumnWidth(0, col0W);
        ImGui.setColumnWidth(1, col1W);
        ImGui.setColumnWidth(2, col2W);
        ImGui.setColumnWidth(3, col3W);

        // ── Redo stack (entries above pointer, shown newest-first) ────────────
        for (int i = size - 1; i > pointer; i--) {
            renderRow(names, i, pointer, history, true, fullContentW);
        }

        // ── Current + past ────────────────────────────────────────────────────
        for (int i = pointer; i >= 0; i--) {
            renderRow(names, i, pointer, history, false, fullContentW);
        }

        ImGui.columns(1);
        ImGui.end();
    }

    private static boolean renderDraft(ClientEditHistory history, ClipboardPlacementState preview) {
        var stack = StackPlacement.INSTANCE;
        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        if (ReelSupport.AVAILABLE && ReelPanel.useHistory())
            return steps("Block Reel", ReelPanel.historyIndex(), ReelPanel.historySize(), -1, ReelPanel::historyLabel);
        if (preview.active) {
            return steps(
                    I18n.format("dimensium.preview.history", preview.currentStep(), preview.steps()),
                    preview.currentStep(),
                    preview.steps(),
                    96L * (preview.steps() + 1),
                    preview::stepName);
        }
        if (stack.active()) {
            String title = I18n.format(stack.expanding() ? "dimensium.select.extend" : "dimensium.op.stack");
            int count = stack.steps(true) + stack.steps(false);
            return steps(title, stack.steps(false), count, count * 32L, i -> title);
        }
        var shape = ShapePlacementState.INSTANCE;
        if (shape.active) {
            String label = I18n.format(Tool.SHAPE.label);
            return steps(label, shape.index(), shape.steps(), 128L * (shape.steps() + 1), shape::stepName);
        }
        var lasso = LassoSelectToolState.INSTANCE;
        if (tool == Tool.LASSO_SELECT && lasso.editing()) {
            String label = I18n.format(tool.label);
            int past = lasso.steps(false), all = past + lasso.steps(true);
            return steps(label, past, all, 32L * all, i -> label);
        }
        var move = MoveToolState.INSTANCE;
        if (move.active && move.history.steps() > 0) {
            int count = move.history.steps();
            return steps(
                    I18n.format("dimensium.move.history", move.history.current(), count),
                    move.history.current(),
                    count,
                    96L * (count + 1),
                    move::stepName);
        }
        if (tool == Tool.STAMP && StampBrushInput.INSTANCE.history.steps() > 0) {
            var stamp = StampBrushInput.INSTANCE.history;
            return steps(I18n.format(tool.label), stamp.index(), stamp.steps(), stamp.historyBytes(), stamp::stepName);
        }
        if (tool == Tool.MODELLING || tool == Tool.PATH) {
            boolean path = tool == Tool.PATH;
            var curve = PathToolState.INSTANCE;
            var model = ModellingToolState.INSTANCE;
            int past = path ? curve.steps(false) : model.steps(false);
            if (past == 0) return false;
            int future = path ? curve.steps(true) : model.steps(true);
            String title = I18n.format(tool.label);
            return steps(title, past, past + future, path ? curve.historyBytes() : model.historyBytes(), i -> title);
        }
        if (tool != Tool.SELECT
                && tool != Tool.MAGIC_SELECT
                && tool != Tool.LASSO_SELECT
                && tool != Tool.FREEHAND_SELECT) return false;
        if (!history.selectionStep(history.pointer, tool)) return false;
        int first = history.pointer, last = first;
        while (history.selectionStep(first - 1, tool)) first--;
        while (history.selectionStep(last + 1, tool)) last++;
        long bytes = 0;
        for (int i = first; i <= last; i++) bytes += history.entryBytes(i);
        int base = first - 1;
        return steps(
                I18n.format(tool.label),
                history.pointer - base,
                last - base,
                bytes,
                i -> history.selectionLabel(i + base));
    }

    private static boolean steps(
            String title, int current, int count, long bytes, java.util.function.IntFunction<String> label) {
        ImGui.textColored(1, .8f, .2f, 1, I18n.format("dimensium.tool_history", title));
        if (bytes >= 0) ImGui.textDisabled(I18n.format("dimensium.tool_memory", formatBytes(bytes)));
        ImGui.beginChild("##draft", 0, 0, false);
        for (int i = count; i > 0; i--)
            ImGui.textColored(
                    1f, .77f, .25f, i > current ? .45f : 1f, (i == current ? "> " : "  ") + i + "  " + label.apply(i));
        ImGui.endChild();
        return true;
    }

    private void renderRow(
            List<String> names, int i, int pointer, ClientEditHistory history, boolean isRedo, float fullContentW) {
        boolean isCurrent = (i == pointer);
        float scale = ImGuiManager.INSTANCE.getUIScale();

        // Separator line before each entry — drawn from col 0's left edge across full content width
        float cx = ImGui.getCursorScreenPosX();
        float cy = ImGui.getCursorScreenPosY();
        ImGui.getWindowDrawList()
                .addLine(
                        cx,
                        cy,
                        cx + fullContentW,
                        cy,
                        ImGui.colorConvertFloat4ToU32(C_SEP[0], C_SEP[1], C_SEP[2], C_SEP[3]));

        // Align all columns to the same baseline by recording Y after padding and setting it per column
        float rowY = cy + 2f * scale;

        // Col 0: index
        ImGui.setCursorScreenPos(ImGui.getCursorScreenPosX(), rowY);
        String indexStr = String.format("#%3d", i + 1);
        if (isRedo) {
            ImGui.textColored(C_REDO[0], C_REDO[1], C_REDO[2], C_REDO[3], indexStr);
        } else {
            ImGui.textDisabled(indexStr);
        }
        ImGui.nextColumn();

        // Col 1: current marker
        ImGui.setCursorScreenPos(ImGui.getCursorScreenPosX(), rowY);
        if (isCurrent) {
            ImGui.textColored(C_CURRENT[0], C_CURRENT[1], C_CURRENT[2], C_CURRENT[3], ">");
        } else {
            ImGui.text(" ");
        }
        ImGui.nextColumn();

        // Col 2: action name
        ImGui.setCursorScreenPos(ImGui.getCursorScreenPosX(), rowY);
        String action = names.get(i);
        if (isCurrent) {
            ImGui.textColored(C_CURRENT[0], C_CURRENT[1], C_CURRENT[2], C_CURRENT[3], action);
        } else if (isRedo) {
            ImGui.textColored(C_REDO[0], C_REDO[1], C_REDO[2], C_REDO[3], action);
        } else {
            ImGui.textColored(C_PAST[0], C_PAST[1], C_PAST[2], C_PAST[3], action);
        }
        ImGui.nextColumn();

        // Col 3: size (right-aligned within its column)
        ImGui.setCursorScreenPos(ImGui.getCursorScreenPosX(), rowY);
        long bytes = history.entryBytes(i);
        String sizeStr = formatBytes(bytes);
        float sizeTextW = ImGui.calcTextSize(sizeStr).x;
        float col3W = ImGui.getColumnWidth(3);
        ImGui.setCursorScreenPos(ImGui.getCursorScreenPosX() + Math.max(0, col3W - sizeTextW - 4f * scale), rowY);
        if (isRedo) {
            ImGui.textColored(C_REDO[0], C_REDO[1], C_REDO[2], C_REDO[3], sizeStr);
        } else {
            ImGui.textDisabled(sizeStr);
        }
        ImGui.nextColumn();
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        } else if (bytes >= 1024L) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else {
            return bytes + " B";
        }
    }
}

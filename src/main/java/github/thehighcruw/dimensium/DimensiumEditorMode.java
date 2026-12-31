/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium;

import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.handler.ExtrudeHelper;
import github.thehighcruw.dimensium.editor.handler.KeyHandler;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.EditingModeScreen;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.painting.gradient.GradientToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.ColourControls;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState;
import github.thehighcruw.dimensium.editor.window.DetachedWindow;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.SelectionWindow;
import github.thehighcruw.dimensium.editor.window.SidebarAction;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.popup.ImageImportPopup;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.popup.SignPopup;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.network.SnapshotRecovery;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Mouse;

public class DimensiumEditorMode {

    public static final DimensiumEditorMode INSTANCE = new DimensiumEditorMode();

    // Overlay (panel / GUI) mode
    private boolean active = false;
    private boolean inputSuspended;

    // Builder tools mode — independent of overlay, no GUI required
    private boolean builderToolsActive = false;

    private Tool selectedTool = Tool.FREEHAND_DRAW;
    private Tool previousTool;

    public static Tool initialTool() {
        try {
            return Tool.valueOf(DimensiumConfig.defaultTool);
        } catch (IllegalArgumentException ex) {
            return Tool.FREEHAND_DRAW;
        }
    }

    public Tool getSelectedTool() {
        return selectedTool;
    }

    public void selectTool(Tool tool) {
        if (tool == Tool.MOVE) MoveToolState.INSTANCE.failedVersion = -1;
        if (selectedTool != tool) {
            TerrainClient.dismiss();
            if (selectedTool == Tool.STAMP) StampBrushInput.INSTANCE.leaveTool();
            if (selectedTool == Tool.MOVE) MoveToolState.INSTANCE.cancel();
            RemoteSelection.cancel();
            ColourControls.INSTANCE.close();
            SelectionState.INSTANCE.endStroke();
            BuilderToolState.INSTANCE.fillPreview = null;
            if (MirrorOrigin.editing() != null) MirrorOrigin.editing().cancel();
            GradientToolState.INSTANCE.clearAxis();
            if (selectedTool == Tool.LASSO_SELECT) {
                LassoSelectToolState.INSTANCE.stopMoving();
                LassoSelectToolState.INSTANCE.dragging = false;
            }
            if (tool == Tool.LASSO_SELECT) LassoSelectToolState.INSTANCE.resume();
            if (selectedTool == Tool.RULER) RulerToolState.INSTANCE.pin();
            StackPlacement.INSTANCE.cancel();
            ExtrudeHelper.INSTANCE.cancelHold();
        }
        selectedTool = tool;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isInputSuspended() {
        return inputSuspended;
    }

    public void setInputSuspended(boolean suspended) {
        if (inputSuspended == suspended) return;
        inputSuspended = suspended;
        if (suspended) {
            ExtrudeHelper.INSTANCE.cancelHold();
            logFocus("Focus lost, keeping editor open");
            FreecamState.INSTANCE.resetMouseDragState();
            KeyHandler.resetChords();
            OverlayRenderer.cancelScreenshot();
            FreecamState.INSTANCE.orbiting = false;
            GuiDimensiumOverlay.handleRelease(KeyConstants.LMB);
            ImGuiManager.INSTANCE.releaseInput();
        } else {
            // Restore relative mouse input without disturbing the focused ImGui text field.
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen instanceof EditingModeScreen && !Mouse.isGrabbed()) mc.mouseHelper.grabMouseCursor();
            // Discard cursor movement accumulated in another window.
            Mouse.getDX();
            Mouse.getDY();
            logFocus("Focus restored");
        }
    }

    /** Client thread only, since the capture flags belong to the native ImGui context. */
    public void logFocus(String event) {
        if (!DimensiumConfig.logEditorFocus) return;
        Dimensium.logger.info(
                "[Editor focus] {} (active={}, freecam={}, keyboardCapture={}, popup={}, selection={})",
                event,
                active,
                FreecamState.INSTANCE.active,
                ImGuiManager.INSTANCE.wantCaptureKeyboard(),
                ImGuiManager.INSTANCE.anyModalOpen(),
                SelectionState.INSTANCE.size());
    }

    public boolean isBuilderToolsActive() {
        return builderToolsActive;
    }

    public void toggle() {
        SelectionState.INSTANCE.endStroke();
        active = !active;
        if (active) selectTool(DimensiumConfig.rememberTool && previousTool != null ? previousTool : initialTool());
        else previousTool = selectedTool;
        SelectionState.INSTANCE.onChange = active ? ClientEditHistory.INSTANCE::recordSelection : null;
        inputSuspended = false;
        if (!active) {
            SelectionState sel = SelectionState.INSTANCE;
            sel.onArchive = null;
            sel.pendingPos1 = false;
            sel.boxConfirmed = false;
        }
    }

    /**
     * Tears down the overlay: restores player control, deactivates
     * freecam and in-progress placements, and clears the active flag. The caller is responsible
     * for calling {@code mc.displayGuiScreen()} with the desired follow-up screen.
     */
    public void deactivate() {
        deactivate(true);
    }

    public void deactivate(boolean explicitExit) {
        if (!active) return;
        MirrorOrigin.reset();
        if (explicitExit) FreecamState.INSTANCE.updateBody(true);
        KeyHandler.resetChords();
        OverlayRenderer.cancelScreenshot();
        FreecamState.INSTANCE.deactivate();
        StampBrushInput.INSTANCE.leaveTool();
        ShapePlacementState.INSTANCE.cancel();
        EditorWork.cancel();
        ClipboardPlacementState.INSTANCE.cancel();
        closeEditorPopups();
        toggle();
        var mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.setInvisible(false);
    }

    private void closeEditorPopups() {
        SidebarAction.invalidateSwitch();
        DetachedWindow.closeEditorWindows();
        if (ReelSupport.AVAILABLE) ReelPanel.closeWorld();
        TerrainClient.dismiss();
        BuilderToolState.INSTANCE.fillPreview = null;
        MoveToolState.INSTANCE.cancel();
        StackPlacement.INSTANCE.cancel();
        ExtrudeHelper.INSTANCE.cancelHold();
        OverlayRenderer.picker.close();
        ColourControls.INSTANCE.close();
        CreateBlueprintPopup.INSTANCE.close();
        PaletteBrowser.INSTANCE.close();
        ImageImportPopup.INSTANCE.close();
        SignPopup.INSTANCE.close();
        BlueprintBrowserPopup.INSTANCE.close();
        SettingsModal.INSTANCE.scheduleClose();
    }

    public void activateBuilderTools() {
        builderToolsActive = true;
    }

    public void exitBuilderTools() {
        if (!builderToolsActive) return;
        builderToolsActive = false;
        BuilderToolState.INSTANCE.resetPhase();
        SelectionState.INSTANCE.clearSelection();
    }

    /**
     * Full teardown called on world disconnect/unload. Resets every piece of
     * client-side editor state so re-joining a world starts clean.
     */
    public void fullReset() {
        PaletteTiles.reset();
        RemoteSelection.cancel();
        MirrorOrigin.reset();
        MoveToolState.INSTANCE.submittedVersion = -1;
        MoveToolState.INSTANCE.failedVersion = -1;
        SelectionState.INSTANCE.onChange = null;
        SelectionState.INSTANCE.endStroke();
        active = false;
        inputSuspended = false;
        builderToolsActive = false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.setInvisible(false);
        KeyHandler.resetChords();
        OverlayRenderer.cancelScreenshot();
        FreecamState.INSTANCE.deactivate();
        GradientToolState.INSTANCE.clearAxis();
        RulerToolState.INSTANCE.clear();
        SelectionWindow.INSTANCE.clearSavedZone();
        LassoSelectToolState.INSTANCE.cancel();
        PathToolState.INSTANCE.clear();
        ModellingToolState.INSTANCE.clear();
        ViewportRegistry.INSTANCE.clear();
        StatusBar.INSTANCE.clearWarning();
        BuilderToolState.INSTANCE.resetPhase();
        SelectionState sel = SelectionState.INSTANCE;
        sel.clearSelection();
        sel.clipboard = null;
        sel.beginArchive(0, 0, null);
        Blueprint.clearHandles();
        SnapshotRecovery.clear();
        sel.clipboardVersion++;
        EditorWork.cancel();
        ClipboardPlacementState.INSTANCE.cancel();
        StampBrushInput.INSTANCE.leaveTool();
        ShapePlacementState.INSTANCE.cancel();
        closeEditorPopups();
    }
}

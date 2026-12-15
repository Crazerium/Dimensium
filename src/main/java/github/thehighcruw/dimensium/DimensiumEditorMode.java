/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium;

import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.painting.gradient.GradientToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import net.minecraft.client.Minecraft;

public class DimensiumEditorMode {

    public static final DimensiumEditorMode INSTANCE = new DimensiumEditorMode();

    // Overlay (panel / GUI) mode
    private boolean active = false;

    // Builder tools mode — independent of overlay, no GUI required
    private boolean builderToolsActive = false;

    private Tool selectedTool = Tool.FREEHAND_DRAW;

    public Tool getSelectedTool() {
        return selectedTool;
    }

    public void selectTool(Tool tool) {
        if (selectedTool != tool) {
            GradientToolState gradientState = GradientToolState.INSTANCE;
            gradientState.gradientHasPos1 = false;
            gradientState.gradientHasPos2 = false;
            RulerToolState.INSTANCE.points.clear();
        }
        selectedTool = tool;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isBuilderToolsActive() {
        return builderToolsActive;
    }

    public void toggle() {
        active = !active;
        if (!active) {
            SelectionState sel = SelectionState.INSTANCE;
            sel.pendingPos1 = false;
            sel.boxConfirmed = false;
        }
    }

    /**
     * Tears down the overlay: teleports the player to the active camera position, deactivates
     * freecam and in-progress placements, and clears the active flag. The caller is responsible
     * for calling {@code mc.displayGuiScreen()} with the desired follow-up screen.
     */
    public void deactivate() {
        if (!active) return;
        Minecraft mc = Minecraft.getMinecraft();
        ViewportState activeViewport = ViewportRegistry.INSTANCE.active();
        if (activeViewport != null && mc.thePlayer != null) {
            mc.thePlayer.setPosition(
                    activeViewport.cameraEntity.posX,
                    activeViewport.cameraEntity.posY - mc.thePlayer.getEyeHeight(),
                    activeViewport.cameraEntity.posZ);
            mc.thePlayer.rotationYaw = activeViewport.cameraEntity.rotationYaw;
            mc.thePlayer.rotationPitch = activeViewport.cameraEntity.rotationPitch;
        }
        FreecamState.INSTANCE.deactivate();
        ShapePlacementState.INSTANCE.cancel();
        ClipboardPlacementState.INSTANCE.cancel();
        closeEditorPopups();
        toggle();
        if (mc.thePlayer != null) mc.thePlayer.setInvisible(false);
    }

    private void closeEditorPopups() {
        OverlayRenderer.picker.close();
        CreateBlueprintPopup.INSTANCE.close();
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
        active = false;
        builderToolsActive = false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.setInvisible(false);
        FreecamState.INSTANCE.deactivate();
        ViewportRegistry.INSTANCE.clear();
        BuilderToolState.INSTANCE.resetPhase();
        SelectionState sel = SelectionState.INSTANCE;
        sel.clearSelection();
        sel.clipboard = null;
        sel.clipboardVersion++;
        ShapePlacementState.INSTANCE.cancel();
        closeEditorPopups();
    }
}

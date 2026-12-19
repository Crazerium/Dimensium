/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiWindowRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.MouseEvent;
import org.lwjgl.input.Keyboard;

/**
 * Handles mouse input while the editor overlay is open (DimensiumMode.isActive()).
 * Returns true if the event was consumed and should not propagate further.
 */
@SideOnly(Side.CLIENT)
public class EditorMouseHandler {

    static float uiWheelSteps(int delta) {
        // LWJGL 2 reports 120 units per notch. Some backends already send single steps.
        return delta == 1 || delta == -1 ? delta : delta / 120f;
    }

    public boolean handle(MouseEvent event, Minecraft mc) {
        FreecamState fs = FreecamState.INSTANCE;
        int sw = RenderUtils.scaledWidth();
        int sh = RenderUtils.scaledHeight();
        int sf = RenderUtils.scaleFactor();
        int mx = (int) fs.cursorX;
        int my = (int) fs.cursorY;

        var target = MoveToolState.INSTANCE;
        if (target.command.active()
                && target.command.scaling
                && event.buttonstate
                && event.button == KeyConstants.LMB
                && target.getScalingGizmo().hoveredAxis != ScalingGizmo.Axis.NONE
                && ViewportPanel.INSTANCE.isHovered()) target.command.reset();
        if (MoveToolState.INSTANCE.command.active()) {
            event.setCanceled(true);
            return true;
        }
        if (OverlayRenderer.picker.pickingWorld()) {
            if (event.buttonstate && event.button >= 0)
                OverlayRenderer.picker.finishPick(event.button == KeyConstants.LMB);
            event.setCanceled(true);
            return true;
        }
        float pmx = fs.cursorX * sf;
        float pmy = fs.cursorY * sf;
        boolean onPanel = ImGuiManager.INSTANCE.anyModalOpen()
                || (ImGuiManager.INSTANCE.wantCaptureMouse() && !ViewportPanel.INSTANCE.isHovered())
                || MenuBar.INSTANCE.containsMouse(pmx, pmy, mc.displayWidth)
                || ImGuiWindowRegistry.INSTANCE.anyContainsMouse(pmx, pmy);

        if (ViewState.INSTANCE.showKeyPresses && (event.buttonstate || event.dwheel != 0)) {
            String label = event.dwheel != 0
                    ? (event.dwheel > 0 ? "Wheel ↑" : "Wheel ↓")
                    : switch (event.button) {
                        case 0 -> "LMB";
                        case 1 -> "RMB";
                        case 2 -> "MMB";
                        default -> "Mouse " + (event.button + 1);
                    };
            ViewState.INSTANCE.logKey((InputHandler.isCtrlDown() ? "Ctrl+" : "")
                    + (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) ? "Shift+" : "")
                    + label);
        }
        if (event.dwheel != 0) {
            if (onPanel) {
                ImGuiManager.INSTANCE.addMouseWheel(uiWheelSteps(event.dwheel) * DimensiumConfig.uiScrollSpeedModifier);
                event.setCanceled(true);
                return true;
            }
            if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) {
                BrushState state = BrushState.INSTANCE;
                int brushStep = Math.max(1, Math.round(DimensiumConfig.worldScrollSpeedModifier));
                if (event.dwheel > 0) {
                    state.brushRadius = Math.min(state.brushRadius + brushStep, DimensiumConfig.maxBrushRadius);
                } else {
                    state.brushRadius = Math.max(state.brushRadius - brushStep, 0);
                }
                event.setCanceled(true);
                return true;
            }
            fs.zoom((event.dwheel > 0 ? 1 : -1) * fs.speed * 3f * DimensiumConfig.worldScrollSpeedModifier);
            event.setCanceled(true);
            return true;
        }

        if (event.button == 2 && (fs.middleHeld || (DimensiumConfig.blenderNavigation && !onPanel))) {
            if (event.buttonstate) {
                fs.middleHeld = true;
                fs.middleCursor = InputHandler.isCameraModDown() && DimensiumConfig.orbitUseCursor;
                if (fs.middleCursor && fs.focusedPivot) fs.middleCursor = false;
                fs.middlePan = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
                fs.middleDragged = false;
                fs.middleX = fs.cursorX;
                fs.middleY = fs.cursorY;
            } else if (fs.middleHeld) {
                if (!fs.middleDragged && !fs.middlePan && !onPanel) CameraTarget.focus();
                fs.middleHeld = false;
                fs.orbiting = false;
            }
            event.setCanceled(true);
            return true;
        }

        if (event.button >= 0) {
            if (event.buttonstate) {
                if (!onPanel) {
                    if (event.button == KeyConstants.LMB) {
                        if (!DimensiumConfig.blenderNavigation && InputHandler.isCameraModDown()) {
                            fs.cameraLmbDragActive = true;
                        } else if (!FreecamState.INSTANCE.isMoving()) {
                            Tool current = DimensiumEditorMode.INSTANCE.getSelectedTool();
                            fs.lmbPressing = !InputHandler.isCtrlDown()
                                    || (current == Tool.SELECT && DimensiumConfig.blockCtrlSelect)
                                    || (current == Tool.SCULPT_DRAW && DimensiumConfig.blockCtrlSculpt);
                            fs.lmbPressX = fs.cursorX;
                            fs.lmbPressY = fs.cursorY;
                            GuiDimensiumOverlay.handleClick(mx, my, sw, sh, event.button);
                            if (GuiDimensiumOverlay.anyGizmoDragging()) fs.lmbPressing = false;
                        }
                    } else if (event.button == KeyConstants.RMB) {
                        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
                        if (InputHandler.isCameraModDown()
                                && tool != Tool.PATH
                                && tool != Tool.LASSO_SELECT
                                && tool != Tool.FREEHAND_SELECT
                                && tool != Tool.SELECT
                                && tool != Tool.PAINTER
                                && tool != Tool.SCULPT_DRAW) {
                            fs.cameraRmbDragActive = true;
                            fs.rmbPressing = true;
                            fs.rmbPressX = fs.cursorX;
                            fs.rmbPressY = fs.cursorY;
                        } else if (!FreecamState.INSTANCE.isMoving()) {
                            GuiDimensiumOverlay.handleClick(mx, my, sw, sh, event.button);
                        }
                    } else if (!FreecamState.INSTANCE.isMoving()) {
                        GuiDimensiumOverlay.handleClick(mx, my, sw, sh, event.button);
                    }
                }
            } else {
                if (event.button == KeyConstants.LMB) {
                    fs.cameraLmbDragActive = false;
                    fs.lmbPressing = false;
                    fs.lmbDragging = false;
                    fs.orbiting = false;
                }
                if (event.button == KeyConstants.RMB) {
                    fs.cameraRmbDragActive = false;
                    fs.rmbPressing = false;
                    fs.rmbDragging = false;
                }
                GuiDimensiumOverlay.handleRelease(event.button);
            }
            event.setCanceled(true);
            return true;
        }

        return false;
    }
}

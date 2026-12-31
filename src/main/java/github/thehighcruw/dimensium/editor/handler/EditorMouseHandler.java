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
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.ProtractorOverlay;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiWindowRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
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

    static boolean cameraCanUseRightButton(Tool tool) {
        return switch (tool) {
            case PATH, LASSO_SELECT, FREEHAND_SELECT, MAGIC_SELECT, SELECT, PAINTER, SCULPT_DRAW -> false;
            default -> true;
        };
    }

    static float uiWheelSteps(int delta) {
        // LWJGL 2 reports 120 units per notch. Some backends already send single steps.
        return delta == 1 || delta == -1 ? delta : delta / 120f;
    }

    private static long lastClick;

    static void releaseMiddle(FreecamState fs, boolean onPanel) {
        boolean click = fs.middleHeld && !fs.middleDragged && !fs.middlePan && !onPanel;
        fs.middleHeld = false;
        fs.orbiting = false;
        if (!click) return;
        long now = System.nanoTime();
        if (lastClick != 0 && now - lastClick < 350000000L) {
            lastClick = 0;
            CameraTarget.focusLatest();
        } else {
            lastClick = now;
            CameraTarget.focus();
        }
    }

    public boolean handle(MouseEvent event, Minecraft mc) {
        if (ReelSupport.AVAILABLE && ReelPanel.transforming() && event.buttonstate && event.button >= 0) {
            event.setCanceled(true);
            return true;
        }
        FreecamState fs = FreecamState.INSTANCE;
        int sw = RenderUtils.scaledWidth();
        int sh = RenderUtils.scaledHeight();
        int sf = RenderUtils.scaleFactor();
        int mx = (int) fs.cursorX;
        int my = (int) fs.cursorY;

        var paste = ClipboardPlacementState.INSTANCE;
        var target = MoveToolState.INSTANCE;
        var transform = paste.active ? paste.command : target.command;
        if (transform.active()) {
            if (event.buttonstate
                    && (event.button == KeyConstants.LMB || event.button == KeyConstants.RMB)
                    && ViewportPanel.INSTANCE.isHovered()) {
                transform.mouse();
                if (paste.active) paste.recordPose();
                else target.recordPose();
                // Pass LMB through so a visible handle can take over the drag.
                if (event.button != KeyConstants.LMB) {
                    event.setCanceled(true);
                    return true;
                }
            } else {
                event.setCanceled(true);
                return true;
            }
        }
        if (MagicSelectToolState.INSTANCE.picking && event.buttonstate && event.button >= 0) {
            MagicSelectToolState.INSTANCE.finish(event.button == KeyConstants.LMB);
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

        if (ProtractorOverlay.mouse(event.button, event.buttonstate, pmx, pmy, onPanel)) {
            event.setCanceled(true);
            return true;
        }
        if (ViewState.INSTANCE.showKeyPresses && (event.buttonstate || event.dwheel != 0)) {
            String label = event.dwheel != 0
                    ? (event.dwheel > 0 ? "Wheel Up" : "Wheel Down")
                    : switch (event.button) {
                        case 0 -> "LMB";
                        case 1 -> "RMB";
                        case 2 -> "MMB";
                        default -> "Mouse " + (event.button + 1);
                    };
            ViewState.INSTANCE.logKey(ViewState.chord(InputState.currentMods(), label));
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
                releaseMiddle(fs, onPanel);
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
                        if (InputHandler.isCameraModDown() && cameraCanUseRightButton(tool)) {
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
                if (event.button == KeyConstants.LMB || event.button == KeyConstants.RMB) transform.endMouse();
            }
            event.setCanceled(true);
            return true;
        }

        return false;
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamEntity;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.freecam.FreecamUtils;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.SelectionExport;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.BrushApplicator;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.BrushInputRegistry;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.creating.sculpt.SculptToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.ElevationBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.ElevationToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.painting.gradient.GradientToolState;
import github.thehighcruw.dimensium.editor.tool.painting.noise.NoiseToolState;
import github.thehighcruw.dimensium.editor.tool.painting.painter.PainterToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.window.WorldVisibility;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketHistoryEntry;
import github.thehighcruw.dimensium.network.PacketReplaceBlock;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.PerfTrace;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import github.thehighcruw.dimensium.world.handler.ReplaceModeState;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

@SideOnly(Side.CLIENT)
public class TickHandler {

    public static TickHandler INSTANCE;

    public TickHandler() {
        INSTANCE = this;
    }

    // Drag threshold: squared scaled-pixel distance before a button-press becomes a camera drag.
    private static final float DRAG_THRESHOLD_SQ = 3.0f * 3.0f;

    // 8.6 blocks/second at the default multiplier and 20 client ticks/second.
    private static final float BASE_MOVEMENT_SPEED = 0.43f;

    // Last block position where freehand paint was sent — used to deduplicate
    // per-render-frame packets so each block gets exactly one packet per drag pass.
    private Vec3DInt lastDragBlock = null;
    private boolean restoringPaint;

    private void cancelDrag() {
        ChangeProposal.cancel();
        lastDragBlock = null;
    }

    private void cancelDrag(BrushInput input, Minecraft mc) {
        if (input != null) input.onBrushRelease(mc);
        cancelDrag();
    }

    private void tickReplaceModeHold() {
        ReplaceModeState rs = ReplaceModeState.INSTANCE;
        if (!rs.active) {
            rs.replaceHoldCooldown = 0;
            return;
        }
        if (OverlayRenderer.isNotCreative() || DimensiumEditorMode.INSTANCE.isActive()) return;
        if (!Mouse.isButtonDown(KeyConstants.RMB)) {
            rs.replaceHoldCooldown = 0;
            return;
        }
        if (rs.replaceHoldCooldown > 0) {
            rs.replaceHoldCooldown--;
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        mc.thePlayer.swingItem();
        float hitX = (float) (mop.hitVec.xCoord - mop.blockX);
        float hitY = (float) (mop.hitVec.yCoord - mop.blockY);
        float hitZ = (float) (mop.hitVec.zCoord - mop.blockZ);
        PacketHandler.CHANNEL.sendToServer(new PacketReplaceBlock(
                Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ), mop.sideHit, hitX, hitY, hitZ));
        rs.seedReplaceCooldown();
    }

    /** True while a brush paint drag is active (RMB held, first stroke fired). */
    public boolean isPaintDragging() {
        return lastDragBlock != null || ElevationBrushInput.INSTANCE.isPaintDragging();
    }

    // ── Mouse / camera ────────────────────────────────────────────────────────
    // RenderTickEvent.PRE fires before EntityRenderer.updateCameraAndRender().
    // Consuming getDX/getDY here leaves vanilla with 0 — player body stays still.

    private FreecamEntity frameCamera;

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (frameCamera != null) {
            frameCamera.endFrame();
            frameCamera = null;
        }
        CartRenderGuard.end();
        WorldVisibility.INSTANCE.after(Minecraft.getMinecraft());
        if (event.phase != TickEvent.Phase.START) return;

        FreecamState fs = FreecamState.INSTANCE;
        Minecraft mc = Minecraft.getMinecraft();

        // Suppress first-person arm/item before EntityRenderer.renderHand fires.
        // renderHand checks hideGUI and skips the arm render entirely when true.
        // We already cancel all vanilla HUD elements via onHudPre, so this has no other visual effect.
        // Restore happens in OverlayRenderer.onRenderOverlay (ALL event) after renderHand.
        if (fs.active && !(mc.currentScreen instanceof github.thehighcruw.dimensium.editor.overlay.EditingModeScreen))
            return;
        if (fs.active) {
            mc.gameSettings.hideGUI = true;
            CartRenderGuard.begin(mc);
            updateCameraFrame(fs, mc);
            if (fs.active && fs.cameraEntity != null) {
                frameCamera = fs.cameraEntity;
                frameCamera.beginFrame(event.renderTickTime);
                WorldVisibility.INSTANCE.before(mc);
            }
        }
    }

    private void updateCameraFrame(FreecamState fs, Minecraft mc) {
        if (fs.cameraEntity == null) return;
        if (DimensiumEditorMode.INSTANCE.isInputSuspended() || !Display.isActive()) return;
        // A grabbed LWJGL mouse may still report "outside" after an Alt+Tab.
        if (!Mouse.isGrabbed() && !Mouse.isInsideWindow()) return;

        ScaledResolution sr = RenderUtils.scaledResolution();
        int sw = sr.getScaledWidth();
        int sh = sr.getScaledHeight();
        int sf = sr.getScaleFactor();

        // Always consume delta so vanilla never rotates the player.
        float rawDX = Mouse.getDX();
        float rawDY = Mouse.getDY();

        // Move software cursor (physical pixels → scaled pixels, Y inverted).
        fs.cursorX = Math.max(0, Math.min(sw - 1, fs.cursorX + rawDX / sf));
        fs.cursorY = Math.max(0, Math.min(sh - 1, fs.cursorY - rawDY / sf));

        SelectionExport.poll();
        if (EditorWork.active()) {
            if (ChangeProposal.getActiveDrag() != null
                    && DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.DISTORT) {
                EditorWork.cancel();
            } else EditorWork.advance();
        }

        // Paint here — cursor is freshest and render ticks match frame rate, giving
        // smooth continuous strokes. Block-position dedup prevents packet spam.
        if (!TerrainClient.busy() && !TerrainClient.previewing()) applyPaintIfHeld(mc, sw, sh);

        FreecamEntity cam = fs.cameraEntity;
        cam.prevRotationYaw = cam.rotationYaw;
        cam.prevRotationPitch = cam.rotationPitch;

        // Sensitivity curve matching vanilla EntityRenderer.
        float sens = mc.gameSettings.mouseSensitivity * 0.6f + 0.2f;
        float scale = sens * sens * sens * 8.0f;

        // Promote pressing → dragging once cursor moves past the threshold.
        if (fs.lmbPressing) {
            float ddx = fs.cursorX - fs.lmbPressX;
            float ddy = fs.cursorY - fs.lmbPressY;
            if (ddx * ddx + ddy * ddy > DRAG_THRESHOLD_SQ) {
                fs.lmbDragging = true;
                fs.lmbPressing = false;
            }
        }
        if (fs.rmbPressing) {
            float ddx = fs.cursorX - fs.rmbPressX;
            float ddy = fs.cursorY - fs.rmbPressY;
            if (ddx * ddx + ddy * ddy > DRAG_THRESHOLD_SQ) {
                fs.rmbDragging = true;
                fs.rmbPressing = false;
            }
        }

        boolean lmb = Mouse.isButtonDown(KeyConstants.LMB);
        boolean rmb = Mouse.isButtonDown(KeyConstants.RMB);

        // Polling fallbacks: clear drag flags if the button is no longer physically held.
        // Release events can be missed (window focus change, cursor leaving window mid-drag),
        // leaving these flags stuck true. cameraLmbDragActive has its own fallback below.
        if (fs.lmbDragging && !lmb) {
            fs.lmbDragging = false;
            fs.lmbPressing = false;
        }
        if (fs.rmbDragging && !rmb) {
            fs.rmbDragging = false;
            fs.rmbPressing = false;
        }
        if (fs.cameraRmbDragActive && !rmb) {
            fs.cameraRmbDragActive = false;
        }

        if (fs.middleHeld) {
            if (!Mouse.isButtonDown(2)) {
                EditorMouseHandler.releaseMiddle(fs, !ViewportPanel.INSTANCE.isHovered());
                return;
            }
            float dx = fs.cursorX - fs.middleX, dy = fs.cursorY - fs.middleY;
            if (!fs.middleDragged && dx * dx + dy * dy <= DRAG_THRESHOLD_SQ) return;
            fs.middleDragged = true;
            if (fs.middlePan) applyPan(cam, rawDX, rawDY);
            else if (DimensiumConfig.blenderNavigation && DimensiumConfig.swapCameraDrag) {
                fs.cursorX = fs.middleX;
                fs.cursorY = fs.middleY;
                applyRotate(cam, rawDX, rawDY, scale);
            } else {
                if (!fs.orbiting) {
                    if (DimensiumConfig.orbitExitsOrtho) {
                        fs.orthographic = false;
                        fs.fixedProjection = false;
                    }
                    startOrbit(fs, cam, mc, fs.middleCursor);
                }
                applyOrbit(fs, cam, rawDX, rawDY, scale);
            }
            return;
        }

        // CameraMod+LMB orbit: persists until LMB is released (cameraLmbDragActive cleared on release).
        if (fs.cameraLmbDragActive) {
            if (lmb) {
                if (!fs.orbiting) startOrbit(fs, cam, mc, DimensiumConfig.orbitUseCursor);
                applyOrbit(fs, cam, rawDX, rawDY, scale);
                return;
            }
            // LMB released but flag not yet cleared by InputHandler — clear it now.
            fs.cameraLmbDragActive = false;
        }

        if (fs.lmbDragging
                && !GuiDimensiumOverlay.anyGizmoDragging()
                && DimensiumConfig.blenderNavigation
                && DimensiumConfig.swapCameraDrag) {
            if (!fs.orbiting) startOrbit(fs, cam, mc, !fs.focusedPivot);
            applyOrbit(fs, cam, rawDX, rawDY, scale);
            return;
        }
        fs.orbiting = false;

        // LMB drag = rotate camera; suppress when a tool gizmo is being dragged.
        if (fs.lmbDragging && !GuiDimensiumOverlay.anyGizmoDragging()) {
            fs.cursorX = fs.lmbPressX;
            fs.cursorY = fs.lmbPressY;
            applyRotate(cam, rawDX, rawDY, scale);
        } else if (fs.rmbDragging) {
            applyPan(cam, rawDX, rawDY);
        }
    }

    // ── WASD movement — walk mode only ────────────────────────────────────────

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (!ImGuiManager.INSTANCE.isInitialized() && Minecraft.getMinecraft().theWorld != null) {
            ImGuiManager.INSTANCE.ensureInit();
        }
        if (Minecraft.getMinecraft().theWorld != null) {
            ClipboardPlacementState.INSTANCE.poll();
            MoveToolState.INSTANCE.poll();
            RemoteSelection.tick();
            TerrainClient.sendNext();
            BlockSender.flushSendQueue();
        }
        NeiSearchTiming.tick(Minecraft.getMinecraft().currentScreen);

        DimensiumEditorMode editor = DimensiumEditorMode.INSTANCE;
        if (editor.isActive()) {
            Minecraft game = Minecraft.getMinecraft();
            if (game.currentScreen == null && game.thePlayer != null && game.thePlayer.isEntityAlive())
                game.displayGuiScreen(new github.thehighcruw.dimensium.editor.overlay.EditingModeScreen());
            if (!(game.currentScreen instanceof github.thehighcruw.dimensium.editor.overlay.EditingModeScreen)) {
                editor.setInputSuspended(true);
                return;
            }
            FreecamState.INSTANCE.updateBody();
            github.thehighcruw.dimensium.editor.window.DetachedWindow.pump();
            boolean focused = Display.isActive();
            boolean secondaryFocus = github.thehighcruw.dimensium.editor.window.DetachedWindow.ownsFocus(focused);
            if (!focused && !secondaryFocus && !DimensiumConfig.keepEditorOpenOnFocusLoss) {
                editor.logFocus("Focus lost, closing editor and opening pause menu");
                editor.deactivate(false);
                Minecraft.getMinecraft().displayGuiScreen(new GuiIngameMenu());
                return;
            }
            editor.setInputSuspended(!focused);
            if (StackPlacement.INSTANCE.active())
                StackPlacement.INSTANCE.tick(focused && !KeyHandler.isKeyboardCaptured());
            if (!focused) return;
            KeyHandler.pollFocus();
            if (Mouse.isButtonDown(KeyConstants.RMB)) ExtrudeHelper.INSTANCE.tickHold();
            else ExtrudeHelper.INSTANCE.checkRelease();
        }

        tickReplaceModeHold();

        FreecamState fs = FreecamState.INSTANCE;
        if (!fs.active || fs.cameraEntity == null) return;

        Minecraft mc = Minecraft.getMinecraft();
        FreecamEntity cam = fs.cameraEntity;

        // Sync both prevPos and lastTickPos — EntityRenderer.orientCamera uses prevPos
        // for camera interpolation; lastTickPos is used for render-offset math.
        // Neither is updated by onUpdate() (which is intentionally empty).
        cam.prevPosX = cam.posX;
        cam.prevPosY = cam.posY;
        cam.prevPosZ = cam.posZ;
        cam.lastTickPosX = cam.posX;
        cam.lastTickPosY = cam.posY;
        cam.lastTickPosZ = cam.posZ;

        // Sync player yaw/pitch to freecam so server-side player.rayTrace() uses
        // the freecam look direction for tool application and objectMouseOver.
        if (DimensiumConfig.followCamera && mc.thePlayer != null) {
            mc.thePlayer.rotationYaw = cam.rotationYaw;
            mc.thePlayer.rotationPitch = cam.rotationPitch;
        }

        if (fs.orbiting || fs.middleHeld || fs.cameraRmbDragActive || mc.thePlayer == null) return;
        // Movement polls LWJGL directly, independently of KeyHandler's event handling.
        if (KeyHandler.isKeyboardCaptured() || KeyHandler.shortcutHeld()) return;

        float speed = BASE_MOVEMENT_SPEED * DimensiumConfig.movementSpeedMultiplier;
        if (isSprinting(mc)) speed *= DimensiumConfig.fastMovementSpeed;

        double yaw = Math.toRadians(cam.rotationYaw);
        // Flat XZ forward — W/S move horizontally regardless of pitch.
        double flatFwdX = -Math.sin(yaw);
        double flatFwdZ = Math.cos(yaw);
        // Strafe right = 90° CW from forward in XZ.
        double rgtX = Math.cos(yaw);
        double rgtZ = Math.sin(yaw);

        double dx = 0, dy = 0, dz = 0;
        if (Keyboard.isKeyDown(mc.gameSettings.keyBindForward.getKeyCode())) {
            dx += flatFwdX;
            dz += flatFwdZ;
        }
        if (Keyboard.isKeyDown(mc.gameSettings.keyBindBack.getKeyCode())) {
            dx -= flatFwdX;
            dz -= flatFwdZ;
        }
        if (Keyboard.isKeyDown(mc.gameSettings.keyBindRight.getKeyCode())) {
            dx -= rgtX;
            dz -= rgtZ;
        }
        if (Keyboard.isKeyDown(mc.gameSettings.keyBindLeft.getKeyCode())) {
            dx += rgtX;
            dz += rgtZ;
        }
        if (Keyboard.isKeyDown(mc.gameSettings.keyBindJump.getKeyCode())) dy += 1.0;
        int descend = InputState.descendKey(DimensiumConfig.blenderNavigation);
        if ((!InputHandler.isCtrlDown()
                        || (DimensiumConfig.blenderNavigation && descend == DimensiumConfig.keyBlenderDescend))
                && descend > Keyboard.KEY_NONE
                && descend < Keyboard.KEYBOARD_SIZE
                && Keyboard.isKeyDown(descend)) dy -= 1.0;

        Vec3DDouble move = Vec3DDouble.from(dx, dy, dz);
        double len = move.length();
        if (len > 0) fs.focusedPivot = false; // manual translation ends framing
        if (len > 1.0) move = move.divide(len);

        if (len > 0)
            cam.setPosition(cam.posX + move.x() * speed, cam.posY + move.y() * speed, cam.posZ + move.z() * speed);
    }

    // ── Hold-to-paint ─────────────────────────────────────────────────────────

    // All brush tools paint continuously while held (stroke behavior).
    // Called from onRenderTick (after cursor update) for frame-rate-accurate strokes.
    // Block-position dedup ensures each block gets one packet per drag pass even at 60+ fps.
    private void applyPaintIfHeld(Minecraft mc, int sw, int sh) {
        if (!DimensiumEditorMode.INSTANCE.isActive()) return;
        if (EditorWork.active() || OverlayRenderer.picker.pickingWorld()) return;
        if (lastDragBlock != null && ChangeProposal.getActiveDrag() == null) {
            // A cancelled stroke must not restart while its original button is still down.
            if (Mouse.isButtonDown(KeyConstants.RMB)) return;
            lastDragBlock = null;
        }
        if (ImGuiManager.INSTANCE.anyModalOpen()) return;
        var editingPivot = TransformPivot.editing();
        if (editingPivot != null) {
            editingPivot.drag((int) FreecamState.INSTANCE.cursorX, (int) FreecamState.INSTANCE.cursorY);
            return;
        }
        if (MirrorOrigin.editing() != null) {
            var cursor = FreecamState.INSTANCE;
            MirrorOrigin.editing().update((int) cursor.cursorX, (int) cursor.cursorY);
            return;
        }
        StackPlacement stack = StackPlacement.INSTANCE;
        if (stack.active()) {
            if (!Mouse.isButtonDown(KeyConstants.LMB)) stack.endDrag();
            else stack.drag((int) FreecamState.INSTANCE.cursorX, (int) FreecamState.INSTANCE.cursorY);
            return;
        }
        ClipboardPlacementState placement = ClipboardPlacementState.INSTANCE;
        Tool brushTool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        boolean invertedLeft =
                (brushTool == Tool.PAINTER || (brushTool == Tool.SCULPT_DRAW && !DimensiumConfig.blockCtrlSculpt))
                        && InputHandler.isCtrlDown()
                        && Mouse.isButtonDown(KeyConstants.LMB);
        boolean releasingStroke = lastDragBlock != null && !Mouse.isButtonDown(KeyConstants.RMB) && !invertedLeft;
        if (!ViewportPanel.INSTANCE.isHovered()
                && !placement.isAnyGizmoDragging()
                && !MoveToolState.INSTANCE.isAnyGizmoDragging()
                && !releasingStroke) return;

        FreecamState fs = FreecamState.INSTANCE;
        int mx = (int) fs.cursorX, my = (int) fs.cursorY;
        boolean snap = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT);
        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        BrushInput input = BrushInputRegistry.get(tool);

        // Gizmo drag state update — runs before paint loop so world renderers see fresh state.
        if (placement.active) {
            if (lastDragBlock != null) cancelDrag();
            updateClipboardGizmos(placement, mx, my, snap);
            return;
        }
        if (input != null) input.onGizmoDrag(mx, my, snap);
        updatePlacementGizmos(mx, my, snap);

        int sf = RenderUtils.scaleFactor();

        // Tools that handle their own drag tick (e.g. LASSO_SELECT, FREEHAND_SELECT, ELEVATION).
        if (input != null && input.onDragTick(mc, sw, sh)) return;

        if (!BrushInputRegistry.usesDragLoop(tool)) {
            // Tool switched mid-drag — discard any pending proposal.
            cancelDrag(input, mc);
            return;
        }
        // Suppress paint during any camera movement (pan, orbit, LMB drag).
        // Cancel any in-progress stroke so it isn't flushed when the camera drag ends.
        if (fs.isMoving()) {
            if (lastDragBlock != null) cancelDrag(input, mc);
            return;
        }
        if (!Mouse.isButtonDown(KeyConstants.RMB) && !invertedLeft) {
            if (lastDragBlock != null) {
                // RMB released after an active drag — release, flush, send.
                PerfTrace.begin("brushRelease tool=" + tool);
                PerfTrace.push("onBrushRelease");
                if (input != null) input.onBrushRelease(mc);
                PerfTrace.pop();
                PerfTrace.push("flush");
                if (tool == Tool.SCULPT_DRAW
                        && ChangeProposal.getActiveDrag() != null
                        && !MirrorOrigin.SCULPT.expand(ChangeProposal.getActiveDrag(), mc.theWorld)) {
                    ChangeProposal.cancel();
                    StatusBar.INSTANCE.showMessage("dimensium.mirror.invalid");
                }
                List<int[]> ops = tool == Tool.ROUGHEN && ChangeProposal.prepareLargeStroke(toolActionName(tool))
                        ? java.util.Collections.emptyList()
                        : ChangeProposal.flush();
                PerfTrace.pop();
                PerfTrace.push("sendChunked ops=" + ops.size());
                if (!ops.isEmpty()) {
                    if (tool == Tool.PAINTER && !restoringPaint)
                        BlockSender.sendChunked(
                                ops, toolActionName(tool), (tx, done) -> ClientEditHistory.INSTANCE.rememberPaint(tx));
                    else BlockSender.sendChunked(ops, toolActionName(tool));
                }
                PerfTrace.pop();
                PerfTrace.end(5);
                lastDragBlock = null;
            }
            return;
        }
        if (mx * sf < OverlayRenderer.TOOL_WINDOW.getWidth() || my * sf < (int) MenuBar.INSTANCE.height()) return;

        MovingObjectPosition mop = GuiDimensiumOverlay.raycastFromMouse(mx, my, sw, sh);
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;

        // Deduplicate: skip if cursor hasn't moved into a new block since last stroke.
        Vec3DInt mopPos = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        if (mopPos.equals(lastDragBlock)) return;

        if (lastDragBlock == null) {
            restoringPaint = false;
            // First stroke of a new drag — open a fresh proposal.
            ChangeProposal.startDrag(ToolMaskRegistry.INSTANCE.getActiveMask());
            if (input != null) input.onBrushDragStart(mc, mop);
        }
        if (tool == Tool.PAINTER && (PainterToolState.INSTANCE.invert ^ InputHandler.isCtrlDown()))
            restoringPaint = true;
        lastDragBlock = mopPos;

        // Let tool handle the stroke; fall back to BrushApplicator for standard brush tools.
        PerfTrace.begin("brushStroke tool=" + tool);
        PerfTrace.push("onBrushHeld/applyTool");
        if (input == null || !input.onBrushHeld(mc, mop)) {
            if (tool == Tool.SCULPT_DRAW && InputHandler.isCtrlDown()) {
                SculptToolState.INSTANCE.sculptInvert = !SculptToolState.INSTANCE.sculptInvert;
                try {
                    BrushApplicator.applyTool(mc.theWorld, mop);
                } finally {
                    SculptToolState.INSTANCE.sculptInvert = !SculptToolState.INSTANCE.sculptInvert;
                }
            } else BrushApplicator.applyTool(mc.theWorld, mop);
        }
        PerfTrace.pop();
        PerfTrace.end(16);
    }

    // ── Gizmo drag state ─────────────────────────────────────────────────────

    private void updateClipboardGizmos(ClipboardPlacementState cps, int mx, int my, boolean snap) {
        if (cps.getAxisTranslationGizmo().isDragging()
                || cps.getPlaneTranslationGizmo().isDragging()
                || cps.viewPlaneGizmo.isDragging()) {
            Vec3DDouble anchor = cps.getAxisTranslationGizmo().isDragging()
                    ? cps.getAxisTranslationGizmo().updateDrag(mx, my)
                    : cps.getPlaneTranslationGizmo().isDragging()
                            ? cps.getPlaneTranslationGizmo().updateDrag(mx, my)
                            : cps.viewPlaneGizmo.updateDrag(mx, my);
            if (anchor == null) return;
            Vec3DFloat pos = Vec3DFloat.from(
                    AnchorSnap.toFloat(anchor.x(), snap),
                    AnchorSnap.toFloat(anchor.y(), snap),
                    AnchorSnap.toFloat(anchor.z(), snap));
            cps.translate(
                    cps.command.constrain(cps.anchorF, pos, cps.translationRotation()),
                    Minecraft.getMinecraft().theWorld,
                    cps.snapToGround);
        } else if (cps.getRotationGizmo().isDragging()) {
            Vec3DFloat next =
                    AnchorSnap.applyRotGizmo(cps.getRotationGizmo(), cps.rotDragBase, mx, my, cps.worldRotation);
            if (!next.equals(cps.rot)) {
                cps.rotate(next);
            }
        } else if (cps.getScalingGizmo().isDragging()) {
            float[] result = cps.getScalingGizmo().updateDrag(mx, my, true);
            if (result == null) return;
            ScalingGizmo.Axis axis = cps.getScalingGizmo().getDragAxis();
            float size = result[0];
            Vec3DFloat next = Vec3DFloat.from(
                    axis == ScalingGizmo.Axis.X ? size : cps.scale.x(),
                    axis == ScalingGizmo.Axis.Y ? size : cps.scale.y(),
                    axis == ScalingGizmo.Axis.Z ? size : cps.scale.z());
            if (!next.equals(cps.scale)) {
                cps.resize(next);
            }
        }
    }

    private void updatePlacementGizmos(int mx, int my, boolean snap) {
        ShapePlacementState ps = ShapePlacementState.INSTANCE;
        if (ps.active) {
            if (ps.getAxisTranslationGizmo().isDragging()
                    || ps.getPlaneTranslationGizmo().isDragging()
                    || ps.viewPlaneGizmo.isDragging()) {
                Vec3DDouble anchor = ps.getAxisTranslationGizmo().isDragging()
                        ? ps.getAxisTranslationGizmo().updateDrag(mx, my)
                        : ps.getPlaneTranslationGizmo().isDragging()
                                ? ps.getPlaneTranslationGizmo().updateDrag(mx, my)
                                : ps.viewPlaneGizmo.updateDrag(mx, my);
                if (anchor != null) {
                    ps.anchorF = Vec3DFloat.from(
                            AnchorSnap.toFloat(anchor.x(), snap),
                            AnchorSnap.toFloat(anchor.y(), snap),
                            AnchorSnap.toFloat(anchor.z(), snap));
                    ps.anchor = Vec3DInt.floor(ps.anchorF);
                }
            } else if (ps.getRotationGizmo().isDragging()) {
                Vec3DFloat angles = AnchorSnap.applyRotGizmo(ps.getRotationGizmo(), ps.rotDragBase, mx, my);
                if (angles.minus(ps.rot).abs().max() >= 0.5f) {
                    ps.rot = angles;
                    ps.invalidateGhost();
                }
            } else if (ps.getScalingGizmo().isDragging()) {
                float[] result = ps.getScalingGizmo().updateDrag(mx, my);
                if (result != null) {
                    ScalingGizmo.Axis axis = ps.getScalingGizmo().getDragAxis();
                    if (axis == ScalingGizmo.Axis.X) ps.scale = Vec3DFloat.from(result[0], ps.scale.y(), ps.scale.z());
                    else if (axis == ScalingGizmo.Axis.Y)
                        ps.scale = Vec3DFloat.from(ps.scale.x(), result[0], ps.scale.z());
                    else ps.scale = Vec3DFloat.from(ps.scale.x(), ps.scale.y(), result[0]);
                    ShapeToolState sts = ShapeToolState.INSTANCE;
                    sts.splitDimensions(ps.scaleDragBase);
                    if (axis == ScalingGizmo.Axis.X) {
                        sts.shapeWidth = Math.max(1, Math.round(ps.scaleDragBase.x() * ps.scale.x()));
                        ps.scale = Vec3DFloat.from(1f, ps.scale.y(), ps.scale.z());
                    } else if (axis == ScalingGizmo.Axis.Y) {
                        sts.shapeHeight = Math.max(1, Math.round(ps.scaleDragBase.y() * ps.scale.y()));
                        ps.scale = Vec3DFloat.from(ps.scale.x(), 1f, ps.scale.z());
                    } else {
                        sts.shapeDepth = Math.max(1, Math.round(ps.scaleDragBase.z() * ps.scale.z()));
                        ps.scale = Vec3DFloat.from(ps.scale.x(), ps.scale.y(), 1f);
                    }
                    ps.invalidateGhost();
                }
            }
        }

        MoveToolState ms = MoveToolState.INSTANCE;
        if (ms.active) {
            if (ms.corners.dragging()) ms.corners.update(ms, mx, my);
            else if (ms.getAxisTranslationGizmo().isDragging()
                    || ms.getPlaneTranslationGizmo().isDragging()
                    || ms.viewPlaneGizmo.isDragging()) {
                Vec3DDouble anchor = ms.getAxisTranslationGizmo().isDragging()
                        ? ms.getAxisTranslationGizmo().updateDrag(mx, my)
                        : ms.getPlaneTranslationGizmo().isDragging()
                                ? ms.getPlaneTranslationGizmo().updateDrag(mx, my)
                                : ms.viewPlaneGizmo.updateDrag(mx, my);
                if (anchor != null) {
                    Vec3DFloat snapped = Vec3DFloat.from(
                            AnchorSnap.toFloat(anchor.x(), snap),
                            AnchorSnap.toFloat(anchor.y(), snap),
                            AnchorSnap.toFloat(anchor.z(), snap));
                    ms.delta = ms.command.constrain(ms.delta, snapped.minus(ms.cm), ms.translationRotation());
                    if (ms.snapToGround) ms.dropToGround(Minecraft.getMinecraft().theWorld);
                }
            } else if (ms.getRotationGizmo().isDragging()) {
                Vec3DFloat angles =
                        AnchorSnap.applyRotGizmo(ms.getRotationGizmo(), ms.rotDragBase, mx, my, ms.worldRotation);
                if (angles.minus(ms.rot).abs().max() >= 0.5f) {
                    ms.rotate(angles);
                }
            } else if (ms.getScalingGizmo().isDragging()) {
                float[] result = ms.getScalingGizmo().updateDrag(mx, my, true);
                if (result != null) {
                    ScalingGizmo.Axis axis = ms.getScalingGizmo().getDragAxis();
                    ms.resize(Vec3DFloat.from(
                            axis == ScalingGizmo.Axis.X ? result[0] : ms.scale.x(),
                            axis == ScalingGizmo.Axis.Y ? result[0] : ms.scale.y(),
                            axis == ScalingGizmo.Axis.Z ? result[0] : ms.scale.z()));
                }
            }
        }

        MoveSelectionState mss = MoveSelectionState.INSTANCE;
        if (mss.active) {
            if (mss.rotation.isDragging() || mss.scaling.isDragging()) mss.dragTransform(mx, my);
            else if (mss.centerViewPlane.isDragging()) {
                Vec3DDouble anchor = mss.centerViewPlane.updateDrag(mx, my);
                if (anchor != null) mss.applyCenterDrag(anchor, snap);
            } else if (mss.centerAxis.isDragging()) {
                Vec3DDouble anchor = mss.centerAxis.updateDrag(mx, my);
                if (anchor != null) mss.applyCenterDrag(anchor, snap);
            } else if (mss.centerPlane.isDragging()) {
                Vec3DDouble anchor = mss.centerPlane.updateDrag(mx, my);
                if (anchor != null) mss.applyCenterDrag(anchor, snap);
            } else if (mss.minAxis.isDragging()) {
                Vec3DDouble anchor = mss.minAxis.updateDrag(mx, my);
                if (anchor != null) mss.applyMinDrag(anchor, snap);
            } else if (mss.minPlane.isDragging()) {
                Vec3DDouble anchor = mss.minPlane.updateDrag(mx, my);
                if (anchor != null) mss.applyMinDrag(anchor, snap);
            } else if (mss.maxAxis.isDragging()) {
                Vec3DDouble anchor = mss.maxAxis.updateDrag(mx, my);
                if (anchor != null) mss.applyMaxDrag(anchor, snap);
            } else if (mss.maxPlane.isDragging()) {
                Vec3DDouble anchor = mss.maxPlane.updateDrag(mx, my);
                if (anchor != null) mss.applyMaxDrag(anchor, snap);
            }
        }
    }

    // ── Camera operations ─────────────────────────────────────────────────────

    private void applyRotate(FreecamEntity cam, float rawDX, float rawDY, float scale) {
        FreecamState.INSTANCE.focusedPivot = false;
        cam.rotationYaw += rawDX * scale * 0.15f; // match vanilla: yaw += getDX()
        cam.rotationPitch -= rawDY * scale * 0.15f; // match vanilla: pitch -= getDY()
        cam.rotationPitch = Math.max(-90.0f, Math.min(90.0f, cam.rotationPitch));
    }

    private void applyPan(FreecamEntity cam, float rawDX, float rawDY) {
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch);
        Vec3DDouble rgt = basis[1], up = basis[2];
        FreecamState.INSTANCE.focusedPivot = false;
        float panScale = 0.05f;
        cam.setPosition(
                cam.posX + rgt.x() * rawDX * panScale - up.x() * rawDY * panScale,
                cam.posY - up.y() * rawDY * panScale,
                cam.posZ + rgt.z() * rawDX * panScale - up.z() * rawDY * panScale);
        FreecamState.copyPosition(cam, cam);
    }

    private void startOrbit(FreecamState fs, FreecamEntity cam, Minecraft mc, boolean useCursor) {
        ScaledResolution sr = RenderUtils.scaledResolution();
        ViewportState vp = ViewportRegistry.INSTANCE.active();

        double ndcX, ndcY;
        if (useCursor) {
            ndcX = vp != null
                    ? vp.cursorToNdcX(fs.cursorX, sr.getScaledWidth())
                    : 1.0 - (2.0 * fs.cursorX / sr.getScaledWidth());
            ndcY = vp != null
                    ? vp.cursorToNdcY(fs.cursorY, sr.getScaledHeight())
                    : 1.0 - (2.0 * fs.cursorY / sr.getScaledHeight());
        } else {
            ndcX = 0.0;
            ndcY = 0.0;
        }

        Vec3DDouble[] basis = FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch);
        Vec3DDouble cursorRay = basis[0].plus(basis[1].times(ndcX * fs.projTanHX))
                .plus(basis[2].times(ndcY * fs.projTanHY))
                .normalize();

        if (fs.focusedPivot) {
            fs.orbitNdcX = fs.orbitNdcY = 0;
            fs.orbiting = true;
            return;
        }
        setPivotFromRay(fs, cam, mc, cursorRay);

        fs.orbitNdcX = ndcX;
        fs.orbitNdcY = ndcY;
        // orbitDist = depth of pivot along the cursor ray from the camera.
        // Guarantees C = pivot - orbitDist * cursorRay at start, and applyOrbit preserves this invariant.
        fs.orbitDist = Math.max(
                1.0,
                Vec3DDouble.from(cam.posX, cam.posY, cam.posZ).minus(fs.pivot).length());
        fs.orbiting = true;
    }

    private void applyOrbit(FreecamState fs, FreecamEntity cam, float rawDX, float rawDY, float scale) {
        cam.rotationYaw += rawDX * scale * 0.15f;
        cam.rotationPitch = Math.max(-89.9f, Math.min(89.9f, cam.rotationPitch - rawDY * scale * 0.15f));

        // Recompute the ray through the SAME cursor NDC position with the new camera orientation.
        // Placing the camera at pivot - orbitDist * cursorRay guarantees the pivot projects to
        // (orbitNdcX, orbitNdcY) every frame — the block under the cursor stays fixed on screen.
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch);
        Vec3DDouble cursorRay = basis[0].plus(basis[1].times(fs.orbitNdcX * fs.projTanHX))
                .plus(basis[2].times(fs.orbitNdcY * fs.projTanHY))
                .normalize();
        Vec3DDouble newCamPos = fs.pivot.minus(cursorRay.times(fs.orbitDist));
        cam.setPosition(newCamPos.x(), newCamPos.y(), newCamPos.z());

        // Orbit updates position every render tick, but prevPos and lastTickPos are
        // normally only synced in client ticks. EntityRenderer uses lastTickPos for
        // world-space render offset and prevPos for interpolation — both must match
        // posX each render tick or blocks ghost/lag relative to the camera.
        FreecamState.copyPosition(cam, cam);
    }

    private static void setPivotFromRay(FreecamState fs, FreecamEntity cam, Minecraft mc, Vec3DDouble rd) {
        Vec3DDouble camPos = Vec3DDouble.from(cam.posX, cam.posY, cam.posZ);
        Vec3DDouble endPos = camPos.plus(rd.times(FreecamUtils.REACH));
        Vec3 start = Vec3.createVectorHelper(camPos.x(), camPos.y(), camPos.z());
        Vec3 end = Vec3.createVectorHelper(endPos.x(), endPos.y(), endPos.z());
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(start, end, false);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            fs.pivot = Vec3DDouble.fromVec3(hit.hitVec);
        } else {
            fs.pivot = camPos.plus(rd.times(20));
        }
    }

    // ── World disconnect cleanup ──────────────────────────────────────────────

    @SubscribeEvent
    public void onClientDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        if (DimensiumConfig.logEditorFocus) {
            Dimensium.logger.info(
                    "[Editor focus] Disconnect, resetting editor (active={})", DimensiumEditorMode.INSTANCE.isActive());
        }
        lastDragBlock = null;
        DimensiumEditorMode.INSTANCE.fullReset();
        ReplaceModeState.INSTANCE.active = false;
        ImGuiManager.INSTANCE.clearPendingInput();
        BlockSender.reset();
        PacketHistoryEntry.clearPending();
        ClientEditHistory.INSTANCE.reset();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private boolean isSprinting(Minecraft mc) {
        return Keyboard.isKeyDown(mc.gameSettings.keyBindSprint.getKeyCode());
    }

    private static String toolActionName(Tool tool) {
        return switch (tool) {
            case FREEHAND_DRAW ->
                I18n.format("dimensium.action.draw", I18n.format(BrushState.INSTANCE.brushShape.label));
            case PAINTER -> I18n.format("dimensium.action.paint", I18n.format(BrushState.INSTANCE.brushShape.label));
            case NOISE ->
                I18n.format(
                        "dimensium.action.noise", I18n.format(NoiseToolState.INSTANCE.noiseParams.noiseType().label));
            case GRADIENT ->
                I18n.format("dimensium.action.gradient", I18n.format(GradientToolState.INSTANCE.gradientShape.label));
            case SMOOTH -> I18n.format("dimensium.action.smooth");
            case ELEVATION ->
                I18n.format("dimensium.action.elevation", I18n.format(ElevationToolState.INSTANCE.elevationMode.label));
            case ROCK -> I18n.format("dimensium.action.rock");
            case SHATTER -> I18n.format("dimensium.action.shatter");
            default -> I18n.format("dimensium.action.edit");
        };
    }
}

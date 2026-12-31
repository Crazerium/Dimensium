/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.freecam.FreecamUtils;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.handler.ExtrudeHelper;
import github.thehighcruw.dimensium.editor.handler.TickHandler;
import github.thehighcruw.dimensium.editor.history.ArcLampPreview;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.EditingModeScreen;
import github.thehighcruw.dimensium.editor.overlay.EditorMatrices;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.pipeline.PipelinePreviewState;
import github.thehighcruw.dimensium.editor.tool.ActiveDragState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.ToolRegistry;
import github.thehighcruw.dimensium.editor.tool.creating.fill.FillBrushInput;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.sculpt.SculptBrush;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.ElevationBrush;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.ElevationToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import github.thehighcruw.dimensium.editor.tool.manipulating.modify.ModifyToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.slope.SlopeToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.smooth.SmoothBrushInput;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.painting.gradient.GradientToolState;
import github.thehighcruw.dimensium.editor.tool.painting.painter.PainterBrush;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolRenderer;
import github.thehighcruw.dimensium.editor.window.DistortSelectionWindow;
import github.thehighcruw.dimensium.editor.window.FilterSelectionWindow;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.SmoothSelectionWindow;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec2DFloat;
import github.thehighcruw.dimensium.shared.math.Vec2DInt;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.PerfTrace;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.BuilderTool;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.BuilderToolState.Phase;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import github.thehighcruw.dimensium.world.handler.BuilderToolsHandler;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nonnull;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

@SideOnly(Side.CLIENT)
public class SelectionRenderer {

    public static final SelectionRenderer INSTANCE = new SelectionRenderer();

    private static final FloatBuffer PROJ_BUF = BufferUtils.createFloatBuffer(16);

    // Box-select gizmos — package-private so GuiDimensiumOverlay/OverlayRenderer can access them.
    public static final ViewPlaneGizmo boxPos1ViewPlaneGizmo = new ViewPlaneGizmo();
    public static final ViewPlaneGizmo boxPos2ViewPlaneGizmo = new ViewPlaneGizmo();
    public static final TranslationGizmo boxPos1Gizmo = new TranslationGizmo(false);
    public static final TranslationGizmo boxPos2Gizmo = new TranslationGizmo(false);
    public static final PlaneTranslationGizmo boxPos1PlaneGizmo = new PlaneTranslationGizmo();
    public static final PlaneTranslationGizmo boxPos2PlaneGizmo = new PlaneTranslationGizmo();

    // Center gizmos — move the entire box (both corners) together.
    public static final ViewPlaneGizmo boxCenterViewPlaneGizmo = new ViewPlaneGizmo();
    public static final TranslationGizmo boxCenterGizmo = new TranslationGizmo();
    public static final PlaneTranslationGizmo boxCenterPlaneGizmo = new PlaneTranslationGizmo();
    // Corner positions captured at the start of a center-gizmo drag.
    public Vec3DInt boxCenterDragP1 = Vec3DInt.ZERO;
    public Vec3DInt boxCenterDragP2 = Vec3DInt.ZERO;

    private static final PlacementPreview MOVEMENT = new PlacementPreview();
    private static final PlacementPreview PLACEMENT = new PlacementPreview();

    public static ChangeProposal displayedPaste(ChangeProposal input) {
        return PLACEMENT.displayed(input);
    }

    @SubscribeEvent
    public void onTextureStitch(net.minecraftforge.client.event.TextureStitchEvent.Pre event) {
        ArcLampPreview.stitch(event.map);
    }

    @SubscribeEvent
    public void onTextureReload(net.minecraftforge.client.event.TextureStitchEvent.Post event) {
        TileVisuals.INSTANCE.clearGeometry();
        PLACEMENT.retain(null);
        MOVEMENT.retain(null);
    }

    private final HologramRenderer hologram = new HologramRenderer();

    private long cachedSelVersion = -1;
    private int[] cachedSelWire = null;

    // Magic select preview dedup — rebuild only when cursor moves to a new block.
    private MagicSelectToolState.PreviewKey lastMagicPreview;

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        Minecraft client = Minecraft.getMinecraft();
        if (WorldViewPass.active()) {
            // The auxiliary camera is stationary within this pass. Avoid projecting
            // handles or changing the primary viewport's mouse and selection caches.
            if (ReelSupport.AVAILABLE && ReelPanel.previewCount() > 0) {
                var camera = client.renderViewEntity;
                GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
                try {
                    var eye = Vec3DDouble.from(camera.posX, camera.posY, camera.posZ);
                    for (int i = 0; i < ReelPanel.previewCount(); i++)
                        renderProposalPreview(client, eye, ReelPanel.preview(i), i);
                } finally {
                    GL11.glPopAttrib();
                }
            }
            return;
        }
        boolean active = DimensiumEditorMode.INSTANCE.isActive();
        MOVEMENT.retain(active ? MoveToolState.INSTANCE.preview : null);
        if (!active || ClipboardPlacementState.INSTANCE.preview == null) PASTE_WIRE.clear();
        if (!active || MoveToolState.INSTANCE.preview == null) MOVE_WIRE.clear();
        PLACEMENT.retain(active ? ClipboardPlacementState.INSTANCE.preview : null);
        if (active && OverlayRenderer.hideForScreenshot()) return;
        if (client.thePlayer == null
                || (client.currentScreen != null && !(client.currentScreen instanceof EditingModeScreen))) return;
        if (!active && !DimensiumEditorMode.INSTANCE.isBuilderToolsActive() && !SelectionState.INSTANCE.hasSelection())
            return;
        int depth = active ? EditorMatrices.mark() : -1;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            renderWorld(event);
        } finally {
            GL11.glPopAttrib();
            EditorMatrices.restore(depth, "world overlay");
        }
    }

    private void renderWorld(RenderWorldLastEvent event) {
        boolean cameraMoving = FreecamState.INSTANCE.isMoving();
        boolean gizmoDragging = GuiDimensiumOverlay.anyGizmoDragging();

        PerfTrace.begin("onRenderWorldLast");
        PROJ_BUF.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJ_BUF);
        float m0 = PROJ_BUF.get(0), m5 = PROJ_BUF.get(5);
        if (m0 > 0 && m5 > 0 && !FreecamState.INSTANCE.orthographic) {
            FreecamState.INSTANCE.projTanHX = 1.0f / m0;
            FreecamState.INSTANCE.projTanHY = 1.0f / m5;
        }

        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.thePlayer;
        if (player == null) return;

        float pt = event.partialTicks;
        Entity cam = mc.renderViewEntity != null ? mc.renderViewEntity : player;
        Vec3DDouble camPos = Vec3DDouble.from(
                cam.lastTickPosX + (cam.posX - cam.lastTickPosX) * pt,
                cam.lastTickPosY + (cam.posY - cam.lastTickPosY) * pt,
                cam.lastTickPosZ + (cam.posZ - cam.lastTickPosZ) * pt);

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glLineWidth(1.5f);

        // ── Brush cursor preview ──────────────────────────────────────────────
        PerfTrace.push("brushCursorPreview");
        Tool _previewTool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        boolean _anyModal = ImGuiManager.INSTANCE.anyModalOpen()
                || FilterSelectionWindow.INSTANCE.isOpen()
                || DistortSelectionWindow.INSTANCE.isOpen()
                || SmoothSelectionWindow.INSTANCE.isOpen();
        float _sf = RenderUtils.scaleFactor();
        float _mx = FreecamState.INSTANCE.cursorX * _sf;
        float _my = FreecamState.INSTANCE.cursorY * _sf;
        boolean _mouseOverOtherPanel = OverlayRenderer.TOOL_WINDOW.containsMouse(_mx, _my)
                || MenuBar.INSTANCE.containsMouse(_mx, _my, mc.displayWidth);
        boolean _cursorOnViewport = !_mouseOverOtherPanel
                && (!ImGuiManager.INSTANCE.wantCaptureMouse() || ViewportPanel.INSTANCE.isHovered());
        if (!cameraMoving || _previewTool == Tool.LASSO_SELECT) {
            if (DimensiumEditorMode.INSTANCE.isActive()
                    && _previewTool != Tool.FREEHAND_SELECT
                    && _previewTool != Tool.RULER
                    && !_anyModal
                    && _cursorOnViewport
                    && !TickHandler.INSTANCE.isPaintDragging()) {
                if (_previewTool == Tool.FILL
                        && !ClipboardPlacementState.INSTANCE.active
                        && ChangeProposal.getActiveDrag() == null) {
                    var fill = FillBrushInput.INSTANCE.hoverPreview(mc, RenderUtils.raycastAtCursor());
                    if (fill != null) renderProposalPreview(mc, camPos, fill);
                    else ToolRegistry.toolRenderer(_previewTool).renderWorldPreview(mc, camPos);
                } else if ((_previewTool == Tool.SMOOTH
                                || _previewTool == Tool.SCULPT_DRAW
                                || _previewTool == Tool.PAINTER)
                        && ChangeProposal.getActiveDrag() == null
                        && !ClipboardPlacementState.INSTANCE.active) {
                    ChangeProposal hover = _previewTool == Tool.PAINTER
                            ? PainterBrush.preview(mc.theWorld, RenderUtils.raycastAtCursor())
                            : _previewTool == Tool.SCULPT_DRAW
                                    ? SculptBrush.preview(mc.theWorld, RenderUtils.raycastAtCursor())
                                    : SmoothBrushInput.INSTANCE.hoverPreview(mc, RenderUtils.raycastAtCursor());
                    if (hover != null && !hover.proposed.isEmpty()) renderProposalPreview(mc, camPos, hover);
                    else if (_previewTool != Tool.SCULPT_DRAW)
                        ToolRegistry.toolRenderer(_previewTool).renderWorldPreview(mc, camPos);
                } else ToolRegistry.toolRenderer(_previewTool).renderWorldPreview(mc, camPos);
            }
            if (DimensiumEditorMode.INSTANCE.isActive()
                    && !_anyModal
                    && _cursorOnViewport
                    && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.ELEVATION) {
                renderElevationPreview(mc, camPos);
            }
        }

        // ── Gradient pos1 → cursor / pos2 line ───────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isActive()
                && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.GRADIENT) {
            renderGradientOverlay(mc, player, camPos);
        }

        // ── Slope pos1 → cursor line / pos2 box ──────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isActive() && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.SLOPE) {
            SlopeToolState ss = SlopeToolState.INSTANCE;
            if (ss.hasPos1) {
                MovingObjectPosition smop = RenderUtils.raycastAtCursor();
                if (smop != null && smop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                    Vec3DDouble cursorCenter =
                            WorldUtils.mopToCoord(smop).toDouble().plus(0.5);
                    Vec3DDouble targetPos = ss.hasPos2 ? ss.pos2.toDouble().plus(0.5) : cursorCenter;
                    Vec3DDouble p1 = ss.pos1.toDouble().plus(0.5).minus(camPos);
                    Vec3DDouble p2 = targetPos.minus(camPos);
                    GL11.glColor4f(0.2f, 0.75f, 1.0f, 0.9f);
                    WorldLines.setEye(Vec3DDouble.ZERO);
                    Tessellator sTess = Tessellator.instance;
                    sTess.startDrawingQuads();
                    WorldLines.addSegment(sTess, p1, p2, WorldLines.W_SEL);
                    sTess.draw();
                    // Pos1 box
                    Vec3DDouble pos1Trans = ss.pos1.toDouble().minus(camPos);
                    GL11.glPushMatrix();
                    GL11.glTranslated(pos1Trans.x(), pos1Trans.y(), pos1Trans.z());
                    GL11.glColor4f(0.2f, 0.75f, 1.0f, 1.0f);
                    WorldLines.setEyeForTranslation(pos1Trans);
                    drawBox(0, 0, 0, 1, 1, 1);
                    GL11.glPopMatrix();
                    // Pos2 box while dragging
                    if (ss.hasPos2) {
                        Vec3DDouble pos2Trans = ss.pos2.toDouble().minus(camPos);
                        GL11.glPushMatrix();
                        GL11.glTranslated(pos2Trans.x(), pos2Trans.y(), pos2Trans.z());
                        GL11.glColor4f(0.2f, 0.75f, 1.0f, 0.7f);
                        WorldLines.setEyeForTranslation(pos2Trans);
                        drawBox(0, 0, 0, 1, 1, 1);
                        GL11.glPopMatrix();
                    }
                }
            }
        }

        PerfTrace.pop();
        // ── Proposal previews (fill / extrude / shape / move / drag stroke) ────
        PerfTrace.push("proposalPreviews");
        if (DimensiumEditorMode.INSTANCE.isActive()) {
            Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
            BuilderToolState bts0 = BuilderToolState.INSTANCE;
            if (tool == Tool.EXTRUDE) {
                ExtrudeHelper.INSTANCE.buildExtrudeProposal(mc);
                if (_cursorOnViewport && !_anyModal) drawExtrudeDirection(camPos);
            } else {
                bts0.extrudePreview = null;
                ExtrudeHelper.INSTANCE.resetExtrudeDedup();
            }

            if (tool == Tool.MAGIC_SELECT && _cursorOnViewport) updateMagicSelectPreview(mc);
            else {
                bts0.magicPreview = null;
                lastMagicPreview = null;
            }

            // Rebuild shape proposal before rendering so ShapePlacementState.preview is current.
            ShapePlacementState ps0 = ShapePlacementState.INSTANCE;
            if (ps0.active && tool == Tool.SHAPE) ps0.rebuildIfNeeded();

            if (tool == Tool.PATH) {
                PathToolState pathState = PathToolState.INSTANCE;
                SelectionState sel = SelectionState.INSTANCE;
                List<ClipboardBlock> activeClipboard;
                Vec3DInt activeClipDim;
                if (pathState.stampBlueprint != null) {
                    activeClipboard = pathState.stampBlueprint.offsets();
                    activeClipDim = pathState.stampBlueprint.clipDim();
                } else if (sel.clipboard != null) {
                    activeClipboard = pathState.clipboardBlocks(sel);
                    activeClipDim = sel.clipDim;
                } else {
                    activeClipboard = null;
                    activeClipDim = Vec3DInt.ZERO;
                }
                pathState.rebuildIfNeeded(SelectedBlockState.INSTANCE.selectedBlock, activeClipboard, activeClipDim);
            }

            if (tool == Tool.MODELLING) {
                ModellingToolState mts = ModellingToolState.INSTANCE;
                mts.rebuildIfNeeded(SelectedBlockState.INSTANCE.selectedBlock);
            }

            if (StackPlacement.INSTANCE.active() && StackPlacement.INSTANCE.preview != null)
                renderProposalPreview(mc, camPos, StackPlacement.INSTANCE.preview);
            if (bts0.fillPreview != null) renderProposalPreview(mc, camPos, bts0.fillPreview);
            if (bts0.extrudePreview != null) renderProposalPreview(mc, camPos, bts0.extrudePreview);
            if (ps0.preview != null) renderProposalPreview(mc, camPos, ps0.preview);
            // Building the wire mesh on every partial Distort result would defeat the frame budget.
            if (ActiveDragState.INSTANCE.activeDrag != null && !EditorWork.active())
                renderProposalPreview(mc, camPos, ActiveDragState.INSTANCE.activeDrag);
            if (tool == Tool.PATH && PathToolState.INSTANCE.preview != null)
                renderProposalPreview(mc, camPos, PathToolState.INSTANCE.preview);
            if (tool == Tool.MODELLING && ModellingToolState.INSTANCE.preview != null)
                renderProposalPreview(mc, camPos, ModellingToolState.INSTANCE.preview);
            if (tool == Tool.STAMP && StampBrushInput.INSTANCE.dragPreview != null)
                renderProposalPreview(mc, camPos, StampBrushInput.INSTANCE.dragPreview);
            if (PipelinePreviewState.INSTANCE.preview != null)
                renderProposalPreview(mc, camPos, PipelinePreviewState.INSTANCE.preview);
            renderPanelPreviews(mc, camPos);
        }

        PerfTrace.pop();
        // ── Selection rendering ───────────────────────────────────────────────
        PerfTrace.push("selectionRender");
        SelectionState sel = SelectionState.INSTANCE;

        // Tool-change commit: if the user left SELECT while a box was confirmed, apply it now.
        if (sel.boxConfirmed && DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.SELECT) {
            GuiDimensiumOverlay.commitBoxSelection(sel, BoxSelectToolState.INSTANCE);
        }

        // Render the live selection tool last so its outline wins on overlapping edges.
        renderSelection(mc, sel, camPos);
        if (DimensiumEditorMode.INSTANCE.isActive() && !_anyModal && _cursorOnViewport) {
            if ((_previewTool == Tool.FREEHAND_SELECT || _previewTool == Tool.RULER)
                    && !cameraMoving
                    && !TickHandler.INSTANCE.isPaintDragging())
                ToolRegistry.toolRenderer(_previewTool).renderWorldPreview(mc, camPos);
            if (_previewTool == Tool.MAGIC_SELECT)
                renderMagicPreview(mc, camPos, BuilderToolState.INSTANCE.magicPreview);
        }

        // ── Live drag preview: pos1 anchor + AABB to cursor ──────────────────
        boolean selectToolActive = DimensiumEditorMode.INSTANCE.isActive()
                && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.SELECT;
        boolean builderActive = DimensiumEditorMode.INSTANCE.isBuilderToolsActive();
        if (!selectToolActive && !builderActive) {
            sel.pendingPos1 = false;
            sel.boxConfirmed = false;
        }
        boolean subtract =
                selectToolActive && (sel.pendingPos1 || sel.boxConfirmed) && subtractSelection(sel.boxConfirmed);
        if (sel.pendingPos1) {
            Vec3DDouble pendingTrans = sel.pendingPos.toDouble().minus(camPos);
            GL11.glPushMatrix();
            GL11.glTranslated(pendingTrans.x(), pendingTrans.y(), pendingTrans.z());
            WorldLines.setEyeForTranslation(pendingTrans);
            if (DimensiumConfig.contrastSelection && selectToolActive && !subtract)
                drawBox(.09f, .09f, .09f, .91f, .91f, .91f);
            else drawLiveBox(1, 1, 1, 1, subtract);
            GL11.glPopMatrix();

            MovingObjectPosition bxMop;
            if (builderActive && !DimensiumEditorMode.INSTANCE.isActive()) {
                bxMop = FreecamUtils.rayTrace(mc, FreecamUtils.REACH);
            } else {
                bxMop = RenderUtils.raycastAtCursor();
            }
            if (bxMop != null && bxMop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                Vec3DInt mopPos = Vec3DInt.from(bxMop.blockX, bxMop.blockY, bxMop.blockZ);
                Vec3DInt mn = sel.pendingPos.min(mopPos);
                Vec3DInt mx = sel.pendingPos.max(mopPos).plus(1);
                Vec3DDouble dragTrans = mn.toDouble().minus(camPos);
                GL11.glPushMatrix();
                GL11.glTranslated(dragTrans.x(), dragTrans.y(), dragTrans.z());
                WorldLines.setEyeForTranslation(dragTrans);
                drawLiveBox(mx.x() - mn.x(), mx.y() - mn.y(), mx.z() - mn.z(), 0.55f, subtract);
                GL11.glPopMatrix();
            }
        }

        // ── Box confirmed: frozen AABB + pos1/pos2 gizmos ────────────────────
        if (sel.boxConfirmed && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.SELECT) {
            Vec3DInt mn = sel.pendingPos.min(sel.pendingPos2);
            Vec3DInt mx = sel.pendingPos.max(sel.pendingPos2).plus(1);
            Vec3DDouble boxTrans = mn.toDouble().minus(camPos);
            GL11.glPushMatrix();
            GL11.glTranslated(boxTrans.x(), boxTrans.y(), boxTrans.z());
            WorldLines.setEyeForTranslation(boxTrans);
            if (ViewState.INSTANCE.showSelection || gizmoDragging)
                drawLiveBox(mx.x() - mn.x(), mx.y() - mn.y(), mx.z() - mn.z(), 0.9f, subtract);
            GL11.glPopMatrix();
            if (!cameraMoving || gizmoDragging) {
                boxPos1Gizmo.axisFlip[0] = sel.pendingPos.x() <= sel.pendingPos2.x() ? -1f : 1f;
                boxPos1Gizmo.axisFlip[1] = sel.pendingPos.y() <= sel.pendingPos2.y() ? -1f : 1f;
                boxPos1Gizmo.axisFlip[2] = sel.pendingPos.z() <= sel.pendingPos2.z() ? -1f : 1f;
                boxPos2Gizmo.axisFlip[0] = -boxPos1Gizmo.axisFlip[0];
                boxPos2Gizmo.axisFlip[1] = -boxPos1Gizmo.axisFlip[1];
                boxPos2Gizmo.axisFlip[2] = -boxPos1Gizmo.axisFlip[2];
                System.arraycopy(boxPos1Gizmo.axisFlip, 0, boxPos1PlaneGizmo.axisFlip, 0, 3);
                System.arraycopy(boxPos2Gizmo.axisFlip, 0, boxPos2PlaneGizmo.axisFlip, 0, 3);
                Vec3DDouble pos1Center = sel.pendingPos.toDouble().plus(0.5);
                Vec3DDouble pos2Center = sel.pendingPos2.toDouble().plus(0.5);
                boxPos1ViewPlaneGizmo.render(pos1Center, camPos);
                boxPos2ViewPlaneGizmo.render(pos2Center, camPos);
                boxPos1PlaneGizmo.render(pos1Center, camPos, Vec3DFloat.ZERO);
                boxPos1Gizmo.render(pos1Center, camPos, Vec3DFloat.ZERO);
                boxPos2PlaneGizmo.render(pos2Center, camPos, Vec3DFloat.ZERO);
                boxPos2Gizmo.render(pos2Center, camPos, Vec3DFloat.ZERO);
                Vec3DDouble cWorld = sel.pendingPos
                        .toDouble()
                        .plus(sel.pendingPos2.toDouble())
                        .times(0.5)
                        .plus(0.5);
                boxCenterViewPlaneGizmo.render(cWorld, camPos);
                boxCenterPlaneGizmo.render(cWorld, camPos, Vec3DFloat.ZERO);
                boxCenterGizmo.render(cWorld, camPos, Vec3DFloat.ZERO);
            }
        }

        PerfTrace.pop();
        // ── Builder tools hologram + smear preview ────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isBuilderToolsActive()) {
            BuilderToolState bts = BuilderToolState.INSTANCE;
            if (bts.phase == Phase.CONFIRMING && bts.activeTool == BuilderTool.ERASE && sel.hasSelection()) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 400.0);
                GL11.glPushMatrix();
                GL11.glTranslated(sel.minX() - camPos.x(), sel.minY() - camPos.y(), sel.minZ() - camPos.z());
                GL11.glColor4f(1.0f, 0.15f, 0.15f, 0.10f + pulse * 0.06f);
                drawFilledBox(sel.width(), sel.height(), sel.depth());
                GL11.glColor4f(1.0f, 0.2f, 0.2f, 0.85f);
                GL11.glLineWidth(2.0f);
                drawBox(0, 0, 0, sel.width(), sel.height(), sel.depth());
                GL11.glColor4f(1.0f, 1.0f, 1.0f, pulse * 0.25f);
                GL11.glLineWidth(1.0f);
                drawBox(-0.02f, -0.02f, -0.02f, sel.width() + 0.02f, sel.height() + 0.02f, sel.depth() + 0.02f);
                GL11.glPopMatrix();
            } else if (bts.phase == Phase.MANIPULATING && sel.hasSelection() && sel.clipboard != null) {
                PerfTrace.begin("builder MANIPULATING render tool=" + bts.activeTool);
                if (bts.activeTool == BuilderTool.SMEAR) {
                    PerfTrace.push("buildSmearPreview");
                    BuilderToolsHandler.buildSmearPreview(mc, sel, bts);
                    PerfTrace.pop();
                    if (bts.smearPreview != null) {
                        PerfTrace.push("renderSmearPreview");
                        renderProposalPreview(mc, camPos, bts.smearPreview);
                        PerfTrace.pop();
                    }
                } else {
                    bts.smearPreview = null;
                    PerfTrace.push("hologram.render");
                    hologram.render(mc, sel, bts, camPos);
                    PerfTrace.pop();
                }

                PerfTrace.end(16);
            } else {
                bts.smearPreview = null;
            }
        }

        // ── Shape placement gizmos + remaining ────────────────────────────
        PerfTrace.push("gizmosAndRemainder");
        // ── Shape placement gizmos ────────────────────────────────────────────
        ShapePlacementState ps = ShapePlacementState.INSTANCE;
        if (ps.active) {
            if (DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.SHAPE) {
                ps.cancel();
            } else if (!cameraMoving || gizmoDragging) {
                ps.rebuildIfNeeded();
                Vec3DDouble psCenter = ps.center();
                ps.viewPlaneGizmo.render(psCenter, camPos);
                ps.getPlaneTranslationGizmo().render(psCenter, camPos, ps.rot);
                ps.getAxisTranslationGizmo().render(psCenter, camPos, ps.rot);
                ps.getScalingGizmo().render(psCenter, camPos, ps.rot);
                ps.getRotationGizmo().render(psCenter, camPos, ps.rot);
            }
        }

        // ── Clipboard paste placement ghost + gizmo ───────────────────────────
        ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
        if (cps.active) {
            cps.command.update(cps);
            if (cps.preview != null && cps.showPreview) renderProposalPreview(mc, camPos, cps.preview);
            if (MirrorOrigin.editing() == null
                    && TransformPivot.editing() == null
                    && (!cameraMoving || gizmoDragging)) {
                Vec3DDouble cpsCenter = cps.center();
                if (cps.command.handles()) {
                    int axis = cps.command.visibleAxis();
                    if (cps.command.scaling) cps.getScalingGizmo().render(cpsCenter, camPos, cps.scalingAxes(), axis);
                    else if (cps.command.rotating)
                        cps.getRotationGizmo().render(cpsCenter, camPos, cps.rotationAxes(), axis);
                    else {
                        cps.viewPlaneGizmo.render(cpsCenter, camPos);
                        cps.getAxisTranslationGizmo().render(cpsCenter, camPos, cps.translationRotation(), axis);
                    }
                } else {
                    cps.viewPlaneGizmo.render(cpsCenter, camPos);
                    cps.getPlaneTranslationGizmo().render(cpsCenter, camPos, cps.translationRotation());
                    cps.getAxisTranslationGizmo().render(cpsCenter, camPos, cps.translationRotation());
                    cps.getScalingGizmo().render(cpsCenter, camPos, cps.scalingAxes());
                    cps.getRotationGizmo().render(cpsCenter, camPos, cps.rotationAxes());
                }
            }
        }

        TerrainClient.draw(camPos);
        renderMove(mc, sel, camPos, cameraMoving, gizmoDragging);

        renderStack(sel, camPos, cameraMoving, gizmoDragging);

        // ── Move-selection gizmos (moves selection, not blocks) ───────────────
        renderSelectionHandles(sel, camPos, cameraMoving, gizmoDragging);

        // ── Modify tool preview ───────────────────────────────────────────────
        ModifyToolState mods = ModifyToolState.INSTANCE;
        if (DimensiumEditorMode.INSTANCE.isActive() && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODIFY) {
            mods.rebuildIfNeeded(sel, mc.theWorld);
            if (mods.preview != null) renderProposalPreview(mc, camPos, mods.preview);
            if (mods.mode == ModifyToolState.ModifyMode.TWIST && sel.hasSelection()) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                renderTwistVisual(mods, sel, camPos);
            } else if (mods.mode == ModifyToolState.ModifyMode.REVOLVE) {
                mods.getAxisTranslationGizmo().getProjection().capture(camPos);
                if (mods.revolveCenter != null) {
                    GL11.glDisable(GL11.GL_TEXTURE_2D);
                    renderPointBox(mods.revolveCenter, 1f, 0.85f, 0.2f, camPos);
                    renderRevolveVisual(mods, camPos);
                    if (!cameraMoving || gizmoDragging) {
                        Vec3DDouble centerWorld = mods.revolveCenter.toDouble().plus(0.5);
                        mods.getPlaneTranslationGizmo().render(centerWorld, camPos, Vec3DFloat.ZERO);
                        mods.getAxisTranslationGizmo().render(centerWorld, camPos, Vec3DFloat.ZERO);
                    }
                }
            }
        } else {
            mods.cancel();
        }

        // ── Modelling tool point rendering ────────────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isActive()
                && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODELLING) {
            ModellingToolState mts = ModellingToolState.INSTANCE;
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            for (int r = 0; r < mts.rows.size(); r++) {
                List<ModellingToolState.ModelPoint> row = mts.rows.get(r);
                // Lines within row
                List<Vec3DInt> rowXyz = new ArrayList<>(row.size());
                for (ModellingToolState.ModelPoint p : row) rowXyz.add(p.pos());
                renderLineStrip(rowXyz, camPos);
                // Point boxes
                for (int c = 0; c < row.size(); c++) {
                    ModellingToolState.ModelPoint mpt = row.get(c);
                    boolean ptSel = r == mts.selectedRow && c == mts.selectedPoint;
                    boolean activeRow = r == mts.currentRowIndex;
                    float pr = ptSel ? 1.0f : activeRow ? 0.80f : 0.55f;
                    float pg = ptSel ? 0.80f : activeRow ? 0.55f : 0.50f;
                    float pb = ptSel ? 0.20f : activeRow ? 0.90f : 0.65f;
                    renderPointBox(mpt.pos(), pr, pg, pb, camPos);
                }
            }
            // Capture GL matrices unconditionally so GizmoProjection is valid for findNearestPointOnScreen
            // even before any point is selected (gizmo.render only captures when selectedPointObj != null).
            mts.getAxisTranslationGizmo().getProjection().capture(camPos);
            // Gizmo on selected point
            ModellingToolState.ModelPoint mSelPt = mts.selectedPointObj();
            if (mSelPt != null && (!cameraMoving || gizmoDragging)) {
                Vec3DDouble selPtCenter = mSelPt.pos().toDouble().plus(0.5);
                mts.getPlaneTranslationGizmo().render(selPtCenter, camPos, Vec3DFloat.ZERO);
                mts.getAxisTranslationGizmo().render(selPtCenter, camPos, Vec3DFloat.ZERO);
            }
            // Lines between adjacent rows (column-matched)
            if (mts.rows.size() >= 2) {
                GL11.glLineWidth(1.0f);
                GL11.glBegin(GL11.GL_LINES);
                GL11.glColor4f(0.70f, 0.55f, 0.90f, 0.4f);
                for (int r = 0; r + 1 < mts.rows.size(); r++) {
                    List<ModellingToolState.ModelPoint> rowA = mts.rows.get(r);
                    List<ModellingToolState.ModelPoint> rowB = mts.rows.get(r + 1);
                    int maxC = Math.min(rowA.size(), rowB.size());
                    for (int c = 0; c < maxC; c++) {
                        Vec3DDouble av = rowA.get(c).pos().toDouble().plus(0.5).minus(camPos);
                        Vec3DDouble bv = rowB.get(c).pos().toDouble().plus(0.5).minus(camPos);
                        GL11.glVertex3d(av.x(), av.y(), av.z());
                        GL11.glVertex3d(bv.x(), bv.y(), bv.z());
                    }
                }
                GL11.glEnd();
            }
        }

        // ── Path tool point rendering ─────────────────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isActive() && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH) {
            PathToolState pathState = PathToolState.INSTANCE;
            // Capture GL matrices here unconditionally so GizmoProjection is valid even
            // before any point is selected (gizmo.render only captures when selectedIndex >= 0).
            pathState.getAxisTranslationGizmo().getProjection().capture(camPos);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            if (pathState.curve.size() > 1) {
                GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_CURRENT_BIT);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glColor4f(0.2f, 0.95f, 1f, 0.95f);
                GL11.glLineWidth(1.5f);
                GL11.glBegin(GL11.GL_LINE_STRIP);
                for (Vec3DDouble point : pathState.curve) {
                    GL11.glVertex3d(point.x() - camPos.x(), point.y() - camPos.y(), point.z() - camPos.z());
                }
                GL11.glEnd();
                GL11.glPopAttrib();
            }
            for (int i = 0; i < pathState.points.size(); i++) {
                PathToolState.PathPoint pathPt = pathState.points.get(i);
                boolean ptSel = i == pathState.selectedIndex;
                renderPointBox(pathPt.pos, ptSel ? 1.0f : 0.55f, ptSel ? 0.85f : 0.70f, 1.0f, camPos);
            }
            if (pathState.selectedIndex >= 0 && !pathState.points.isEmpty() && (!cameraMoving || gizmoDragging)) {
                PathToolState.PathPoint selPt = pathState.selectedPoint();
                if (selPt != null) {
                    Vec3DDouble selPtCenter = pathState.handleCenter();
                    if (pathState.movingStamp())
                        pathState.stampRing.render(selPtCenter, camPos, pathState.stampAngles());
                    pathState.getPlaneTranslationGizmo().render(selPtCenter, camPos, pathState.handleRotation());
                    pathState.getAxisTranslationGizmo().render(selPtCenter, camPos, pathState.handleRotation());
                }
            }
        }

        PerfTrace.pop();

        // ── Orbit pivot marker ────────────────────────────────────────────────────
        var editingPivot = TransformPivot.editing();
        if (editingPivot != null) editingPivot.arrows.render(editingPivot.point(), camPos, Vec3DFloat.ZERO);
        var mirror = MirrorOrigin.current();
        if (DimensiumEditorMode.INSTANCE.isActive() && mirror != null && mirror.point() != null) {
            if (DimensiumConfig.showMirrorPlane && mirror.enabled()) renderMirrorPlanes(mirror, camPos);
            renderOrbitPivot(mirror.point(), camPos);
            if (MirrorOrigin.editing() != null) mirror.arrows.render(mirror.point(), camPos, Vec3DFloat.ZERO);
        }
        if (FreecamState.INSTANCE.orbiting) {
            renderOrbitPivot(FreecamState.INSTANCE.pivot, camPos);
        }

        if (DimensiumEditorMode.INSTANCE.isActive()) {
            RulerToolRenderer.renderLines(mc, camPos);
            if (DimensiumConfig.showMeasurements) RulerToolRenderer.measure(mc, sel, camPos);
        }
        PerfTrace.end(16);
    }

    private static void renderSelectionHandles(
            SelectionState sel, Vec3DDouble camPos, boolean cameraMoving, boolean gizmoDragging) {
        MoveSelectionState mss = MoveSelectionState.INSTANCE;
        if (mss.active) {
            if (!sel.hasSelection()
                    || mss.capturedSelVersion != sel.renderVersion
                    || (mss.autoEdit
                            && (DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.SELECT
                                    || ClipboardPlacementState.INSTANCE.active
                                    || StackPlacement.INSTANCE.active()))) {
                mss.cancel();
            } else {
                Vec3DInt msMin = mss.proposedMin.min(mss.proposedMax);
                Vec3DInt msMax = mss.proposedMin.max(mss.proposedMax);
                Vec3DDouble mssTrans = msMin.toDouble().minus(camPos);
                GL11.glPushMatrix();
                GL11.glTranslated(mssTrans.x(), mssTrans.y(), mssTrans.z());
                var half = msMax.minus(msMin).plus(1).toDouble().times(.5);
                GL11.glTranslated(half.x(), half.y(), half.z());
                GL11.glRotatef(mss.angles.z(), 0, 0, 1);
                GL11.glRotatef(mss.angles.y(), 0, 1, 0);
                GL11.glRotatef(mss.angles.x(), 1, 0, 0);
                GL11.glTranslated(-half.x(), -half.y(), -half.z());
                WorldLines.setEyeForTranslation(mssTrans);
                GL11.glColor4f(0.6f, 0.9f, 1.0f, 0.9f);
                GL11.glLineWidth(2.0f);
                if (ViewState.INSTANCE.showSelection || mss.isAnyGizmoDragging())
                    drawBox(0, 0, 0, msMax.x() - msMin.x() + 1, msMax.y() - msMin.y() + 1, msMax.z() - msMin.z() + 1);
                GL11.glLineWidth(1.5f);
                GL11.glPopMatrix();
                if (!cameraMoving || gizmoDragging) {
                    Vec3DDouble center = mss.centerWorldPos();
                    mss.centerViewPlane.render(center, camPos);
                    mss.centerPlane.render(center, camPos, Vec3DFloat.ZERO);
                    mss.centerAxis.render(center, camPos, Vec3DFloat.ZERO);
                    mss.rotation.render(center, camPos, mss.angles);
                    mss.scaling.render(center, camPos, mss.angles);
                    mss.pickCorner(FreecamState.INSTANCE.cursorX, FreecamState.INSTANCE.cursorY);
                    if (mss.isCuboid && !mss.transformed() && mss.cornerVisible) {
                        mss.configureMinGizmoFlips();
                        mss.configureMaxGizmoFlips();
                        Vec3DDouble minPos = mss.minWorldPos();
                        Vec3DDouble maxPos = mss.maxWorldPos();
                        mss.minPlane.render(minPos, camPos, Vec3DFloat.ZERO);
                        mss.minAxis.render(minPos, camPos, Vec3DFloat.ZERO);
                        if (!mss.autoEdit) {
                            mss.maxPlane.render(maxPos, camPos, Vec3DFloat.ZERO);
                            mss.maxAxis.render(maxPos, camPos, Vec3DFloat.ZERO);
                        }
                    }
                }
            }
        }
    }

    private static void renderMove(
            Minecraft mc, SelectionState sel, Vec3DDouble camPos, boolean cameraMoving, boolean gizmoDragging) {
        MoveToolState ms = MoveToolState.INSTANCE;
        if (ClipboardPlacementState.INSTANCE.active
                || !DimensiumEditorMode.INSTANCE.isActive()
                || DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.MOVE
                || !sel.hasSelection()
                || ms.failedVersion == sel.renderVersion) {
            if (ms.active) ms.cancel();
            return;
        }
        if (ms.submittedVersion == sel.renderVersion) {
            ms.updateMask();
            if (ms.active && ms.preview != null && ViewState.INSTANCE.showSelection)
                renderProposalPreview(mc, camPos, ms.preview);
            return;
        }
        if (!ms.active || ms.capturedSelVersion != sel.renderVersion) ms.activate(sel, mc.theWorld);
        if (!ms.active) return;
        ms.command.update(ms);
        ms.rebuildIfNeeded();
        ms.updateMask();
        boolean boundsOnly = ms.showingOriginal() && sel.size() > 4096;
        if (ms.preview != null && ViewState.INSTANCE.showSelection && !boundsOnly) {
            renderProposalPreview(mc, camPos, ms.preview);
        }
        if (ViewState.INSTANCE.showSelection && (!ms.hidingSource() || boundsOnly)) {
            float movePulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 400.0);
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(sel.minX() - camPos.x(), sel.minY() - camPos.y(), sel.minZ() - camPos.z());
                GL11.glColor4f(1.0f, 0.15f, 0.15f, 0.10f + movePulse * 0.06f);
                if (!boundsOnly && !ViewState.INSTANCE.outlineOnly)
                    drawFilledBox(sel.width(), sel.height(), sel.depth());
                GL11.glColor4f(1.0f, 0.2f, 0.2f, 0.85f);
                GL11.glLineWidth(2.0f);
                drawBox(0, 0, 0, sel.width(), sel.height(), sel.depth());
                GL11.glColor4f(1.0f, 1.0f, 1.0f, movePulse * 0.25f);
                GL11.glLineWidth(1.0f);
                drawBox(-0.02f, -0.02f, -0.02f, sel.width() + 0.02f, sel.height() + 0.02f, sel.depth() + 0.02f);
            } finally {
                GL11.glPopMatrix();
            }
        }
        if (MirrorOrigin.editing() == null && (!cameraMoving || gizmoDragging)) {
            Vec3DDouble gizmoPos = ms.gizmoPos();
            ms.corners.render(ms, camPos);
            if (ms.command.handles()) {
                if (ms.command.scaling)
                    ms.getScalingGizmo().render(gizmoPos, camPos, ms.scalingAxes(), ms.command.visibleAxis());
                else if (ms.command.rotating)
                    ms.getRotationGizmo().render(gizmoPos, camPos, ms.rotationAxes(), ms.command.visibleAxis());
                else {
                    ms.viewPlaneGizmo.render(gizmoPos, camPos);
                    ms.getAxisTranslationGizmo()
                            .render(gizmoPos, camPos, ms.translationRotation(), ms.command.visibleAxis());
                }
            } else {
                ms.viewPlaneGizmo.render(gizmoPos, camPos);
                ms.getPlaneTranslationGizmo().render(gizmoPos, camPos, ms.translationRotation());
                ms.getAxisTranslationGizmo().render(gizmoPos, camPos, ms.translationRotation());
                ms.getScalingGizmo().render(gizmoPos, camPos, ms.scalingAxes());
                ms.getRotationGizmo().render(gizmoPos, camPos, ms.rotationAxes());
            }
        }
    }

    private void renderSelection(Minecraft mc, SelectionState sel, Vec3DDouble camPos) {
        if (sel.hasSelection()
                && ViewState.INSTANCE.showSelection
                && !(MoveToolState.INSTANCE.active && MoveToolState.INSTANCE.hidingSource())) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 500.0);
            int count = sel.size();

            if (count <= DimensiumConfig.maxSelectionRenderBlocks) {
                if (!ViewState.INSTANCE.outlineOnly) {
                    // Opaque textured pass — polygon offset -3,-3 to win over world geometry.
                    GL11.glEnable(GL11.GL_DEPTH_TEST);
                    GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                    GL11.glPolygonOffset(-3.0f, -3.0f);
                    GL11.glEnable(GL11.GL_TEXTURE_2D);
                    mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
                    GL11.glDisable(GL11.GL_LIGHTING);
                    GL11.glEnable(GL11.GL_CULL_FACE);
                    GL11.glFrontFace(GL11.GL_CW);

                    Set<Long> selBlocks = sel.getSelectedBlocks();
                    Vec3DInt selOrigin = sel.min();
                    Vec3DDouble selTrans = selOrigin.toDouble().minus(camPos);

                    GL11.glPushMatrix();
                    GL11.glTranslated(selTrans.x(), selTrans.y(), selTrans.z());

                    Tessellator t = Tessellator.instance;
                    List<Vec3DInt> selPositions = new ArrayList<>(count);
                    for (long key : selBlocks) {
                        var at = SelectionState.unpack(key);
                        if (!TileMaterial.shape(WorldUtils.getBlock(mc.theWorld, at)))
                            selPositions.add(at.minus(selOrigin));
                    }
                    GhostRenderer.renderBlocksPass(t, new OffsetBlockAccess(mc.theWorld, selOrigin), selPositions);
                    GL11.glDisable(GL11.GL_TEXTURE_2D);

                    // Glow pass — slightly more negative offset than opaque so no z-fighting.
                    // glDepthMask(false): glow quads never occlude each other at crease edges.
                    GL11.glPolygonOffset(-4.0f, -4.0f);
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                    GL11.glDepthFunc(GL11.GL_LEQUAL);
                    GL11.glDepthMask(false);
                    GL11.glColor4f(0.30f, 1.0f, 0.80f, 0.06f + 0.08f * pulse);
                    t.startDrawingQuads();
                    int batched = 0;
                    for (long key : selBlocks) {
                        Vec3DInt bv = SelectionState.unpack(key);
                        Block b = WorldUtils.getBlock(mc.theWorld, bv);
                        if (b == null || b == Blocks.air || TileMaterial.shape(b)) continue;
                        Vec3DInt local = bv.minus(selOrigin);
                        for (int face = 0; face < 6; face++) {
                            long nk = SelectionState.pack(
                                    bv.plus(GhostRenderer.NX[face], GhostRenderer.NY[face], GhostRenderer.NZ[face]));
                            if (!selBlocks.contains(nk)) {
                                GhostRenderer.addSingleFace(t, local, face, 0.02f);
                                if (++batched % GhostRenderer.BATCH_SIZE == 0) {
                                    t.draw();
                                    t.startDrawingQuads();
                                }
                            }
                        }
                    }
                    t.draw();
                    GL11.glDepthMask(true);
                    GL11.glDepthFunc(GL11.GL_LESS);
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

                    GL11.glPopMatrix();
                    GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
                    GL11.glPolygonOffset(0.0f, 0.0f);
                    GL11.glDisable(GL11.GL_DEPTH_TEST);
                    GL11.glDisable(GL11.GL_CULL_FACE);
                }
                GL11.glColor4f(1.0f, 1.0f, 1.0f, 0.65f + 0.25f * pulse);
                GL11.glLineWidth(1.8f);
                updateSelWireframeCache(sel);
                drawSelWireframe(camPos);
            } else {
                Vec3DDouble selTrans = sel.min().toDouble().minus(camPos);
                GL11.glPushMatrix();
                GL11.glTranslated(selTrans.x(), selTrans.y(), selTrans.z());
                WorldLines.setEyeForTranslation(selTrans);
                GL11.glColor4f(1.0f, 1.0f, 1.0f, 0.06f + pulse * 0.04f);
                if (!ViewState.INSTANCE.outlineOnly) drawFilledBox(sel.width(), sel.height(), sel.depth());
                GL11.glColor4f(1.0f, 1.0f, 1.0f, 0.85f);
                if (!DimensiumConfig.contrastSelection) drawBox(0, 0, 0, sel.width(), sel.height(), sel.depth());
                GL11.glPopMatrix();
            }

            // Inverting the same edge twice would restore the original background.
            boolean outlinedBox = DimensiumConfig.contrastSelection
                    && DimensiumEditorMode.INSTANCE.isActive()
                    && count <= DimensiumConfig.maxSelectionRenderBlocks
                    && (long) sel.width() * sel.height() * sel.depth() == count;
            if (!outlinedBox) {
                Vec3DDouble selOutlineTrans = sel.min().toDouble().minus(camPos);
                GL11.glPushMatrix();
                GL11.glTranslated(selOutlineTrans.x(), selOutlineTrans.y(), selOutlineTrans.z());
                WorldLines.setEyeForTranslation(selOutlineTrans);
                // Contrast is applied once per outline by WorldLines.
                GL11.glColor4f(1.0f, 1.0f, 1.0f, DimensiumConfig.contrastSelection ? 0.95f : pulse * 0.4f);
                drawBox(-0.01f, -0.01f, -0.01f, sel.width() + 0.01f, sel.height() + 0.01f, sel.depth() + 0.01f);
                GL11.glPopMatrix();
            }
        }
    }

    private static void renderMirrorPlanes(MirrorOrigin mirror, Vec3DDouble camera) {
        Vec3DFloat size = Vec3DFloat.ONE.times((float) DimensiumConfig.mirrorSize);
        if (DimensiumConfig.fitMirrorPlane && mirror == MirrorOrigin.PASTE) {
            var cp = ClipboardPlacementState.INSTANCE;
            size = TransformPivot.dimensions(cp.clipDim, cp.scale);
        } else if (DimensiumConfig.fitMirrorPlane && mirror == MirrorOrigin.MOVE) {
            var sel = SelectionState.INSTANCE;
            size = TransformPivot.dimensions(
                    Vec3DInt.from(sel.width(), sel.height(), sel.depth()), MoveToolState.INSTANCE.scale);
        }
        var center = mirror.point().minus(camera);
        GL11.glPushAttrib(
                GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(center.x(), center.y(), center.z());
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            float[] half = {size.x() * .5f, size.y() * .5f, size.z() * .5f};
            for (int axis = 0; axis < 3; axis++) {
                if (!mirror.axis(axis)) continue;
                float[] xyz = new float[3];
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                GL11.glColor4f(axis == 0 ? 1 : .2f, axis == 1 ? 1 : .3f, axis == 2 ? 1 : .3f, .23f);
                GL11.glBegin(GL11.GL_QUADS);
                for (int i = 0; i < 4; i++) {
                    xyz[u] = i == 0 || i == 3 ? -half[u] : half[u];
                    xyz[v] = i < 2 ? -half[v] : half[v];
                    GL11.glVertex3f(xyz[0], xyz[1], xyz[2]);
                }
                GL11.glEnd();
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void renderOrbitPivot(Vec3DDouble pivot, Vec3DDouble camPos) {
        float arm = 0.4f;
        double rx = pivot.x() - camPos.x();
        double ry = pivot.y() - camPos.y();
        double rz = pivot.z() - camPos.z();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glLineWidth(2.0f);
        GL11.glColor4f(1.0f, 0.65f, 0.1f, 0.9f);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex3d(rx - arm, ry, rz);
        GL11.glVertex3d(rx + arm, ry, rz);
        GL11.glVertex3d(rx, ry - arm, rz);
        GL11.glVertex3d(rx, ry + arm, rz);
        GL11.glVertex3d(rx, ry, rz - arm);
        GL11.glVertex3d(rx, ry, rz + arm);
        GL11.glEnd();
    }

    private static void renderGradientOverlay(Minecraft mc, EntityPlayer player, Vec3DDouble camPos) {
        GradientToolState gs = GradientToolState.INSTANCE;
        if (!gs.gradientHasPos1) return;

        Vec3DDouble lineEnd;
        String lineLabel;
        float labelR, labelG, labelB;

        if (gs.gradientHasPos2) {
            lineEnd = gs.gradientPos2.toDouble().plus(0.5).minus(camPos);
            MovingObjectPosition cursorMop = RenderUtils.raycastAtCursor();
            Vec3DDouble axis = gs.gradientPos2.toDouble().minus(gs.gradientPos1.toDouble());
            double axisLenSq = axis.lengthSq();
            float percent = 0f;
            if (cursorMop != null
                    && cursorMop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    && axisLenSq > 0.001) {
                double t = gs.fraction(Vec3DInt.from(cursorMop.blockX, cursorMop.blockY, cursorMop.blockZ));
                percent = (float) Math.max(0.0, Math.min(1.0, t)) * 100f;
            }
            lineLabel = String.format("%.1f%%", percent);
            labelR = 1.0f;
            labelG = 0.8f;
            labelB = 0.3f;
        } else {
            MovingObjectPosition gmop = RenderUtils.raycastAtCursor();
            Vec3DDouble pos1Trans = gs.gradientPos1.toDouble().minus(camPos);
            GL11.glPushMatrix();
            GL11.glTranslated(pos1Trans.x(), pos1Trans.y(), pos1Trans.z());
            GL11.glColor4f(0.6f, 0.3f, 1.0f, 1.0f);
            WorldLines.setEyeForTranslation(pos1Trans);
            drawBox(0, 0, 0, 1, 1, 1);
            GL11.glPopMatrix();
            if (gmop == null || gmop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
            lineEnd = Vec3DDouble.from(
                    gmop.blockX + 0.5 - camPos.x(), gmop.blockY + 0.5 - camPos.y(), gmop.blockZ + 0.5 - camPos.z());
            double dist = gs.gradientPos1
                    .toDouble()
                    .minus(Vec3DDouble.from(gmop.blockX, gmop.blockY, gmop.blockZ))
                    .length();
            lineLabel = String.format("%.2f", dist);
            labelR = 0.8f;
            labelG = 0.5f;
            labelB = 1.0f;
        }

        Vec3DDouble p1 = gs.gradientPos1.toDouble().plus(0.5).minus(camPos);
        Vec3DDouble mid = p1.plus(lineEnd).times(0.5);
        GL11.glColor4f(0.6f, 0.3f, 1.0f, 0.9f);
        WorldLines.setEye(Vec3DDouble.ZERO);
        Tessellator gTess = Tessellator.instance;
        gTess.startDrawingQuads();
        WorldLines.addSegment(gTess, p1, lineEnd, WorldLines.W_SEL);
        gTess.draw();
        Entity labelCam = mc.renderViewEntity != null ? mc.renderViewEntity : player;
        float labelScale = 0.08f;
        GL11.glPushMatrix();
        GL11.glTranslated(mid.x(), mid.y(), mid.z());
        GL11.glRotatef(-labelCam.rotationYaw, 0f, 1f, 0f);
        GL11.glRotatef(labelCam.rotationPitch, 1f, 0f, 0f);
        GL11.glScalef(-labelScale, -labelScale, labelScale);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        int labelWidth = mc.fontRenderer.getStringWidth(lineLabel);
        int labelColor = ((int) (labelR * 255) << 16) | ((int) (labelG * 255) << 8) | (int) (labelB * 255);
        mc.fontRenderer.drawStringWithShadow(lineLabel, -labelWidth / 2, -4, labelColor);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glPopMatrix();
        // pos1 marker box (drawn in idle branch above; draw here for drag branch too)
        if (gs.gradientHasPos2) {
            Vec3DDouble pos1Trans = gs.gradientPos1.toDouble().minus(camPos);
            GL11.glPushMatrix();
            GL11.glTranslated(pos1Trans.x(), pos1Trans.y(), pos1Trans.z());
            GL11.glColor4f(0.6f, 0.3f, 1.0f, 1.0f);
            WorldLines.setEyeForTranslation(pos1Trans);
            drawBox(0, 0, 0, 1, 1, 1);
            GL11.glPopMatrix();
            Vec3DDouble pos2Trans = gs.gradientPos2.toDouble().minus(camPos);
            GL11.glPushMatrix();
            GL11.glTranslated(pos2Trans.x(), pos2Trans.y(), pos2Trans.z());
            GL11.glColor4f(1.0f, 0.8f, 0.2f, 1.0f);
            WorldLines.setEyeForTranslation(pos2Trans);
            drawBox(0, 0, 0, 1, 1, 1);
            GL11.glPopMatrix();
        }
    }

    private static void renderPointBox(Vec3DInt worldPos, float r, float g, float b, Vec3DDouble camPos) {
        Vec3DDouble ptTrans = worldPos.toDouble().minus(camPos);
        GL11.glPushMatrix();
        GL11.glTranslated(ptTrans.x(), ptTrans.y(), ptTrans.z());
        WorldLines.setEyeForTranslation(ptTrans);
        GL11.glColor4f(r, g, b, (float) 1.0);
        drawBox(0, 0, 0, 1, 1, 1);
        GL11.glPopMatrix();
    }

    private static void renderLineStrip(List<Vec3DInt> xyzList, Vec3DDouble camPos) {
        if (xyzList.size() < 2) return;
        GL11.glLineWidth((float) 1.5);
        GL11.glBegin(GL11.GL_LINE_STRIP);
        GL11.glColor4f((float) 0.55, (float) 0.7, (float) 0.9, (float) 0.6);
        for (Vec3DInt p : xyzList) {
            Vec3DDouble pv = p.toDouble().plus(0.5).minus(camPos);
            GL11.glVertex3d(pv.x(), pv.y(), pv.z());
        }
        GL11.glEnd();
    }

    // ── Magic select preview (runs each frame while MAGIC_SELECT tool is active) ──

    private static boolean subtractSelection(boolean confirmed) {
        var box = BoxSelectToolState.INSTANCE;
        if (confirmed) return (box.stroke == null ? box.booleanOp : box.stroke) == BooleanOp.SUBTRACT;
        return box.effective(
                        box.leftSubtract || InputHandler.isCtrlDown(),
                        Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT))
                == BooleanOp.SUBTRACT;
    }

    private static void drawLiveBox(float width, float height, float depth, float alpha, boolean subtract) {
        if (subtract) GL11.glColor4f(1f, .39f, .03f, 1f);
        else GL11.glColor4f(.2f, 1f, .8f, alpha);
        WorldLines.drawBox(0, 0, 0, width, height, depth, WorldLines.W_SEL, !subtract);
    }

    private void updateMagicSelectPreview(Minecraft mc) {
        MovingObjectPosition mop = RenderUtils.raycastAtCursor();

        BuilderToolState bts = BuilderToolState.INSTANCE;
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            bts.magicPreview = null;
            lastMagicPreview = null;
            return;
        }

        Vec3DInt curMopPos = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        MagicSelectToolState ts = MagicSelectToolState.INSTANCE;
        MagicSelectToolState.PreviewKey keyForPreview = ts.previewKey(curMopPos, mop.sideHit);
        if (keyForPreview.equals(lastMagicPreview) && bts.magicPreview != null) return;
        lastMagicPreview = keyForPreview;
        Set<Long> flooded = ts.floodFillFrom(mc.theWorld, mop);

        ChangeProposal p = ChangeProposal.forPreview();
        for (long key : flooded) {
            Vec3DInt bv = SelectionState.unpack(key);
            Block blk = WorldUtils.getBlock(mc.theWorld, bv);
            int meta = WorldUtils.getBlockMetadata(mc.theWorld, bv);
            p.proposed.put(ChangeProposal.packKey(bv), new int[] {Block.getIdFromBlock(blk), meta});
        }
        bts.magicPreview = p;
    }

    private static void renderMagicPreview(Minecraft mc, Vec3DDouble camPos, ChangeProposal preview) {
        if (preview == null || preview.proposed.isEmpty()) return;
        float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 300.0);
        rebuildProposalWireIfNeeded(preview);
        Vec3DInt origin = preview.wireOrigin;
        beginProposalRender(mc, camPos, origin);
        Tessellator t = Tessellator.instance;

        // Textured pass — fully opaque using RenderBlocks for correct non-full-block geometry.
        GL11.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
        GhostBlockAccess magicAccess = new GhostBlockAccess(preview.proposed, origin);
        List<Vec3DInt> magicPositions = new ArrayList<>(preview.proposed.size());
        for (Map.Entry<Long, int[]> e : preview.proposed.entrySet()) {
            if (e.getValue()[0] != 0)
                magicPositions.add(ChangeProposal.unpackKey(e.getKey()).minus(origin));
        }
        GhostRenderer.renderBlocksPass(t, magicAccess, magicPositions);

        // Glow — slightly more negative offset so no z-fighting with opaque pass.
        GL11.glPolygonOffset(-2.0f, -2.0f);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glDepthMask(false);
        boolean subtract = subtractSelection(false);
        if (subtract) {
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(1f, .39f, .03f, .23f + .07f * pulse);
        } else GL11.glColor4f(0.25f, 1.0f, 0.55f, 0.05f + 0.07f * pulse);
        GhostRenderer.drawExteriorFacesSingleColor(t, preview.proposed, null, origin);
        RenderUtils.unsetGhostRendering();

        // Wireframe pass.
        drawProposalWireframe(preview, t, camPos, origin, pulse, subtract, false);

        GL11.glPopMatrix();
    }

    // ── Selection wireframe cache ─────────────────────────────────────────────

    private void updateSelWireframeCache(SelectionState sel) {
        if (sel.renderVersion == cachedSelVersion) return;
        cachedSelWire = computeSelWireframe(sel.getSelectedBlocks());
        cachedSelVersion = sel.renderVersion;
    }

    private void drawSelWireframe(Vec3DDouble camPos) {
        if (cachedSelWire == null || cachedSelWire.length == 0) return;
        // Vertices are world-space ints; offset by camPos → camera-relative. Eye = origin.
        WorldLines.setEye(Vec3DDouble.ZERO);
        WorldLines.drawIntWireframeCache(cachedSelWire, camPos);
    }

    private static int[] computeSelWireframe(Set<Long> blockSet) {
        HashMap<Long, Integer> edgeMask = getEdgeMask(blockSet);
        int creaseCount = 0;
        for (int mask : edgeMask.values()) if (Integer.bitCount(mask) > 1) creaseCount++;
        int[] verts = new int[creaseCount * 6];
        int vi = 0;
        for (Map.Entry<Long, Integer> entry : edgeMask.entrySet()) {
            if (Integer.bitCount(entry.getValue()) <= 1) continue;
            long ek = entry.getKey();
            int axis = (int) (ek >>> 60) & 3;
            Vec3DInt coord = Vec3DInt.from(
                    (int) ((ek >> 34) & 0x3FFFFFF) - 30_000_000,
                    (int) ((ek >> 26) & 0xFF),
                    (int) (ek & 0x3FFFFFF) - 30_000_000);
            Vec3DInt end = coord.plus(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            verts[vi++] = coord.x();
            verts[vi++] = coord.y();
            verts[vi++] = coord.z();
            verts[vi++] = end.x();
            verts[vi++] = end.y();
            verts[vi++] = end.z();
        }
        return verts;
    }

    @Nonnull
    private static HashMap<Long, Integer> getEdgeMask(Set<Long> blockSet) {
        HashMap<Long, Integer> edgeMask = new HashMap<>(blockSet.size() * 4);
        for (long packed : blockSet) {
            Vec3DInt bv = SelectionState.unpack(packed);
            for (int face = 0; face < 6; face++) {
                if (blockSet.contains(SelectionState.pack(
                        bv.plus(GhostRenderer.NX[face], GhostRenderer.NY[face], GhostRenderer.NZ[face])))) continue;
                int faceBit = GhostRenderer.FACE_BIT[face];
                for (int[] e : GhostRenderer.FACE_EDGES[face]) {
                    long ek = ((long) e[0] << 60) | SelectionState.pack(bv.plus(e[1], e[2], e[3]));
                    edgeMask.compute(ek, (k, prev) -> prev == null ? faceBit : prev | faceBit);
                }
            }
        }
        return edgeMask;
    }

    // ── Package-private draw helpers (used by BrushPreviewRenderer, HologramRenderer) ──

    static long lPack(int x, int y, int z) {
        return ((long) (x + 4096) << 26) | ((long) (y + 4096) << 13) | (z + 4096);
    }

    static long lPack(Vec3DInt v) {
        return lPack(v.x(), v.y(), v.z());
    }

    static Vec3DInt lUnpack(long pk) {
        return Vec3DInt.from(
                (int) ((pk >> 26) & 0x1FFF) - 4096, (int) ((pk >> 13) & 0x1FFF) - 4096, (int) (pk & 0x1FFF) - 4096);
    }

    private static void renderStack(
            SelectionState sel, Vec3DDouble camPos, boolean cameraMoving, boolean gizmoDragging) {
        StackPlacement stack = StackPlacement.INSTANCE;
        if (DimensiumEditorMode.INSTANCE.isActive() && stack.active()) {
            if (stack.count() > 0) {
                Vec3DInt dimsPreview = stack.previewSize();
                Vec3DDouble start =
                        sel.min().plus(stack.lowerOffset()).toDouble().minus(camPos);
                GL11.glPushMatrix();
                GL11.glTranslated(start.x(), start.y(), start.z());
                WorldLines.setEyeForTranslation(start);
                if (stack.error() == null) GL11.glColor4f(0.2f, 0.9f, 1f, 0.9f);
                else GL11.glColor4f(1f, 0.2f, 0.2f, 1f);
                drawBox(0, 0, 0, dimsPreview.x(), dimsPreview.y(), dimsPreview.z());
                GL11.glPopMatrix();
            }
            if (cameraMoving && !gizmoDragging) return;
            if (!stack.expanding()) {
                stack.arrows.render(stack.center(), camPos, stack.angles());
                if (stack.vector() != null) stack.ring.render(stack.origin(), camPos, stack.angles());
                return;
            }
            if (stack.face == null) {
                stack.arrows.getProjection().capture(camPos);
                return;
            }
            int axis = stack.face.axis(), a = (axis + 1) % 3, b = (axis + 2) % 3;
            Vec3DInt dims = Vec3DInt.from(sel.width(), sel.height(), sel.depth());
            Vec3DDouble u = Vec3DInt.ZERO.withAxis(a, dims.get(a)).toDouble().times(.5);
            Vec3DDouble v = Vec3DInt.ZERO.withAxis(b, dims.get(b)).toDouble().times(.5);
            Vec3DDouble c = stack.center().minus(camPos);
            GL11.glColor4f(1, 1, 1, (float) (.25 + .14 * Math.sin(System.nanoTime() / 210000000d)));
            GL11.glBegin(GL11.GL_QUADS);
            vertex(c.minus(u).minus(v));
            vertex(c.plus(u).minus(v));
            vertex(c.plus(u).plus(v));
            vertex(c.minus(u).plus(v));
            GL11.glEnd();
            stack.arrows.render(stack.center(), camPos, Vec3DFloat.ZERO, axis);
        }
    }

    private static void drawExtrudeDirection(Vec3DDouble camera) {
        ExtrudeHelper extrude = ExtrudeHelper.INSTANCE;
        Vec3DInt pos = extrude.hoverOrigin();
        if (pos == null) return;
        Vec3DInt normal = extrude.hoverNormal();
        Vec3DInt[] axes = ExtrudeHelper.perpAxes(normal);
        Vec3DDouble origin =
                pos.toDouble().plus(.5).plus(normal.toDouble().times(.503)).minus(camera);
        Vec3DDouble u = axes[0].toDouble(), v = axes[1].toDouble();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            float pulse = (float) (.27 + .16 * Math.sin(System.nanoTime() / 210000000d));
            GL11.glColor4f(1, 1, 1, pulse);
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 0; i < 4; i++)
                vertex(origin.plus(u.times(i == 0 || i == 3 ? -.5 : .5)).plus(v.times(i < 2 ? -.5 : .5)));
            GL11.glEnd();
            Vec3DDouble d = normal.toDouble().times(extrude.outward() ? 1 : -1);
            Vec3DDouble tip = origin.plus(d.times(1.25)), base = origin.plus(d.times(.93));
            GL11.glLineWidth(2.5f);
            GL11.glColor4f(1, extrude.outward() ? 1 : .45f, extrude.outward() ? 1 : .15f, 1);
            GL11.glBegin(GL11.GL_LINES);
            vertex(origin);
            vertex(tip);
            for (Vec3DInt axis : axes) {
                vertex(tip);
                vertex(base.plus(axis.toDouble().times(.18)));
                vertex(tip);
                vertex(base.minus(axis.toDouble().times(.18)));
            }
            GL11.glEnd();
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void vertex(Vec3DDouble v) {
        GL11.glVertex3d(v.x(), v.y(), v.z());
    }

    static void drawBox(float x1, float y1, float z1, float x2, float y2, float z2) {
        WorldLines.drawBox(x1, y1, z1, x2, y2, z2);
    }

    private static void renderAdditions(Tessellator t, Map<Long, int[]> proposed, Vec3DInt origin) {
        GhostBlockAccess proposalAccess = new GhostBlockAccess(proposed, origin);
        List<Vec3DInt> addPositions = new ArrayList<>(proposed.size());
        for (Map.Entry<Long, int[]> e : proposed.entrySet()) {
            if (e.getValue()[0] != 0)
                addPositions.add(ChangeProposal.unpackKey(e.getKey()).minus(origin));
        }
        GhostRenderer.renderBlocksPass(t, proposalAccess, addPositions);
    }

    private static void renderPanelPreviews(Minecraft mc, Vec3DDouble camera) {
        var sign = github.thehighcruw.dimensium.editor.window.popup.SignPopup.INSTANCE.live();
        if (sign != null) renderProposalPreview(mc, camera, sign);
        if (ReelSupport.AVAILABLE)
            for (int i = 0; i < ReelPanel.previewCount(); i++)
                renderProposalPreview(mc, camera, ReelPanel.preview(i), i);
    }

    private static void renderProposalPreview(Minecraft mc, Vec3DDouble camPos, ChangeProposal drag) {
        renderProposalPreview(mc, camPos, drag, -1);
    }

    private static void renderProposalPreview(Minecraft mc, Vec3DDouble camPos, ChangeProposal drag, int part) {
        if (drag == null || drag.proposed.isEmpty()) return;

        ToolMask previewMask = ToolMaskRegistry.INSTANCE.getActiveMask();
        var placement = ClipboardPlacementState.INSTANCE;
        var move = MoveToolState.INSTANCE;
        boolean moving = drag == move.preview;
        boolean reel = part >= 0;
        if (reel) previewMask = null;
        if (moving && move.selectionOnly) previewMask = null;
        if (drag == placement.preview && previewMask != null) previewMask = previewMask.pasteDestination();
        var cache = drag == placement.preview ? PLACEMENT : moving ? MOVEMENT : null;
        var visible = cache == null
                ? drag
                : cache.visible(drag, mc.theWorld, previewMask, cache == PLACEMENT && placement.protectTiles);
        Map<Long, int[]> proposed = cache != null
                ? visible.proposed
                : (previewMask != null && previewMask.getRole().appliesToDestination())
                        ? buildMaskedProposal(drag.proposed, mc, previewMask)
                        : drag.proposed;
        if (proposed.isEmpty()) return;

        float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 300.0);
        boolean largeImport = cache != null && proposed.size() > 4096;
        boolean outlineOnly = drag == placement.preview
                ? placement.outlineOnly
                : moving && (move.selectionOnly || ViewState.INSTANCE.outlineOnly);
        boolean original = moving && move.showingOriginal();
        boolean wire = (!largeImport || outlineOnly)
                && (!moving || ViewState.INSTANCE.showSelection)
                && (!reel || ReelPanel.showBounds());
        if (wire || !largeImport) rebuildProposalWireIfNeeded(visible);
        Vec3DInt origin =
                largeImport && !wire ? (moving ? move.previewOrigin() : placement.previewOrigin()) : visible.wireOrigin;
        beginProposalRender(mc, camPos, origin);
        if (reel) ReelPanel.applyTransform(origin, part);
        Tessellator t = Tessellator.instance;
        // Outline mode only suppresses the pulse. A move may already have hidden the source blocks.
        // When Move is idle after a confirmation or undo, keep the real tile renderer and its neighbours.
        if (!moving || !move.selectionOnly && !original) {
            GL11.glColor4f(1, 1, 1, 1);
            var access = largeImport ? new GhostBlockAccess(proposed, origin) : null;
            boolean cached = largeImport
                    && cache.draw(visible, origin, moving ? move.layout : placement.layout, positions -> {
                        if (moving && !move.hidingSource()) {
                            GL11.glDisable(GL11.GL_TEXTURE_2D);
                            GL11.glColor4f(1, .4f, .1f, .7f);
                            GhostRenderer.removals(t, proposed, positions, origin);
                            GL11.glEnable(GL11.GL_TEXTURE_2D);
                            GL11.glColor4f(1, 1, 1, 1);
                        }
                        GhostRenderer.renderBlocksPass(t, access, positions);
                    });
            if (!cached) {
                // Pass 0: removals — orange tint over existing blocks, exterior faces only.
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glColor4f(1.0f, 0.40f, 0.10f, 0.70f);
                GhostRenderer.drawExteriorFacesSingleColor(t, proposed, bm -> bm[0] == 0, origin);

                // Pass 1: additions fully opaque using RenderBlocks for correct non-full-block geometry.
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
                GL11.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
                renderAdditions(t, proposed, origin);
            }

            // Glow passes — slightly more negative offset so no z-fighting with opaque pass.
            // glDepthMask(false): glow quads never occlude each other at crease edges.
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glPolygonOffset(-2.0f, -2.0f);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glDepthMask(false);

            if (!largeImport && !outlineOnly) {
                // Additive orange glow over removals — exterior faces only.
                GL11.glColor4f(1.0f, 0.30f, 0.0f, 0.05f + 0.07f * pulse);
                GhostRenderer.drawExteriorFacesSingleColor(t, proposed, bm -> bm[0] == 0, origin);

                // Additive blue glow over all additions — exterior faces only.
                GL11.glColor4f(0.40f, 0.75f, 1.0f, 0.05f + 0.07f * pulse);
                GhostRenderer.drawExteriorFacesSingleColor(t, proposed, bm -> bm[0] != 0, origin);
            }
        }
        RenderUtils.unsetGhostRendering();

        // Pass 3: silhouette wireframe around the exterior of the proposed shape.
        if (wire) drawProposalWireframe(visible, t, camPos, origin, outlineOnly ? 1f : pulse, false, outlineOnly);

        GL11.glPopMatrix();
    }

    private static Map<Long, int[]> buildMaskedProposal(Map<Long, int[]> proposed, Minecraft mc, ToolMask mask) {
        Map<Long, int[]> filtered = new HashMap<>();
        for (Map.Entry<Long, int[]> e : proposed.entrySet()) {
            Vec3DInt pos = ChangeProposal.unpackKey(e.getKey());
            if (mask.test(mc.theWorld, pos)) filtered.put(e.getKey(), e.getValue());
        }
        return filtered;
    }

    /**
     * Set up GL state for a proposal render pass and push a matrix translated so that
     * (origin - camPos) is the local origin. Block positions emitted as (pos - origin)
     * will then land at the correct world location with full double precision, avoiding
     * the float-precision loss that occurs when large absolute world coords are accumulated
     * in the GL float matrix.
     */
    private static void beginProposalRender(Minecraft mc, Vec3DDouble camPos, Vec3DInt origin) {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-1.0f, -1.0f);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glPushMatrix();
        Vec3DDouble trans = origin.toDouble().minus(camPos);
        GL11.glTranslated(trans.x(), trans.y(), trans.z());
    }

    private static void rebuildProposalWireIfNeeded(ChangeProposal drag) {
        if (drag.proposed.size() == drag.wireCacheSize) return;
        drag.wireCacheSize = drag.proposed.size();

        Vec3DInt min = Vec3DInt.from(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        List<Vec3DInt> unpacked = new ArrayList<>(drag.proposed.size());
        for (long key : drag.proposed.keySet()) {
            Vec3DInt pos = ChangeProposal.unpackKey(key);
            min = min.min(pos);
            unpacked.add(pos);
        }
        drag.wireOrigin = min;

        List<Vec3DInt> local = new ArrayList<>(unpacked.size());
        for (Vec3DInt pos : unpacked) local.add(pos.minus(min));
        drag.cachedEdgeMask = GhostRenderer.INSTANCE.computeLocalWireframe(local);
    }

    // ── Elevation tool terrain-projected preview ──────────────────────────────

    private void renderElevationPreview(Minecraft mc, Vec3DDouble camPos) {
        MovingObjectPosition mop = RenderUtils.raycastAtCursor();
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;

        ElevationToolState s = ElevationToolState.INSTANCE;
        Vec2DInt columnCenter = Vec2DInt.from(mop.blockX, mop.blockZ);
        int radius = Math.max(1, s.elevationRadius);

        boolean held = Mouse.isButtonDown(KeyConstants.RMB);
        float pulse = held ? 0.10f * (float) Math.sin(System.currentTimeMillis() / 180.0) : 0f;

        Tessellator t = Tessellator.instance;

        // ── Fill: top faces colored by falloff weight ─────────────────────────
        t.startDrawingQuads();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                float r = Vec2DFloat.from(dx, dz).length() / radius;
                if (r > 1f) continue;

                float weight = ElevationBrush.falloff(s.elevationFalloff, r);
                weight = ElevationBrush.edgeSmoothing(weight, r, s.elevationSmoothing);
                if (weight <= 0f) continue;

                Vec2DInt column = columnCenter.plus(dx, dz);
                double topY = elevPreviewTopY(mc, column) + 1.002; // slightly above block top

                float alpha = (held ? 0.15f + pulse : 0.08f) + 0.18f * weight;
                // White fill with the falloff encoded in alpha.

                t.setColorRGBA_F(1f, 1f, 1f, alpha);
                t.addVertex(column.x() - camPos.x(), topY - camPos.y(), column.y() - camPos.z());
                t.setColorRGBA_F(1f, 1f, 1f, alpha);
                t.addVertex(column.x() + 1 - camPos.x(), topY - camPos.y(), column.y() - camPos.z());
                t.setColorRGBA_F(1f, 1f, 1f, alpha);
                t.addVertex(column.x() + 1 - camPos.x(), topY - camPos.y(), column.y() + 1 - camPos.z());
                t.setColorRGBA_F(1f, 1f, 1f, alpha);
                t.addVertex(column.x() - camPos.x(), topY - camPos.y(), column.y() + 1 - camPos.z());
            }
        }
        t.draw();

        // ── Ring: boundary edges where the circle meets outside ───────────────
        // Vertices are camera-relative (no active glTranslated) → eye = origin.
        WorldLines.setEye(Vec3DDouble.ZERO);
        GL11.glColor4f(1f, 1f, 1f, 0.95f);
        WorldLines.prepareSegmentBatch();
        t.startDrawingQuads();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                float r = Vec2DFloat.from(dx, dz).length() / radius;
                if (r > 1f) continue;

                Vec2DInt column = columnCenter.plus(dx, dz);
                double topY = elevPreviewTopY(mc, column) + 1.002;

                if (Vec2DFloat.from(dx + 1, dz).length() > radius) {
                    WorldLines.addSegment(
                            t,
                            column.x() + 1 - camPos.x(),
                            topY - camPos.y(),
                            column.y() - camPos.z(),
                            column.x() + 1 - camPos.x(),
                            topY - camPos.y(),
                            column.y() + 1 - camPos.z(),
                            WorldLines.W_THIN);
                }
                if (Vec2DFloat.from(dx - 1, dz).length() > radius) {
                    WorldLines.addSegment(
                            t,
                            column.x() - camPos.x(),
                            topY - camPos.y(),
                            column.y() - camPos.z(),
                            column.x() - camPos.x(),
                            topY - camPos.y(),
                            column.y() + 1 - camPos.z(),
                            WorldLines.W_THIN);
                }
                if (Vec2DFloat.from(dx, dz + 1).length() > radius) {
                    WorldLines.addSegment(
                            t,
                            column.x() - camPos.x(),
                            topY - camPos.y(),
                            column.y() + 1 - camPos.z(),
                            column.x() + 1 - camPos.x(),
                            topY - camPos.y(),
                            column.y() + 1 - camPos.z(),
                            WorldLines.W_THIN);
                }
                if (Vec2DFloat.from(dx, dz - 1).length() > radius) {
                    WorldLines.addSegment(
                            t,
                            column.x() - camPos.x(),
                            topY - camPos.y(),
                            column.y() - camPos.z(),
                            column.x() + 1 - camPos.x(),
                            topY - camPos.y(),
                            column.y() - camPos.z(),
                            WorldLines.W_THIN);
                }
            }
        }
        t.draw();
    }

    private static double elevPreviewTopY(Minecraft mc, Vec2DInt column) {
        // Check activeDrag proposal first (for Continuous mode visual feedback)
        ChangeProposal drag = ActiveDragState.INSTANCE.activeDrag;
        if (drag != null) {
            for (int y = 255; y >= 0; y--) {
                long key = ChangeProposal.packKey(Vec3DInt.from(column.x(), y, column.y()));
                int[] bm = drag.proposed.get(key);
                if (bm != null) {
                    if (bm[0] != 0) return y;
                    continue;
                }
                if (mc.theWorld.getBlock(column.x(), y, column.y()) != Blocks.air) return y;
            }
            return 0;
        }
        for (int y = 255; y >= 0; y--) {
            if (mc.theWorld.getBlock(column.x(), y, column.y()) != Blocks.air) return y;
        }
        return 0;
    }

    static void drawFilledBox(float x2, float y2, float z2) {
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        GhostRenderer.addBoxFaces(t, x2, y2, z2);
        t.draw();
    }

    private static void renderTwistVisual(ModifyToolState mods, SelectionState sel, Vec3DDouble camPos) {
        Vec3DInt selMin = sel.min();
        int width = sel.width();
        int height = sel.height();
        int depth = sel.depth();

        double centerX = selMin.x() + width * 0.5;
        double centerY = selMin.y() + height * 0.5;
        double centerZ = selMin.z() + depth * 0.5;

        // Subdivide each AABB edge into segments so the twist curve is visible
        int segments = 16;

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(1.5f);
        GL11.glColor4f(0.25f, 0.55f, 1f, 0.85f);

        // The 12 edges of the AABB, each described as (start corner index, end corner index).
        // Corners indexed by (xi, yi, zi) bits: index = xi | (yi<<1) | (zi<<2)
        int[][] edges = {
            {0b000, 0b001},
            {0b010, 0b011},
            {0b100, 0b101},
            {0b110, 0b111}, // along X
            {0b000, 0b010},
            {0b001, 0b011},
            {0b100, 0b110},
            {0b101, 0b111}, // along Y
            {0b000, 0b100},
            {0b001, 0b101},
            {0b010, 0b110},
            {0b011, 0b111}, // along Z
        };

        double[] scratch = new double[3];
        for (int[] edge : edges) {
            int aIdx = edge[0];
            int bIdx = edge[1];
            GL11.glBegin(GL11.GL_LINE_STRIP);
            for (int step = 0; step <= segments; step++) {
                twistCorner(
                        aIdx,
                        bIdx,
                        (double) step / segments,
                        selMin,
                        width,
                        height,
                        depth,
                        centerX,
                        centerY,
                        centerZ,
                        mods,
                        camPos,
                        scratch);
                GL11.glVertex3d(scratch[0], scratch[1], scratch[2]);
            }
            GL11.glEnd();
        }

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(1f);
    }

    /**
     * Interpolates a point along an AABB edge from corner aIdx to corner bIdx at parameter t,
     * applies the twist transform, and writes the camera-relative position into {@code out}.
     */
    private static void twistCorner(
            int aIdx,
            int bIdx,
            double t,
            Vec3DInt selMin,
            int width,
            int height,
            int depth,
            double centerX,
            double centerY,
            double centerZ,
            ModifyToolState mods,
            Vec3DDouble camPos,
            double[] out) {
        double ax = ((aIdx & 1) == 0 ? selMin.x() : selMin.x() + width);
        double ay = ((aIdx & 2) == 0 ? selMin.y() : selMin.y() + height);
        double az = ((aIdx & 4) == 0 ? selMin.z() : selMin.z() + depth);
        double bx = ((bIdx & 1) == 0 ? selMin.x() : selMin.x() + width);
        double by = ((bIdx & 2) == 0 ? selMin.y() : selMin.y() + height);
        double bz = ((bIdx & 4) == 0 ? selMin.z() : selMin.z() + depth);

        double wx = ax + (bx - ax) * t;
        double wy = ay + (by - ay) * t;
        double wz = az + (bz - az) * t;

        float tx = width > 0 ? (float) ((wx - selMin.x()) / width) : 0.5f;
        float ty = height > 0 ? (float) ((wy - selMin.y()) / height) : 0.5f;
        float tz = depth > 0 ? (float) ((wz - selMin.z()) / depth) : 0.5f;

        Mat3DFloat rotation = ShapeMath.buildRotationMatrix(
                mods.twistAngleXDegrees * tx, mods.twistAngleYDegrees * ty, mods.twistAngleZDegrees * tz);

        Vec3DFloat rotated =
                rotation.mul(Vec3DFloat.from((float) (wx - centerX), (float) (wy - centerY), (float) (wz - centerZ)));

        out[0] = centerX + rotated.x() - camPos.x();
        out[1] = centerY + rotated.y() - camPos.y();
        out[2] = centerZ + rotated.z() - camPos.z();
    }

    private static void renderRevolveVisual(ModifyToolState mods, Vec3DDouble camPos) {
        int segments = 64;
        double cx = mods.revolveCenter.x() + 0.5 - camPos.x();
        double cy = mods.revolveCenter.y() + 0.5 - camPos.y();
        double cz = mods.revolveCenter.z() + 0.5 - camPos.z();
        double innerRadius = mods.revolveInnerRadius;
        double outerRadius = mods.revolveOuterRadius;
        double totalAngleRad = Math.toRadians(mods.revolveAngleDegrees);
        boolean isFullCircle = mods.revolveAngleDegrees >= 360f;

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(1.5f);

        for (int ring = 0; ring < 2; ring++) {
            double radius = ring == 0 ? innerRadius : outerRadius;
            if (ring == 0) GL11.glColor4f(1f, 0.2f, 0.2f, 0.8f);
            else GL11.glColor4f(0.2f, 1f, 0.2f, 0.8f);

            int drawSegments = isFullCircle ? segments : (int) Math.max(3, segments * mods.revolveAngleDegrees / 360f);
            GL11.glBegin(isFullCircle ? GL11.GL_LINE_LOOP : GL11.GL_LINE_STRIP);
            for (int segment = 0; segment <= drawSegments; segment++) {
                double angle = totalAngleRad * segment / drawSegments;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                switch (mods.revolveAxis) {
                    case X:
                        GL11.glVertex3d(cx, cy + radius * cos, cz + radius * sin);
                        break;
                    case Z:
                        GL11.glVertex3d(cx + radius * cos, cy + radius * sin, cz);
                        break;
                    default: // Y
                        GL11.glVertex3d(cx + radius * cos, cy, cz + radius * sin);
                        break;
                }
            }
            GL11.glEnd();
        }

        // Radial lines at start (angle=0) and end (angle=totalAngle)
        GL11.glColor4f(1f, 1f, 1f, 0.6f);
        GL11.glBegin(GL11.GL_LINES);
        for (int lineIndex = 0; lineIndex < 2; lineIndex++) {
            double angle = lineIndex == 0 ? 0.0 : totalAngleRad;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double innerX, innerY, innerZ, outerX, outerY, outerZ;
            switch (mods.revolveAxis) {
                case X:
                    innerX = cx;
                    innerY = cy + innerRadius * cos;
                    innerZ = cz + innerRadius * sin;
                    outerX = cx;
                    outerY = cy + outerRadius * cos;
                    outerZ = cz + outerRadius * sin;
                    break;
                case Z:
                    innerX = cx + innerRadius * cos;
                    innerY = cy + innerRadius * sin;
                    innerZ = cz;
                    outerX = cx + outerRadius * cos;
                    outerY = cy + outerRadius * sin;
                    outerZ = cz;
                    break;
                default: // Y
                    innerX = cx + innerRadius * cos;
                    innerY = cy;
                    innerZ = cz + innerRadius * sin;
                    outerX = cx + outerRadius * cos;
                    outerY = cy;
                    outerZ = cz + outerRadius * sin;
                    break;
            }
            GL11.glVertex3d(innerX, innerY, innerZ);
            GL11.glVertex3d(outerX, outerY, outerZ);
        }
        GL11.glEnd();

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glLineWidth(1f);
    }

    /**
     * parentOrigin is the world-space origin already encoded in the current GL matrix
     * (i.e. what was passed to beginProposalRender). The wireframe is stored in
     * proposal.wireOrigin-relative local coords; this method translates by the delta
     * between the two origins so that no large absolute coordinates accumulate in the
     * GL float matrix.
     */
    private static final PreviewWire PASTE_WIRE = new PreviewWire(), MOVE_WIRE = new PreviewWire();

    private static void drawProposalWireframe(
            ChangeProposal proposal,
            Tessellator t,
            Vec3DDouble camPos,
            Vec3DInt parentOrigin,
            float pulse,
            boolean subtract,
            boolean through) {
        rebuildProposalWireIfNeeded(proposal);
        if (proposal.cachedEdgeMask == null || proposal.cachedEdgeMask.isEmpty()) return;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        if (subtract) GL11.glColor4f(1f, .39f, .03f, 1f);
        else GL11.glColor4f(1.0f, 1.0f, 0.0f, 0.70f + 0.20f * pulse);
        GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glDepthMask(false);
        if (through) GL11.glDisable(GL11.GL_DEPTH_TEST);
        else GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-2.0f, -2.0f);
        GL11.glPushMatrix();
        Vec3DInt delta = proposal.wireOrigin.minus(parentOrigin);
        GL11.glTranslated(delta.x(), delta.y(), delta.z());
        Vec3DDouble localEye = camPos.minus(proposal.wireOrigin.toDouble());
        WorldLines.setEye(localEye);
        var cache = proposal == PLACEMENT.displayed(ClipboardPlacementState.INSTANCE.preview)
                ? PASTE_WIRE
                : proposal == MOVEMENT.displayed(MoveToolState.INSTANCE.preview) ? MOVE_WIRE : null;
        float[] wire = cache != null && proposal.proposed.size() > 4096
                ? cache.vertices(proposal.cachedEdgeMask, localEye)
                : GhostRenderer.buildSilhouetteVerts(proposal.cachedEdgeMask, localEye);
        WorldLines.drawWireframeCache(t, wire, WorldLines.W_SILHOUETTE, !subtract);
        GL11.glPopMatrix();
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(0.0f, 0.0f);
        GL11.glPopAttrib();
    }
}

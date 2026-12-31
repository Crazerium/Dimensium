/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.ExtrudeHelper;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.handler.SelectionOps;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.BrushInputRegistry;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeBlendUtil;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.modify.ModifyToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.painting.painter.PainterToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.window.RecentBlockHistory;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.ConflictPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.viewport.world.GizmoProjection;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.SelectionRenderer;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec2DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import org.lwjgl.input.Keyboard;

/**
 * Static helpers for overlay mouse interaction.
 * No longer a GuiScreen — the overlay renders as a HUD so the game stays
 * in in-game mode (mouse captured, WASD active, freecam works).
 */
public final class GuiDimensiumOverlay {

    private GuiDimensiumOverlay() {}

    // ── Raycast ───────────────────────────────────────────────────────────────

    /**
     * Cast a world ray from the 2D overlay mouse cursor.
     * Uses mc.renderViewEntity so freecam perspective is respected.
     */
    public static MovingObjectPosition raycastFromMouse(int mouseX, int mouseY, int scaledW, int scaledH) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityLivingBase eye = mc.renderViewEntity;
        if (eye == null || mc.theWorld == null) return null;

        return CameraTarget.raycast(eye, CameraTarget.cursorDirection(eye, mouseX, mouseY, scaledW, scaledH));
    }

    // ── Click dispatch ────────────────────────────────────────────────────────

    public static void handleClick(int mouseX, int mouseY, int scaledW, int scaledH, int button) {
        // ImGui-based popups handle their own clicks via ImGui input routing.
        if (ConflictPopup.INSTANCE.isOpen()
                || CreateBlueprintPopup.INSTANCE.isOpen()
                || BlueprintBrowserPopup.INSTANCE.isOpen()
                || OverlayRenderer.picker.isOpen()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (MirrorOrigin.editing() != null) {
            MirrorOrigin.editing().click(mouseX, mouseY, button);
            return;
        }
        if (StackPlacement.INSTANCE.active()) {
            if (button == KeyConstants.LMB) StackPlacement.INSTANCE.beginDrag(mouseX, mouseY);
            return;
        }
        var clipboard = ClipboardPlacementState.INSTANCE;
        var moving = MoveToolState.INSTANCE;
        var pivot = clipboard.active ? clipboard.pivot : moving.pivot;
        if ((clipboard.active || moving.active) && pivot.picking()) {
            if (button == KeyConstants.LMB && pivot.arrows.hoveredAxis != TranslationGizmo.Axis.NONE) {
                pivot.arrows.startDrag(mouseX, mouseY, pivot.point(), pivot.point(), Vec3DFloat.ZERO);
                return;
            }
            var hit = raycastFromMouse(mouseX, mouseY, scaledW, scaledH);
            var center = clipboard.active ? clipboard.center() : moving.gizmoPos();
            var cell = button == KeyConstants.LMB ? MirrorOrigin.pickedCell(hit) : null;
            var d = cell == null ? null : cell.toDouble().plus(.5).minus(center).toFloat();
            pivot.pick(
                    d,
                    clipboard.active ? clipboard.scale : moving.scale,
                    clipboard.active ? clipboard.rot : moving.rot,
                    clipboard.active ? clipboard.worldScale : moving.worldScale);
            return;
        }
        if (button == 2) {
            MovingObjectPosition mop = raycastFromMouse(
                    (int) FreecamState.INSTANCE.cursorX, (int) FreecamState.INSTANCE.cursorY, scaledW, scaledH);
            PaletteTiles.pick(mop, picked -> {
                if (picked == null) return;
                RecentBlockHistory.add(picked);
                SelectedBlockState.INSTANCE.selectedBlock = picked;
                SelectedBlockState.INSTANCE.selectedIsAir = false;
                PainterToolState.INSTANCE.selectPalette(false);
            });
            return;
        }
        ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
        if (cps.active) {
            if (button == KeyConstants.LMB) {
                EntityLivingBase eye = mc.renderViewEntity;
                Vec3DDouble cpsCenter = cps.center();
                Vec3DDouble anchor = cps.anchorF.toDouble();
                Vec3DFloat rot = cps.rot;
                if (eye != null
                        && cps.viewPlaneGizmo.hovered
                        && cps.getAxisTranslationGizmo().hoveredAxis == TranslationGizmo.Axis.NONE) {
                    cps.viewPlaneGizmo.startDrag(mouseX, mouseY, eye, cpsCenter, anchor);
                } else if (eye != null && cps.getAxisTranslationGizmo().hoveredAxis != TranslationGizmo.Axis.NONE) {
                    cps.getAxisTranslationGizmo()
                            .startDrag(mouseX, mouseY, cpsCenter, anchor, cps.translationRotation());
                } else if (eye != null
                        && cps.getPlaneTranslationGizmo().hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                    cps.getPlaneTranslationGizmo()
                            .startDrag(mouseX, mouseY, cpsCenter, anchor, cps.translationRotation());
                } else if (eye != null && cps.getRotationGizmo().hoveredAxis != RotationGizmo.Axis.NONE) {
                    cps.rotDragBase = rot;
                    cps.getRotationGizmo().startDrag(mouseX, mouseY, cpsCenter, cps.rotationAxes());
                } else if (eye != null && cps.getScalingGizmo().hoveredAxis != ScalingGizmo.Axis.NONE) {
                    ScalingGizmo.Axis axis = cps.getScalingGizmo().hoveredAxis;
                    float currentScale = axis == ScalingGizmo.Axis.X
                            ? cps.scale.x()
                            : axis == ScalingGizmo.Axis.Y ? cps.scale.y() : cps.scale.z();
                    cps.getScalingGizmo().startDrag(mouseX, mouseY, cpsCenter, currentScale, cps.scalingAxes());
                }
            } else if (button == KeyConstants.RMB && DimensiumConfig.rmbConfirmPaste && !cps.isAnyGizmoDragging()) {
                confirmClipboardPlacement();
            }
            return;
        }

        MoveSelectionState mss = MoveSelectionState.INSTANCE;
        if (mss.active) {
            if (button == KeyConstants.LMB) {
                EntityLivingBase eye = mc.renderViewEntity;
                Vec3DDouble center = mss.centerWorldPos();
                if (eye != null && mss.startTransform(mouseX, mouseY)) return;
                if (eye != null && mss.centerViewPlane.hovered) {
                    mss.centerDragBaseMin = mss.proposedMin;
                    mss.centerDragBaseMax = mss.proposedMax;
                    mss.centerViewPlane.startDrag(mouseX, mouseY, eye, center, center);
                    return;
                }
                if (eye != null && mss.centerAxis.hoveredAxis != TranslationGizmo.Axis.NONE) {
                    mss.centerDragBaseMin = mss.proposedMin;
                    mss.centerDragBaseMax = mss.proposedMax;
                    mss.centerAxis.startDrag(mouseX, mouseY, center, center, Vec3DFloat.ZERO);
                    return;
                }
                if (eye != null && mss.centerPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                    mss.centerDragBaseMin = mss.proposedMin;
                    mss.centerDragBaseMax = mss.proposedMax;
                    mss.centerPlane.startDrag(mouseX, mouseY, center, center, Vec3DFloat.ZERO);
                    return;
                }
                if (mss.isCuboid && eye != null) {
                    Vec3DDouble minPos = mss.minWorldPos();
                    if (mss.minAxis.hoveredAxis != TranslationGizmo.Axis.NONE) {
                        mss.minAxis.startDrag(mouseX, mouseY, minPos, minPos, Vec3DFloat.ZERO);
                        return;
                    }
                    if (mss.minPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                        mss.minPlane.startDrag(mouseX, mouseY, minPos, minPos, Vec3DFloat.ZERO);
                        return;
                    }
                    Vec3DDouble maxPos = mss.maxWorldPos();
                    if (mss.maxAxis.hoveredAxis != TranslationGizmo.Axis.NONE) {
                        mss.maxAxis.startDrag(mouseX, mouseY, maxPos, maxPos, Vec3DFloat.ZERO);
                        return;
                    }
                    if (mss.maxPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                        mss.maxPlane.startDrag(mouseX, mouseY, maxPos, maxPos, Vec3DFloat.ZERO);
                        return;
                    }
                }
            } else if (button == KeyConstants.RMB) {
                boolean passive = mss.autoEdit;
                mss.cancel();
                if (!passive) return;
            }
        }

        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        BrushInput brushInput = BrushInputRegistry.get(tool);
        if (brushInput != null) {
            MovingObjectPosition mop = raycastFromMouse(
                    (int) FreecamState.INSTANCE.cursorX, (int) FreecamState.INSTANCE.cursorY, scaledW, scaledH);
            brushInput.onMouseClick(button, mc, mop);
        }
        // Brush tools are applied while held — see TickHandler.applyPaintIfHeld
    }

    public static void handleRelease(int button) {
        if (button == KeyConstants.LMB && LassoSelectToolState.INSTANCE.releasePoint()) return;
        var pivot = TransformPivot.editing();
        if (button == KeyConstants.LMB && pivot != null && pivot.arrows.isDragging()) {
            pivot.stopPicking();
            return;
        }
        if (button == KeyConstants.RMB || button == KeyConstants.LMB) {
            boolean subtract = InputHandler.isCtrlDown() || BoxSelectToolState.INSTANCE.leftSubtract;
            SelectionState.INSTANCE.releaseStroke(
                    subtract,
                    BoxSelectToolState.INSTANCE.effective(
                            subtract,
                            Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)));
        }
        boolean leftSubtract = button == KeyConstants.LMB && BoxSelectToolState.INSTANCE.leftSubtract;
        if (leftSubtract) {
            BoxSelectToolState.INSTANCE.leftSubtract = false;
            button = KeyConstants.RMB;
        }
        if (button == KeyConstants.LMB && StackPlacement.INSTANCE.dragging()) {
            StackPlacement.INSTANCE.endDrag();
            return;
        }
        if (button == KeyConstants.RMB && ExtrudeHelper.INSTANCE.holding()) {
            ExtrudeHelper.INSTANCE.release();
            return;
        }
        if (button == KeyConstants.RMB && ClipboardPlacementState.INSTANCE.active) return;
        if (button == KeyConstants.LMB) {
            ShapePlacementState ps = ShapePlacementState.INSTANCE;
            if (ps.active) {
                if (ps.getAxisTranslationGizmo().isDragging())
                    ps.getAxisTranslationGizmo().endDrag();
                if (ps.getRotationGizmo().isDragging()) ps.getRotationGizmo().endDrag();
                if (ps.getScalingGizmo().isDragging()) {
                    // scaleX/Y/Z already reset to 1f each drag frame; ShapeToolState already updated
                    ps.getScalingGizmo().endDrag();
                }
                if (ps.getPlaneTranslationGizmo().isDragging())
                    ps.getPlaneTranslationGizmo().endDrag();
                if (ps.viewPlaneGizmo.isDragging()) ps.viewPlaneGizmo.endDrag();
            }
            ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
            if (cps.active) {
                if (cps.isAnyGizmoDragging()) {
                    if (cps.snapToGround) cps.dropToGround(Minecraft.getMinecraft().theWorld);
                    cps.recordPose();
                }
                if (cps.viewPlaneGizmo.isDragging()) cps.viewPlaneGizmo.endDrag();
                if (cps.getAxisTranslationGizmo().isDragging())
                    cps.getAxisTranslationGizmo().endDrag();
                if (cps.getPlaneTranslationGizmo().isDragging())
                    cps.getPlaneTranslationGizmo().endDrag();
                if (cps.getRotationGizmo().isDragging()) cps.getRotationGizmo().endDrag();
                if (cps.getScalingGizmo().isDragging()) cps.getScalingGizmo().endDrag();
            }
            MoveToolState ms = MoveToolState.INSTANCE;
            if (!cps.active && ms.active) {
                boolean moved = ms.isAnyGizmoDragging();
                if (ms.snapToGround && ms.isAnyGizmoDragging()) ms.dropToGround(Minecraft.getMinecraft().theWorld);
                if (ms.corners.dragging()) ms.corners.end();
                if (ms.viewPlaneGizmo.isDragging()) ms.viewPlaneGizmo.endDrag();
                if (ms.getAxisTranslationGizmo().isDragging())
                    ms.getAxisTranslationGizmo().endDrag();
                if (ms.getPlaneTranslationGizmo().isDragging())
                    ms.getPlaneTranslationGizmo().endDrag();
                if (ms.getRotationGizmo().isDragging()) ms.getRotationGizmo().endDrag();
                if (ms.getScalingGizmo().isDragging()) ms.getScalingGizmo().endDrag();
                if (moved) {
                    ms.recordPose();
                    if (DimensiumConfig.moveAutoConfirm
                            && !DimensiumEditorMode.INSTANCE.isInputSuspended()
                            && ms.history.current() > 0) confirmMove();
                }
            }
            MoveSelectionState mss = MoveSelectionState.INSTANCE;
            if (mss.active) {
                boolean passive = mss.autoEdit;
                boolean apply = (passive || DimensiumConfig.commitSelectionDrag) && mss.isAnyGizmoDragging();
                if (mss.rotation.isDragging()) mss.rotation.endDrag();
                if (mss.scaling.isDragging()) mss.scaling.endDrag();
                if (mss.centerViewPlane.isDragging()) mss.centerViewPlane.endDrag();
                if (mss.centerAxis.isDragging()) mss.centerAxis.endDrag();
                if (mss.centerPlane.isDragging()) mss.centerPlane.endDrag();
                if (mss.minAxis.isDragging()) mss.minAxis.endDrag();
                if (mss.minPlane.isDragging()) mss.minPlane.endDrag();
                if (mss.maxAxis.isDragging()) mss.maxAxis.endDrag();
                if (mss.maxPlane.isDragging()) mss.maxPlane.endDrag();
                if (apply) {
                    var current = SelectionState.INSTANCE;
                    if (current.renderVersion == mss.capturedSelVersion) confirmMoveSelection();
                    return;
                }
            }
            SelectionState sel = SelectionState.INSTANCE;
            if (sel.boxConfirmed) {
                if (SelectionRenderer.boxPos1Gizmo.isDragging()) SelectionRenderer.boxPos1Gizmo.endDrag();
                if (SelectionRenderer.boxPos1PlaneGizmo.isDragging()) SelectionRenderer.boxPos1PlaneGizmo.endDrag();
                if (SelectionRenderer.boxPos2Gizmo.isDragging()) SelectionRenderer.boxPos2Gizmo.endDrag();
                if (SelectionRenderer.boxPos2PlaneGizmo.isDragging()) SelectionRenderer.boxPos2PlaneGizmo.endDrag();
                if (SelectionRenderer.boxCenterViewPlaneGizmo.isDragging())
                    SelectionRenderer.boxCenterViewPlaneGizmo.endDrag();
                if (SelectionRenderer.boxCenterGizmo.isDragging()) SelectionRenderer.boxCenterGizmo.endDrag();
                if (SelectionRenderer.boxCenterPlaneGizmo.isDragging()) SelectionRenderer.boxCenterPlaneGizmo.endDrag();
            }
            PathToolState pts = PathToolState.INSTANCE;
            if (pts.stampRing.isDragging()) pts.finishRing();
            if (pts.getAxisTranslationGizmo().isDragging())
                pts.getAxisTranslationGizmo().endDrag();
            if (pts.getPlaneTranslationGizmo().isDragging())
                pts.getPlaneTranslationGizmo().endDrag();
            ModifyToolState mods = ModifyToolState.INSTANCE;
            if (mods.getAxisTranslationGizmo().isDragging())
                mods.getAxisTranslationGizmo().endDrag();
            if (mods.getPlaneTranslationGizmo().isDragging())
                mods.getPlaneTranslationGizmo().endDrag();
            ModellingToolState mtsDrag = ModellingToolState.INSTANCE;
            if (mtsDrag.getAxisTranslationGizmo().isDragging())
                mtsDrag.getAxisTranslationGizmo().endDrag();
            if (mtsDrag.getPlaneTranslationGizmo().isDragging())
                mtsDrag.getPlaneTranslationGizmo().endDrag();
        } else if (button == KeyConstants.RMB) {
            Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
            if (tool == Tool.SELECT) {
                SelectionState sel = SelectionState.INSTANCE;
                if (sel.pendingPos1) {
                    MovingObjectPosition mop = RenderUtils.raycastAtCursor();
                    if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                        sel.pendingPos2 = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
                        sel.pendingPos1 = false;
                        sel.boxConfirmed = true;
                        BoxSelectToolState box = BoxSelectToolState.INSTANCE;
                        box.stroke = box.effective(
                                leftSubtract || InputHandler.isCtrlDown(),
                                Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT));
                        Vec3DInt size =
                                sel.pendingPos.minus(sel.pendingPos2).abs().plus(1);
                        // Keep very large boxes editable until explicitly confirmed.
                        if (DimensiumConfig.autoConfirmBox
                                && SelectionState.fitsCopyLimit(size)
                                && (long) size.x() * size.y() * size.z() <= 1_048_576L) {
                            boolean editable = DimensiumConfig.editBoxOnRelease
                                    && (box.stroke == BooleanOp.ADD || box.stroke == BooleanOp.REPLACE);
                            Set<Long> base = Collections.emptySet();
                            if (editable && box.stroke == BooleanOp.ADD && sel.hasSelection()) {
                                base = new HashSet<>(sel.getSelectedBlocks());
                                if (DimensiumConfig.postTypeSelectionEditing)
                                    base.removeAll(SelectionState.aabbBlocks(sel.pendingPos, sel.pendingPos2));
                            }
                            commitBoxSelection(sel, box);
                            if (editable && sel.hasSelection())
                                MoveSelectionState.INSTANCE.editBox(sel, sel.pendingPos, sel.pendingPos2, base);
                            return;
                        }
                        SelectionRenderer.boxPos1ViewPlaneGizmo.reset();
                        SelectionRenderer.boxPos1PlaneGizmo.reset();
                        SelectionRenderer.boxPos1Gizmo.reset();
                        SelectionRenderer.boxPos2ViewPlaneGizmo.reset();
                        SelectionRenderer.boxPos2PlaneGizmo.reset();
                        SelectionRenderer.boxPos2Gizmo.reset();
                        SelectionRenderer.boxCenterViewPlaneGizmo.reset();
                        SelectionRenderer.boxCenterPlaneGizmo.reset();
                        SelectionRenderer.boxCenterGizmo.reset();
                    }
                }
            }
        }
    }

    public static void confirmMove() {
        confirmMove(false);
    }

    public static void confirmMove(boolean approximate) {
        MoveToolState ms = MoveToolState.INSTANCE;
        SelectionState sel = SelectionState.INSTANCE;
        if (!ms.active
                || !sel.hasSelection()
                || ms.capturedSelVersion != sel.renderVersion
                || ms.submittedVersion == sel.renderVersion) return;
        ms.rebuildIfNeeded();
        if (ms.whenReady(() -> confirmMove(approximate))) return;
        if (ms.selectionOnly) {
            var destination = ms.transformedSelection();
            if (destination.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.move.invalid");
                return;
            }
            var rotation = ShapeMath.buildRotationMatrix(ms.rot.x(), ms.rot.y(), ms.rot.z());
            var scale = ms.scale;
            boolean worldScale = ms.worldScale;
            ms.cancel();
            sel.applyOp(destination, BooleanOp.REPLACE);
            StackPlacement.INSTANCE.rememberAxes(sel.renderVersion, rotation, scale, worldScale);
            DimensiumEditorMode.INSTANCE.selectTool(DimensiumEditorMode.initialTool());
            return;
        }
        if (!ms.validMove(Minecraft.getMinecraft().theWorld, approximate || DimensiumConfig.approximateTiles)) {
            StatusBar.INSTANCE.showMessage("dimensium.move.invalid");
            return;
        }
        List<int[]> moveOps = ms.plannedMove();
        var preview = ms.preview;
        RemoteSelection.filterDestinations(moveOps, false, filtered -> {
            if (!ms.active
                    || ms.preparing()
                    || ms.submittedVersion == sel.renderVersion
                    || ms.preview != preview
                    || ms.capturedSelVersion != sel.renderVersion) return;
            if (filtered.size() != moveOps.size()) {
                StatusBar.INSTANCE.showMessage("dimensium.move.masked");
                return;
            }
            submitMove(ms, sel, moveOps);
        });
    }

    private static void submitMove(MoveToolState ms, SelectionState sel, List<int[]> moveOps) {
        long version = sel.renderVersion;
        ms.submittedVersion = version;
        boolean clear = DimensiumConfig.clearAfterMove;
        boolean keepMoving = DimensiumConfig.keepMoving;
        BlockSender.sendPlacement(moveOps, I18n.format("dimensium.action.move"), success -> {
            if (ms.submittedVersion == version) {
                ms.submittedVersion = -1;
                if (ms.active && ms.capturedSelVersion == version && success) ms.cancel();
            }
            if (success && sel.renderVersion == version) {
                if (clear) sel.clearSelection();
                else {
                    Set<Long> destination = new HashSet<>();
                    for (int[] op : moveOps)
                        if (op[3] != 0) destination.add(SelectionState.pack(Vec3DInt.from(op[0], op[1], op[2])));
                    sel.applyOp(destination, BooleanOp.REPLACE);
                }
                var editor = DimensiumEditorMode.INSTANCE;
                if (!keepMoving
                        && editor.isActive()
                        && editor.getSelectedTool() == Tool.MOVE
                        && !ClipboardPlacementState.INSTANCE.active) {
                    editor.selectTool(Tool.SELECT);
                }
            }
        });
    }

    public static void confirmPlacement() {
        ShapePlacementState ps = ShapePlacementState.INSTANCE;
        if (!ps.active) return;
        ps.rebuildIfNeeded();
        Runnable restoreShape = ps.restoreAction();
        ShapeToolState toolState = ShapeToolState.INSTANCE;
        SelectedBlockState sbs = SelectedBlockState.INSTANCE;
        if (sbs.selectedIsAir) {
            var volume = ps.preview;
            if (volume == null || volume.proposed.isEmpty()) return;
            RemoteSelection.filterDestinations(volume.toOps(), false, rows -> {
                if (!ps.active || ps.preview != volume || !sbs.selectedIsAir || rows.isEmpty()) return;
                BlockSender.sendChunkedLazy(() -> rows, I18n.format("dimensium.action.erase"), (tx, applied) -> {
                    ClientEditHistory.INSTANCE.rememberDraft(tx, restoreShape, Tool.SHAPE);
                    if (ps.preview == volume) ps.cancel();
                });
            });
            return;
        }

        // Snapshot all mutable state on the main thread before handing off to background.
        final Vec3DInt anchor = Vec3DInt.floor(ps.anchorF);
        final Vec3DInt dims = ps.baseDims;
        final ShapeToolState.ShapeType shapeType = toolState.shapeType;
        final boolean hollow = toolState.shapeHollow;
        final boolean keepExisting = toolState.shapeKeepExisting;
        final float exponent = toolState.shapeExponent;
        final int torusRingRadius = toolState.torusRingRadius;
        final int torusRingRadiusZ =
                toolState.torusSeparateAxes ? toolState.torusRingRadiusZ : toolState.torusRingRadius;
        final int torusTubeRadius = toolState.torusTubeRadius;
        final int tubeWallThickness = toolState.tubeWallThickness;
        final int polygonSides = toolState.shapePolygonSides;
        final float spiralSpacing = toolState.shapeSpiralSpacing;
        final float spiralTurns = toolState.shapeSpiralTurns;
        final float threshold = DimensiumConfig.shapeThreshold;
        final int[] material = sbs.material();
        if (material == null) {
            StatusBar.INSTANCE.showMessage("dimensium.ui.shape.no_material");
            return;
        }
        final boolean metaballBlend = toolState.metaballBlend;
        final int metaballBlendRadius = toolState.metaballBlendRadius;
        final String action =
                (hollow ? I18n.format("dimensium.ui.shape.hollow") + " " : "") + I18n.format(shapeType.label);

        final Mat3DFloat rotation = ShapeMath.buildRotationMatrix(ps.rot.x(), ps.rot.y(), ps.rot.z());
        final Vec3DInt[] bounds = ShapeMath.computeRotatedBounds(rotation, dims);

        // World queries must happen on the main thread; snapshot the result for the background supplier.
        final Set<Vec3DInt> existingNonAir;
        if (keepExisting || metaballBlend) {
            int blendRadius = metaballBlend ? metaballBlendRadius : 0;
            Vec3DInt scanMin = anchor.plus(bounds[0]).minus(Vec3DInt.from(blendRadius, blendRadius, blendRadius));
            Vec3DInt scanMax = anchor.plus(bounds[1]).plus(Vec3DInt.from(blendRadius, blendRadius, blendRadius));
            existingNonAir = new HashSet<>();
            World world = Minecraft.getMinecraft().theWorld;
            if (world != null) {
                Vec3DInt.forEachInclusive(scanMin, scanMax, pos -> {
                    if (WorldUtils.getBlock(world, pos) != Blocks.air) existingNonAir.add(pos);
                });
            }
        } else {
            existingNonAir = null;
        }

        BlockSender.sendChunkedLazy(
                () -> {
                    List<int[]> ops = new ArrayList<>();
                    ShapeMath.iterateRotatedShape(
                            shapeType,
                            dims,
                            hollow,
                            exponent,
                            torusRingRadius,
                            torusRingRadiusZ,
                            torusTubeRadius,
                            tubeWallThickness,
                            exponent,
                            polygonSides,
                            spiralSpacing,
                            spiralTurns,
                            threshold,
                            rotation,
                            bounds[0],
                            bounds[1],
                            offset -> {
                                Vec3DInt pos = anchor.plus(offset);
                                if (keepExisting && existingNonAir != null && existingNonAir.contains(pos)) return true;
                                ops.add(TileMaterial.operation(pos, material));
                                return true;
                            });

                    if (metaballBlend && metaballBlendRadius > 0 && !ops.isEmpty() && existingNonAir != null) {
                        Set<Vec3DInt> shapeVoxels = new HashSet<>(ops.size());
                        for (int[] op : ops) shapeVoxels.add(Vec3DInt.from(op[0], op[1], op[2]));
                        Set<Vec3DInt> terrain = new HashSet<>(existingNonAir);
                        terrain.removeAll(shapeVoxels);
                        if (!terrain.isEmpty()) {
                            Vec3DInt blendMin = anchor.plus(bounds[0])
                                    .minus(Vec3DInt.from(
                                            metaballBlendRadius, metaballBlendRadius, metaballBlendRadius));
                            Vec3DInt blendMax = anchor.plus(bounds[1])
                                    .plus(Vec3DInt.from(metaballBlendRadius, metaballBlendRadius, metaballBlendRadius));
                            for (Vec3DInt pos : ShapeBlendUtil.computeBlendPositions(
                                    shapeVoxels, terrain, blendMin, blendMax, metaballBlendRadius)) {
                                ops.add(TileMaterial.operation(pos, material));
                            }
                        }
                    }
                    return ops;
                },
                action,
                (tx, applied) -> ClientEditHistory.INSTANCE.rememberDraft(tx, restoreShape, Tool.SHAPE));
        ps.cancel();
    }

    public static void confirmClipboardPlacement() {
        confirmClipboardPlacement(false);
    }

    public static void confirmClipboardPlacement(boolean approximate) {
        ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
        if (!cps.active || cps.submitting()) return;
        if (cps.whenReady(() -> confirmClipboardPlacement(approximate))) return;
        if (cps.missingTiles > 0 && (!cps.allowPartial && !approximate || cps.offsets.isEmpty())) {
            StatusBar.INSTANCE.showMessage(
                    cps.offsets.isEmpty() ? "dimensium.clipboard.unavailable" : "dimensium.clipboard.missingTiles",
                    cps.missingTiles);
            return;
        }
        if (cps.mirrorInvalid) {
            StatusBar.INSTANCE.showMessage("dimensium.mirror.invalid");
            return;
        }
        if (cps.isOutsideWorld()) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.height");
            return;
        }
        List<int[]> placing = cps.toOps();
        if (!cps.validTilePlacement(placing, approximate || DimensiumConfig.approximateTiles)) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.special_transform");
            return;
        }
        var preview = cps.preview;
        boolean protect = cps.protectTiles;
        boolean partial = cps.allowPartial || approximate;
        var selection = SelectionState.INSTANCE;
        int clipboardVersion = selection.clipboardVersion;
        RemoteSelection.filterDestinations(placing, false, protect, true, filtered -> {
            if (!cps.active
                    || cps.missingTiles > 0 && !cps.allowPartial && !approximate
                    || cps.preparing()
                    || cps.preview != preview
                    || protect != cps.protectTiles
                    || partial != (cps.allowPartial || approximate)
                    || clipboardVersion != selection.clipboardVersion) return;
            boolean clipped = (protect || partial) && filtered.size() < placing.size();
            if (clipped) {
                try {
                    var groups = cps.groups();
                    if (groups != null) groups.keepWhole(placing, filtered);
                } catch (java.io.IOException | IllegalArgumentException ex) {
                    StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                    return;
                }
            }
            if (filtered.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
                return;
            }
            if (!cps.beginSubmit(preview)) return;
            var select = DimensiumConfig.selectOnPaste ? BlockSender.selectAfter(false) : null;
            var source = selection.blueprintSource();
            BlockSender.sendPlacement(filtered, I18n.format("dimensium.action.paste"), success -> {
                if (success) BlueprintUsage.record(source);
                if (!cps.finishSubmit(preview, success)) return;
                if (select != null) select.accept(0, filtered);
                cps.cancel();
            });
            if (clipped)
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.omitted_dest", placing.size() - filtered.size());
            else StatusBar.INSTANCE.showMessage("dimensium.clipboard.queued");
        });
    }

    /** Cancels any pending fill proposal (called on LMB or tool switch). */
    public static void cancelFillPreview() {
        BuilderToolState.INSTANCE.fillPreview = null;
    }

    /**
     * Returns the index of the closest point (from {@code positions}) to the screen-space mouse
     * cursor, or -1 if none is within {@code thresholdPx} pixels. Skips {@code skipIndex}.
     * Each entry in {@code positions} is {worldX, worldY, worldZ}.
     */
    public static int findNearestPointOnScreen(
            List<Vec3DInt> positions, int skipIndex, int mouseX, int mouseY, GizmoProjection proj, double thresholdPx) {
        // GizmoProjection.project() already maps GL window coords to the viewport panel's
        // GUI-space position, so projected coords compare directly to mouseX/mouseY.
        int best = -1;
        double bestD2 = thresholdPx * thresholdPx;
        for (int i = 0; i < positions.size(); i++) {
            if (i == skipIndex) continue;
            Vec2DDouble s = proj.project(positions.get(i).toDouble().plus(0.5));
            if (s == null) continue;
            double d2 = s.minus(Vec2DDouble.from(mouseX, mouseY)).lengthSq();
            if (d2 < bestD2) {
                bestD2 = d2;
                best = i;
            }
        }
        return best;
    }

    public static void applyPath() {
        applyPath(false);
    }

    public static void applyPath(boolean approximate) {
        PathToolState pts = PathToolState.INSTANCE;
        ChangeProposal p = pts.preview;
        if (p == null || p.proposed.isEmpty()) return;
        String pathAction = I18n.format("dimensium.action.path", I18n.format(pts.curveType.labelKey));
        List<int[]> ops = p.toOps();
        if (ops.isEmpty()) return;
        if (!approximate
                && !DimensiumConfig.approximateTiles
                && ops.stream().anyMatch(TileTransform::requiresApproval)) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.special_transform");
            return;
        }
        Runnable restore = pts.restoreAction();
        boolean keep = pts.keepExisting;
        RemoteSelection.filterDestinations(ops, keep, filtered -> {
            if (p != pts.preview || pts.keepExisting != keep || pts.pendingStamp == p) return;
            if (pts.allowPartial && pts.fillMode == PathToolState.PathFillMode.STAMP)
                try {
                    var sel = SelectionState.INSTANCE;
                    var index = pts.stampBlueprint != null
                            ? pts.stampBlueprint.placementGroups()
                            : sel.tileCount > 0 && sel.tileArchive != null
                                    ? new TileGroups(TileVisuals.entries(sel.tileArchive, sel.tileCount))
                                            .index(sel.firstTile)
                                    : null;
                    if (index != null) index.keepComplete(filtered);
                    for (var bp : pts.otherBlueprints) {
                        var extra = bp.placementGroups();
                        if (extra != null) extra.keepComplete(filtered);
                    }
                } catch (java.io.IOException | IllegalArgumentException invalid) {
                    StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                    return;
                }
            if (filtered.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
                return;
            }
            if (pts.fillMode == PathToolState.PathFillMode.STAMP) {
                var usage = pts.usage.accepted(filtered, DimensiumConfig.countPathOnce);
                pts.pendingStamp = p;
                BlockSender.sendPathPlacement(filtered, pathAction, (tx, done) -> {
                    if (pts.pendingStamp == p) pts.pendingStamp = null;
                    if (!done) return;
                    usage.run();
                    ClientEditHistory.INSTANCE.rememberPath(tx, restore);
                    if (p == pts.preview) pts.finishPath();
                });
            } else {
                BlockSender.sendChunkedLazy(
                        () -> filtered, pathAction, (tx, done) -> ClientEditHistory.INSTANCE.rememberPath(tx, restore));
                pts.finishPath();
            }
        });
    }

    public static void confirmModify() {
        confirmModify(false);
    }

    public static void confirmModify(boolean approximate) {
        ModifyToolState mods = ModifyToolState.INSTANCE;
        if (mods.ghostBlocks == null || mods.ghostBlocks.isEmpty()) return;
        if (!approximate
                && !DimensiumConfig.approximateTiles
                && mods.ghostBlocks.stream().anyMatch(TileTransform::requiresApproval)) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.special_transform");
            return;
        }
        String actionKey;
        switch (mods.mode) {
            case REVOLVE:
                actionKey = "dimensium.action.revolve";
                break;
            case TWIST:
                actionKey = "dimensium.action.twist";
                break;
            default:
                actionKey = "dimensium.action.translate_copies";
                break;
        }
        if (mods.mode == ModifyToolState.ModifyMode.TWIST) {
            SelectionState sel = SelectionState.INSTANCE;
            List<int[]> ops = SelectionOps.guardedMove(sel, mods.ghostBlocks);
            if (ops.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.height");
                return;
            }
            BlockSender.sendChunked(ops, I18n.format(actionKey));
        } else {
            BlockSender.sendChunked(mods.ghostBlocks, I18n.format(actionKey));
        }
        mods.clearAfterConfirm();
    }

    public static void applyModelling() {
        ModellingToolState mts = ModellingToolState.INSTANCE;
        SelectedBlockState sbs = SelectedBlockState.INSTANCE;
        mts.rebuildIfNeeded(sbs.selectedBlock);
        if (mts.preview == null || mts.preview.proposed.isEmpty()) {
            StatusBar.INSTANCE.showMessage("dimensium.model.empty");
            return;
        }

        boolean keepExisting = mts.pasteMode == ModellingToolState.PasteMode.KEEP_EXISTING;
        var preview = mts.preview;
        RemoteSelection.filterDestinations(preview.toOps(), keepExisting, ops -> {
            if (mts.preview != preview || keepExisting != (mts.pasteMode == ModellingToolState.PasteMode.KEEP_EXISTING))
                return;
            if (ops.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
                return;
            }
            Runnable restore = mts.restoreAction();
            var select = DimensiumConfig.selectAfterModelling ? BlockSender.selectAfter(false) : null;
            BlockSender.sendChunkedLazy(() -> ops, I18n.format("dimensium.action.modelling"), (tx, done) -> {
                ClientEditHistory.INSTANCE.rememberDraft(tx, restore, Tool.MODELLING);
                if (select != null) select.accept(tx, done);
            });
            mts.clear();
        });
    }

    /**
     * Returns true if any tool gizmo is currently being dragged.
     * Used by TickHandler to suppress LMB camera rotation when a tool drag is active.
     */
    public static boolean anyGizmoDragging() {
        if (LassoSelectToolState.INSTANCE.movingPoint()) return true;
        if (TransformPivot.editing() != null && TransformPivot.editing().arrows.isDragging()) return true;
        if (MirrorOrigin.editing() != null && MirrorOrigin.editing().arrows.isDragging()) return true;
        if (StackPlacement.INSTANCE.dragging()) return true;
        ShapePlacementState ps = ShapePlacementState.INSTANCE;
        if (ps.active && ps.isAnyGizmoDragging()) return true;
        ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
        if (cps.active && cps.isAnyGizmoDragging()) return true;
        MoveToolState ms = MoveToolState.INSTANCE;
        if (ms.active && ms.isAnyGizmoDragging()) return true;
        MoveSelectionState mss = MoveSelectionState.INSTANCE;
        if (mss.active && mss.isAnyGizmoDragging()) return true;
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.boxConfirmed
                && (SelectionRenderer.boxPos1Gizmo.isDragging()
                        || SelectionRenderer.boxPos1PlaneGizmo.isDragging()
                        || SelectionRenderer.boxPos2Gizmo.isDragging()
                        || SelectionRenderer.boxPos2PlaneGizmo.isDragging()
                        || SelectionRenderer.boxCenterViewPlaneGizmo.isDragging()
                        || SelectionRenderer.boxCenterGizmo.isDragging()
                        || SelectionRenderer.boxCenterPlaneGizmo.isDragging())) return true;
        if (PathToolState.INSTANCE.stampRing.isDragging()
                || PathToolState.INSTANCE.getAxisTranslationGizmo().isDragging()
                || PathToolState.INSTANCE.getPlaneTranslationGizmo().isDragging()) return true;
        if (ModifyToolState.INSTANCE.getAxisTranslationGizmo().isDragging()
                || ModifyToolState.INSTANCE.getPlaneTranslationGizmo().isDragging()) return true;
        return ModellingToolState.INSTANCE.getAxisTranslationGizmo().isDragging()
                || ModellingToolState.INSTANCE.getPlaneTranslationGizmo().isDragging();
    }

    /**
     * Commits the proposed min/max from {@link MoveSelectionState} into the live selection.
     * For cuboid selections, replaces with the new AABB. For non-cuboid, translates all blocks.
     */
    public static void confirmMoveSelection() {
        MoveSelectionState mss = MoveSelectionState.INSTANCE;
        if (!mss.active) return;
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection() || mss.capturedSelVersion != sel.renderVersion) {
            mss.cancel();
            return;
        }
        if (mss.transformed()) {
            if (!mss.applyTransform(sel))
                StatusBar.INSTANCE.showMessage(
                        "dimensium.selection.bounds", DimensiumConfig.maxCopyVolume, Math.max(1048576L, sel.size()));
            return;
        }
        if (mss.isCuboid) {
            Vec3DInt newMin = mss.proposedMin.min(mss.proposedMax);
            Vec3DInt newMax = mss.proposedMin.max(mss.proposedMax);
            Vec3DInt size = newMax.minus(newMin).plus(1);
            if (newMin.y() < 0
                    || newMax.y() > 255
                    || !SelectionState.fitsCopyLimit(size)
                    || (long) size.x() * size.y() * size.z() > Math.max(1048576L, sel.size())) {
                StatusBar.INSTANCE.showMessage(
                        "dimensium.selection.bounds", DimensiumConfig.maxCopyVolume, Math.max(1048576L, sel.size()));
            } else if (!newMin.equals(mss.originalMin) || !newMax.equals(mss.originalMax)) {
                mss.applyBox(sel, newMin, newMax);
                return;
            }
        } else {
            Vec3DInt delta = SelectionState.clampTranslation(
                    mss.originalMin, mss.originalMax, mss.proposedMin.minus(mss.originalMin));
            if (!delta.equals(Vec3DInt.ZERO)) {
                Set<Long> translated = new HashSet<>(sel.size());
                for (long key : sel.getSelectedBlocks()) {
                    translated.add(
                            SelectionState.pack(SelectionState.unpack(key).plus(delta)));
                }
                sel.applyOp(translated, BooleanOp.REPLACE);
            }
        }
        mss.cancel();
    }

    /** Commits the pending box selection (boxConfirmed state) and clears gizmo state. */
    public static void commitBoxSelection(SelectionState sel, BoxSelectToolState ts) {
        sel.applyOp(
                SelectionState.aabbBlocks(sel.pendingPos, sel.pendingPos2),
                ts.stroke == null ? ts.booleanOp : ts.stroke);
        ts.stroke = null;
        sel.boxConfirmed = false;
        SelectionRenderer.boxPos1ViewPlaneGizmo.reset();
        SelectionRenderer.boxPos1PlaneGizmo.reset();
        SelectionRenderer.boxPos1Gizmo.reset();
        SelectionRenderer.boxPos2ViewPlaneGizmo.reset();
        SelectionRenderer.boxPos2PlaneGizmo.reset();
        SelectionRenderer.boxPos2Gizmo.reset();
        SelectionRenderer.boxCenterViewPlaneGizmo.reset();
        SelectionRenderer.boxCenterPlaneGizmo.reset();
        SelectionRenderer.boxCenterGizmo.reset();
    }
}

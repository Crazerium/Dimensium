/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.AnchorSnap;
import github.thehighcruw.dimensium.editor.handler.ExtrudeHelper;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class PathBrushInput implements BrushInput {

    public static final PathBrushInput INSTANCE = new PathBrushInput();

    private boolean dragRecorded;

    private PathBrushInput() {}

    @Override
    public void onMouseClick(int button, Minecraft mc, MovingObjectPosition mop) {
        FreecamState freecamState = FreecamState.INSTANCE;
        int mouseX = (int) freecamState.cursorX, mouseY = (int) freecamState.cursorY;
        PathToolState pathToolState = PathToolState.INSTANCE;

        if (button == KeyConstants.RMB) {
            if (mc.renderViewEntity != null) {
                var eye = mc.renderViewEntity;
                Vec3DInt position = mop != null
                                && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                                && !InputHandler.isAltDown()
                                && (!InputHandler.isCtrlDown()
                                        || mop.hitVec.squareDistanceTo(
                                                        eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ)
                                                <= (double) DimensiumConfig.pathRadius * DimensiumConfig.pathRadius)
                        ? Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ)
                                .plus(ExtrudeHelper.sideToOutwardDir(mop.sideHit))
                        : CameraTarget.pointAtDistance(eye, DimensiumConfig.pathRadius);
                ItemStack block = SelectedBlockState.INSTANCE.selectedBlock;
                if (block != null) block = block.copy();
                PathToolState.PathPoint point = new PathToolState.PathPoint(position, 0, block);
                pathToolState.addPoint(point);
            }
            return;
        }

        if (button == KeyConstants.LMB) {
            EntityLivingBase eye = mc.renderViewEntity;
            List<Vec3DInt> pointPositions = new ArrayList<>(pathToolState.points.size());
            for (PathToolState.PathPoint point : pathToolState.points) pointPositions.add(point.pos);
            int bestIdx = GuiDimensiumOverlay.findNearestPointOnScreen(
                    pointPositions,
                    pathToolState.selectedIndex,
                    mouseX,
                    mouseY,
                    pathToolState.getAxisTranslationGizmo().getProjection(),
                    PathMath.POINT_SELECTION_THRESHOLD_PX);
            if (pathToolState.movingStamp()
                    && eye != null
                    && pathToolState.stampRing.hoveredAxis
                            != github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo.Axis.NONE) {
                pathToolState.startRing(mouseX, mouseY);
            } else if (bestIdx >= 0 && !pathToolState.movingStamp()) {
                pathToolState.selectedIndex = bestIdx;
                pathToolState.getAxisTranslationGizmo().reset();
            } else if (pathToolState.getAxisTranslationGizmo().hoveredAxis != TranslationGizmo.Axis.NONE
                    && pathToolState.selectedPoint() != null
                    && eye != null) {
                Vec3DDouble gizmoPos = pathToolState.handleCenter();
                dragRecorded = false;
                pathToolState
                        .getAxisTranslationGizmo()
                        .startDrag(mouseX, mouseY, gizmoPos, gizmoPos, pathToolState.handleRotation());
            } else if (pathToolState.getPlaneTranslationGizmo().hoveredPlane != PlaneTranslationGizmo.Plane.NONE
                    && pathToolState.selectedPoint() != null
                    && eye != null) {
                Vec3DDouble gizmoPos = pathToolState.handleCenter();
                dragRecorded = false;
                pathToolState
                        .getPlaneTranslationGizmo()
                        .startDrag(mouseX, mouseY, gizmoPos, gizmoPos, pathToolState.handleRotation());
            }
        }
    }

    @Override
    public void onGizmoDrag(int mx, int my, boolean snap) {
        PathToolState pathToolState = PathToolState.INSTANCE;
        PathToolState.PathPoint selPt = pathToolState.selectedPoint();
        if (selPt == null) return;
        if (pathToolState.movingStamp() && pathToolState.stampRing.isDragging()) {
            pathToolState.dragRing(mx, my);
            return;
        }
        if (pathToolState.getAxisTranslationGizmo().isDragging()
                || pathToolState.getPlaneTranslationGizmo().isDragging()) {
            Vec3DDouble anchor = pathToolState.getAxisTranslationGizmo().isDragging()
                    ? pathToolState.getAxisTranslationGizmo().updateDrag(mx, my)
                    : pathToolState.getPlaneTranslationGizmo().updateDrag(mx, my);
            if (anchor != null) {
                boolean offset = pathToolState.movingStamp();
                Vec3DInt next;
                if (offset) {
                    Vec3DDouble origin =
                            pathToolState.points.get(0).pos.toDouble().plus(0.5);
                    Vec3DDouble delta = anchor.minus(origin);
                    next = Vec3DInt.round(pathToolState.firstRotation.mulTransposeD(delta.x(), delta.y(), delta.z()));
                } else {
                    next = Vec3DInt.from(
                            AnchorSnap.toInt(anchor.x(), snap),
                            AnchorSnap.toInt(anchor.y(), snap),
                            AnchorSnap.toInt(anchor.z(), snap));
                }
                if (next.equals(offset ? pathToolState.stampOffset : selPt.pos)) return;
                if (!dragRecorded) pathToolState.remember();
                dragRecorded = true;
                if (offset) pathToolState.stampOffset = next;
                else selPt.pos = next;
                pathToolState.invalidatePath();
            }
        }
    }
}

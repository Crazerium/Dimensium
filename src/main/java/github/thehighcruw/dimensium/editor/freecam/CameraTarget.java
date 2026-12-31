/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.editor.window.viewport.world.SelectionRenderer;
import github.thehighcruw.dimensium.shared.BoundingBox;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.input.Keyboard;

public final class CameraTarget {

    private CameraTarget() {}

    // A click in the sidebar has no useful cursor ray. Aim straight down the viewport instead.
    static Vec3DDouble direction(FreecamEntity cam) {
        if (!ViewportPanel.INSTANCE.isHovered()) return FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch)[0];
        FreecamState fs = FreecamState.INSTANCE;
        return cursorDirection(cam, fs.cursorX, fs.cursorY, RenderUtils.scaledWidth(), RenderUtils.scaledHeight());
    }

    public static Vec3DDouble cursorDirection(EntityLivingBase eye, double x, double y, int width, int height) {
        ViewportState vp = ViewportRegistry.INSTANCE.active();
        double ndcX = vp != null ? vp.cursorToNdcX(x, width) : 1 - 2 * x / width;
        double ndcY = vp != null ? vp.cursorToNdcY(y, height) : 1 - 2 * y / height;
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(eye.rotationYaw, eye.rotationPitch);
        FreecamState fs = FreecamState.INSTANCE;
        return basis[0].plus(basis[1].times(ndcX * fs.projTanHX))
                .plus(basis[2].times(ndcY * fs.projTanHY))
                .normalize();
    }

    public static Vec3DInt pointInAir(EntityLivingBase eye, Vec3DInt previous) {
        Vec3DDouble origin = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);
        double distance = previous == null
                ? 8
                : Math.max(1, previous.toDouble().plus(.5).minus(origin).length());
        return pointAtDistance(eye, distance);
    }

    private static Vec3DDouble rayStart(EntityLivingBase eye, Vec3DDouble origin, Vec3DDouble ray) {
        var fs = FreecamState.INSTANCE;
        if (!fs.orthographic || !fs.active) return origin;
        var forward = FreecamUtils.cameraBasis(eye.rotationYaw, eye.rotationPitch)[0];
        double dot = forward.dot(ray);
        if (dot <= 0 || fs.projTanHY <= 0) return origin;
        return origin.plus(ray.divide(dot).minus(forward).times(fs.halfHeight / fs.projTanHY));
    }

    private static Vec3DDouble rayAxis(EntityLivingBase eye, Vec3DDouble ray) {
        var fs = FreecamState.INSTANCE;
        return fs.active && fs.orthographic ? FreecamUtils.cameraBasis(eye.rotationYaw, eye.rotationPitch)[0] : ray;
    }

    public static Vec3DInt pointAtDistance(EntityLivingBase eye, double distance) {
        Vec3DDouble origin = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);
        FreecamState fs = FreecamState.INSTANCE;
        Vec3DDouble ray =
                cursorDirection(eye, fs.cursorX, fs.cursorY, RenderUtils.scaledWidth(), RenderUtils.scaledHeight());
        Vec3DInt result =
                Vec3DInt.floor(rayStart(eye, origin, ray).plus(rayAxis(eye, ray).times(distance)));
        return result.withAxis(1, Math.max(0, Math.min(255, result.y())));
    }

    /** Walk only cells intersected by the cursor, up to the first visible world surface. */
    public static PreviewRay.Hit previewHit(ChangeProposal preview, MovingObjectPosition worldHit) {
        var mc = Minecraft.getMinecraft();
        var eye = mc.renderViewEntity;
        if (eye == null || !ViewportPanel.INSTANCE.isHovered()) return null;
        var fs = FreecamState.INSTANCE;
        var direction =
                cursorDirection(eye, fs.cursorX, fs.cursorY, RenderUtils.scaledWidth(), RenderUtils.scaledHeight());
        var origin = rayStart(eye, Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ), direction);
        var axis = rayAxis(eye, direction);
        double distance = DimensiumConfig.raycastDistance;
        if (worldHit != null && worldHit.hitVec != null) {
            var p = worldHit.hitVec;
            distance = Math.min(
                    distance,
                    Vec3DDouble.from(p.xCoord, p.yCoord, p.zCoord).minus(origin).length() + 1e-5);
        }
        return traceParts(
                SelectionRenderer.displayedPaste(preview),
                origin.plus(axis.times(DimensiumConfig.raycastNearClip)),
                axis,
                distance - DimensiumConfig.raycastNearClip);
    }

    private static double boundary(double origin, int cell, double direction) {
        if (direction == 0) return Double.POSITIVE_INFINITY;
        return (cell + (direction > 0 ? 1 : 0) - origin) / direction;
    }

    static Vec3DInt tracePreview(ChangeProposal proposal, Vec3DDouble start, Vec3DDouble axis, double distance) {
        var hit = traceParts(proposal, start, axis, distance);
        return hit == null ? null : hit.position();
    }

    private static PreviewRay.Hit traceParts(
            ChangeProposal proposal, Vec3DDouble start, Vec3DDouble axis, double distance) {
        var cell = Vec3DInt.floor(start);
        int x = cell.x(), y = cell.y(), z = cell.z();
        double dx = axis.x(), dy = axis.y(), dz = axis.z();
        double tx = boundary(start.x(), x, dx), ty = boundary(start.y(), y, dy), tz = boundary(start.z(), z, dz);
        double stepX = Math.abs(1 / dx), stepY = Math.abs(1 / dy), stepZ = Math.abs(1 / dz);
        for (double t = 0; t <= distance; ) {
            if (y >= 0 && y <= 255) {
                int[] data = proposal.proposed.get(ChangeProposal.packKey(x, y, z));
                if (data != null && data[0] != 0) {
                    var hit = PreviewRay.intersect(
                            proposal,
                            data,
                            Vec3DInt.from(x, y, z),
                            start,
                            axis,
                            Math.min(distance, Math.min(tx, Math.min(ty, tz))));
                    if (hit != null) return hit;
                }
            }
            t = Math.min(tx, Math.min(ty, tz));
            if (!Double.isFinite(t)) break;
            if (tx <= t) {
                x += dx > 0 ? 1 : -1;
                tx += stepX;
            }
            if (ty <= t) {
                y += dy > 0 ? 1 : -1;
                ty += stepY;
            }
            if (tz <= t) {
                z += dz > 0 ? 1 : -1;
                tz += stepZ;
            }
        }
        return null;
    }

    public static MovingObjectPosition raycast(EntityLivingBase eye, Vec3DDouble ray) {
        Vec3DDouble origin = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);
        origin = rayStart(eye, origin, ray);
        ray = rayAxis(eye, ray);
        Vec3DDouble start = origin.plus(ray.times(DimensiumConfig.raycastNearClip));
        Vec3DDouble end = origin.plus(ray.times(DimensiumConfig.raycastDistance));
        return Minecraft.getMinecraft()
                .theWorld
                .rayTraceBlocks(
                        Vec3.createVectorHelper(start.x(), start.y(), start.z()),
                        Vec3.createVectorHelper(end.x(), end.y(), end.z()));
    }

    /** Sidebar clicks have no viewport cursor. Aim new measurements down the centre ray. */
    public static Vec3DInt measurementPoint(FreecamEntity camera) {
        var forward = FreecamUtils.cameraBasis(camera.rotationYaw, camera.rotationPitch)[0];
        var hit = raycast(camera, forward);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK)
            return Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ);
        return inFront(
                Vec3DDouble.from(camera.posX, camera.posY + camera.getEyeHeight(), camera.posZ),
                forward,
                DimensiumConfig.directionalRadius);
    }

    static Vec3DInt inFront(Vec3DDouble eye, Vec3DDouble forward, int distance) {
        return SelectionState.clampCorner(Vec3DInt.floor(eye.plus(forward.times(distance))));
    }

    public static Vec3DInt pastePosition(Vec3DInt size) {
        FreecamEntity cam = FreecamState.INSTANCE.cameraEntity;
        Vec3DDouble ray = direction(cam);
        MovingObjectPosition hit = raycast(cam, ray);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            return againstFace(Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ), size, hit.sideHit);
        }
        double distance = Math.max(8, size.toDouble().length() * 0.75 + 2);
        Vec3DDouble center = Vec3DDouble.from(cam.posX, cam.posY, cam.posZ).plus(ray.times(distance));
        Vec3DInt corner = center.minus(size.toDouble().times(0.5)).round();
        return Vec3DInt.from(corner.x(), Math.max(0, Math.min(256 - size.y(), corner.y())), corner.z());
    }

    static Vec3DInt againstFace(Vec3DInt block, Vec3DInt size, int side) {
        int x = side == 4 ? -size.x() : side == 5 ? 1 : -size.x() / 2;
        int y = side == 0 ? -size.y() : side == 1 ? 1 : -size.y() / 2;
        int z = side == 2 ? -size.z() : side == 3 ? 1 : -size.z() / 2;
        return block.plus(Vec3DInt.from(x, y, z));
    }

    static float[] viewAngles(int key, boolean reverse, float yaw, float pitch, boolean fine) {
        int step = fine && !reverse ? 15 : 90;
        float snappedYaw = Math.round(yaw / step) * step;
        float snappedPitch = Math.round(pitch / step) * step;
        return switch (key) {
            case Keyboard.KEY_NUMPAD9 -> new float[] {yaw + 180, -pitch};
            case Keyboard.KEY_NUMPAD1 -> new float[] {reverse ? 180 : 0, 0};
            case Keyboard.KEY_NUMPAD3 -> new float[] {reverse ? -90 : 90, 0};
            case Keyboard.KEY_NUMPAD7 -> new float[] {Math.round(yaw / 90f) * 90f, reverse ? -90 : 90};
            case Keyboard.KEY_NUMPAD4, Keyboard.KEY_NUMPAD6 ->
                new float[] {snappedYaw + (key == Keyboard.KEY_NUMPAD4 ? -step : step), snappedPitch};
            case Keyboard.KEY_NUMPAD2, Keyboard.KEY_NUMPAD8 ->
                new float[] {
                    snappedYaw, Math.max(-90, Math.min(90, snappedPitch + (key == Keyboard.KEY_NUMPAD2 ? -step : step)))
                };
            default -> null;
        };
    }

    public static boolean fixedView(int key, boolean reverse) {
        FreecamState fs = FreecamState.INSTANCE;
        FreecamEntity cam = fs.cameraEntity;
        if (cam == null) return false;
        if (key == Keyboard.KEY_NUMPAD5) {
            if (!fs.orthographic) {
                double distance = fs.focusedPivot ? fs.orbitDist : DimensiumConfig.directionalRadius;
                fs.halfHeight = (float) Math.max(1, Math.min(256, distance * fs.projTanHY));
            }
            fs.fixedProjection = fs.orthographic = !fs.orthographic;
            return true;
        }
        float[] angles = viewAngles(key, reverse, cam.rotationYaw, cam.rotationPitch, DimensiumConfig.fineNumpadTurns);
        if (angles == null) return false;
        if (!fs.focusedPivot && !fs.fixedProjection) {
            fs.orbitDist = DimensiumConfig.directionalRadius;
            fs.pivot = Vec3DDouble.from(cam.posX, cam.posY, cam.posZ)
                    .plus(FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch)[0].times(fs.orbitDist));
        }
        if (!fs.orthographic) {
            fs.halfHeight = (float) Math.max(1, Math.min(256, fs.orbitDist * fs.projTanHY));
            fs.orthographic = true;
            fs.fixedProjection = true;
        }
        cam.rotationYaw = angles[0];
        cam.rotationPitch = angles[1];
        fs.orbiting = false;
        fs.focusedPivot = DimensiumConfig.zoomToView;
        Vec3DDouble p = fs.pivot.minus(FreecamUtils.cameraBasis(angles[0], angles[1])[0].times(fs.orbitDist));
        cam.setPosition(p.x(), p.y(), p.z());
        FreecamState.copyPosition(cam, cam);
        return true;
    }

    public static void focusLatest() {
        var fs = FreecamState.INSTANCE;
        var points = PathToolState.INSTANCE.points;
        if (fs.cameraEntity == null
                || DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.PATH
                || points.isEmpty()) {
            focus();
            return;
        }
        int index = PathToolState.INSTANCE.selectedIndex;
        var point = points.get(index >= 0 && index < points.size() ? index : points.size() - 1);
        fs.selectionFocus = false;
        frame(
                fs,
                fs.cameraEntity,
                point.pos.toDouble().plus(.5),
                Vec3DDouble.from(.5, .5, .5).times(Math.max(1, point.radius)),
                Vec3DFloat.ZERO);
    }

    public static void focus() {
        FreecamState fs = FreecamState.INSTANCE;
        FreecamEntity cam = fs.cameraEntity;
        if (cam == null) return;
        fs.selectionFocus = false;
        ClipboardPlacementState paste = ClipboardPlacementState.INSTANCE;
        if (paste.active) {
            Vec3DDouble center = paste.center();
            Vec3DDouble origin =
                    center.plus(paste.pivot.worldOffset(paste.scale, paste.rot).toDouble());
            Vec3DDouble extent = center.minus(paste.anchorF.toDouble())
                    .plus(paste.pivot.localOffset(paste.scale).toDouble().abs());
            frame(fs, cam, origin, extent, paste.rot);
            return;
        }
        ShapePlacementState shape = ShapePlacementState.INSTANCE;
        if (shape.active) {
            shape.rebuildIfNeeded();
            frame(fs, cam, shape.center(), shape.baseDims.toDouble().times(0.5), shape.rot);
            return;
        }

        SelectionState sel = SelectionState.INSTANCE;
        MoveSelectionState box = MoveSelectionState.INSTANCE;
        MoveToolState move = MoveToolState.INSTANCE;
        Vec3DInt min, max;
        if (StackPlacement.INSTANCE.active()) {
            Vec3DInt delta = StackPlacement.INSTANCE.offset();
            min = sel.min().min(sel.min().plus(delta));
            max = sel.max().max(sel.max().plus(delta));
        } else if (box.active) {
            fs.selectionFocus = true;
            min = box.proposedMin.min(box.proposedMax);
            max = box.proposedMax.max(box.proposedMin);
        } else if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                && !PathToolState.INSTANCE.points.isEmpty()) {
            min = max = PathToolState.INSTANCE.points.get(0).pos;
            for (var point : PathToolState.INSTANCE.points) {
                min = min.min(point.pos);
                max = max.max(point.pos);
            }
        } else if (move.active && move.ghostBlocks != null && !move.ghostBlocks.isEmpty()) {
            min = Vec3DInt.from(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
            max = Vec3DInt.from(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
            for (int[] block : move.ghostBlocks) {
                Vec3DInt p = Vec3DInt.from(block[0], block[1], block[2]);
                min = min.min(p);
                max = max.max(p);
            }
        } else if (sel.pendingPos1 || sel.boxConfirmed || sel.hasSelection()) {
            MovingObjectPosition hit = sel.pendingPos1 ? RenderUtils.raycastAtCursor() : null;
            Vec3DInt end = hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    ? Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ)
                    : sel.pendingPos;
            fs.selectionFocus = true;
            BoundingBox bounds = selectionBounds(sel, end);
            min = bounds.minimum();
            max = bounds.maximum();
        } else {
            MovingObjectPosition hit = raycast(cam, direction(cam));
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
            min = max = Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ);
        }
        Vec3DDouble half = max.minus(min).plus(1).toDouble().times(0.5);
        Vec3DDouble center = min.toDouble().plus(half);
        if (move.active && !box.active && move.pivot.custom()) {
            Vec3DDouble origin = move.gizmoPos().plus(move.pivotOffset().toDouble());
            half = half.plus(origin.minus(center).abs());
            center = origin;
        }
        frame(fs, cam, center, half, Vec3DFloat.ZERO);
    }

    static BoundingBox selectionBounds(SelectionState sel, Vec3DInt cursor) {
        if (!sel.pendingPos1 && !sel.boxConfirmed) return BoundingBox.from(sel.min(), sel.max());
        Vec3DInt end = sel.pendingPos1 ? cursor : sel.pendingPos2;
        BoundingBox box = BoundingBox.from(sel.pendingPos.min(end), sel.pendingPos.max(end));
        return sel.hasSelection() ? box.union(BoundingBox.from(sel.min(), sel.max())) : box;
    }

    private static void frame(
            FreecamState fs, FreecamEntity cam, Vec3DDouble center, Vec3DDouble half, Vec3DFloat rotation) {
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch);
        Minecraft mc = Minecraft.getMinecraft();
        ViewportState vp = ViewportRegistry.INSTANCE.active();
        double tanX = fs.projTanHX, tanY = fs.projTanHY;
        // The viewport displays a center crop of the full framebuffer.
        if (vp != null && vp.contentW > 1 && vp.contentH > 1) {
            tanX *= vp.contentW / mc.displayWidth;
            tanY *= vp.contentH / mc.displayHeight;
        }
        fs.pivot = center;
        // Project the camera basis into the object's frame to fit its rotated and scaled bounds.
        Mat3DFloat matrix = Mat3DFloat.fromEulerDeg(rotation.x(), rotation.y(), rotation.z());
        Vec3DDouble[] local = new Vec3DDouble[3];
        for (int i = 0; i < 3; i++) {
            Vec3DDouble axis = basis[i];
            local[i] = matrix.mulTransposeD(axis.x(), axis.y(), axis.z());
        }
        fs.orbitDist = fitDistance(half, local, tanX, tanY);
        if (fs.orthographic) {
            double aspect = vp == null || vp.contentW <= 1
                    ? (double) mc.displayWidth / mc.displayHeight
                    : vp.contentW / vp.contentH;
            double height = 1.12 * Math.max(half.dot(local[1].abs()) / aspect, half.dot(local[2].abs()));
            double multiplier = vp == null || vp.contentH <= 1 ? 1 : mc.displayHeight / vp.contentH;
            fs.halfHeight = (float) Math.max(1, height * multiplier);
        }
        fs.orbiting = false;
        fs.focusedPivot = true;
        Vec3DDouble p = fs.pivot.minus(basis[0].times(fs.orbitDist));
        cam.setPosition(p.x(), p.y(), p.z());
        FreecamState.copyPosition(cam, cam);
    }

    static double fitDistance(Vec3DDouble half, Vec3DDouble[] basis, double tanX, double tanY) {
        double depth = half.dot(basis[0].abs());
        double width = half.dot(basis[1].abs()) / Math.max(0.01, tanX);
        double height = half.dot(basis[2].abs()) / Math.max(0.01, tanY);
        return Math.max(3, depth + 1.12 * Math.max(width, height));
    }
}

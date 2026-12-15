/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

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

    public static MovingObjectPosition raycast(EntityLivingBase eye, Vec3DDouble ray) {
        Vec3DDouble origin = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);
        Vec3DDouble start = origin.plus(ray.times(DimensiumConfig.raycastNearClip));
        Vec3DDouble end = origin.plus(ray.times(DimensiumConfig.raycastDistance));
        return Minecraft.getMinecraft()
                .theWorld
                .rayTraceBlocks(
                        Vec3.createVectorHelper(start.x(), start.y(), start.z()),
                        Vec3.createVectorHelper(end.x(), end.y(), end.z()));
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

    public static void focus() {
        FreecamState fs = FreecamState.INSTANCE;
        FreecamEntity cam = fs.cameraEntity;
        if (cam == null) return;
        SelectionState sel = SelectionState.INSTANCE;
        Vec3DInt min, max;
        if (sel.boxConfirmed) {
            min = sel.pendingPos.min(sel.pendingPos2);
            max = sel.pendingPos.max(sel.pendingPos2);
        } else if (sel.hasSelection()) {
            min = sel.min();
            max = sel.max();
        } else {
            MovingObjectPosition hit = raycast(cam, direction(cam));
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
            min = max = Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ);
        }
        Vec3DDouble half = max.minus(min).plus(1).toDouble().times(0.5);
        Vec3DDouble[] basis = FreecamUtils.cameraBasis(cam.rotationYaw, cam.rotationPitch);
        Minecraft mc = Minecraft.getMinecraft();
        ViewportState vp = ViewportRegistry.INSTANCE.active();
        double tanX = fs.projTanHX, tanY = fs.projTanHY;
        // The viewport displays a center crop of the full framebuffer.
        if (vp != null && vp.contentW > 1 && vp.contentH > 1) {
            tanX *= vp.contentW / mc.displayWidth;
            tanY *= vp.contentH / mc.displayHeight;
        }
        fs.pivot = min.toDouble().plus(half);
        fs.orbitDist = fitDistance(half, basis, tanX, tanY);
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

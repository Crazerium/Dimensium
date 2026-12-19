/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;

public class FreecamState {

    public static final FreecamState INSTANCE = new FreecamState();

    public boolean active = false;

    // Camera zoom speed (blocks per scroll step).
    public float speed = 0.5f;

    // Software cursor position in scaled pixels.
    public float cursorX = 0, cursorY = 0;

    // Actual perspective projection tangents captured from GL each frame.
    // Defaults match 70° vertical FOV at 4:3 until first frame is rendered.
    public float projTanHX = (float) (Math.tan(Math.toRadians(35)) * 4.0 / 3.0);
    public float projTanHY = (float) Math.tan(Math.toRadians(35));

    // Camera drag state set by InputHandler; read by TickHandler each render frame.
    // "pressing" = button held but drag threshold not yet reached.
    // "dragging" = threshold exceeded, camera operation is active.
    public boolean lmbPressing = false;
    public boolean lmbDragging = false;
    public float lmbPressX, lmbPressY;
    public boolean rmbPressing = false;
    public boolean rmbDragging = false;
    public float rmbPressX, rmbPressY;

    // True from CameraMod+LMB/RMB press until the button is physically released.
    // Persists even if the modifier key is released mid-drag.
    public boolean cameraLmbDragActive = false;
    public boolean cameraRmbDragActive = false;

    // Orbit state — CameraMod+LMB or orbit-crosshair keybinding.
    public boolean orbiting = false;
    public boolean focusedPivot;
    public boolean middleCursor;
    public boolean middleHeld, middlePan, middleDragged;
    public float middleX, middleY;
    public Vec3DDouble pivot = Vec3DDouble.ZERO;
    // Distance from camera to pivot along the cursor ray at orbit start.
    public double orbitDist;
    // NDC position of the cursor at orbit start; pivot is kept on this ray throughout.
    public double orbitNdcX, orbitNdcY;

    private EntityLivingBase savedViewEntity = null;
    public FreecamEntity cameraEntity = null;

    public void resetMouseDragState() {
        lmbPressing = false;
        lmbDragging = false;
        rmbPressing = false;
        rmbDragging = false;
        cameraLmbDragActive = false;
        cameraRmbDragActive = false;
        middleHeld = middleDragged = middlePan = middleCursor = false;
        orbiting = false;
        focusedPivot = false;
    }

    public void activate() {
        Minecraft mc = Minecraft.getMinecraft();
        if (active || mc.thePlayer == null || mc.theWorld == null) return;

        // Reset software cursor to screen centre on every open.
        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        cursorX = sr.getScaledWidth() / 2f;
        cursorY = sr.getScaledHeight() / 2f;

        resetMouseDragState();
        savedViewEntity = mc.renderViewEntity;

        if (!ViewportRegistry.INSTANCE.viewports.isEmpty()) {
            // Viewports persisted from the previous session — restore camera state, then
            // snap the active viewport's camera to the current player position so opening
            // the editor always begins from where the player is standing.
            ViewportRegistry.INSTANCE.restore();
            if (cameraEntity != null) {
                cameraEntity.setPosition(
                        mc.thePlayer.posX, mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), mc.thePlayer.posZ);
                cameraEntity.rotationYaw = mc.thePlayer.rotationYaw;
                cameraEntity.rotationPitch = mc.thePlayer.rotationPitch;
                copyPosition(cameraEntity, cameraEntity);
            }
        } else {
            // First open (or after a world disconnect cleared everything) — create a fresh viewport.
            cameraEntity = new FreecamEntity(mc.theWorld);
            cameraEntity.setPosition(
                    mc.thePlayer.posX, mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), mc.thePlayer.posZ);
            cameraEntity.rotationYaw = mc.thePlayer.rotationYaw;
            cameraEntity.rotationPitch = mc.thePlayer.rotationPitch;
            copyPosition(cameraEntity, cameraEntity);

            orbiting = false;

            mc.renderViewEntity = cameraEntity;
            ViewportRegistry.INSTANCE.init(cameraEntity);
        }

        active = true;
    }

    public static void copyPosition(FreecamEntity src, FreecamEntity dst) {
        dst.prevRotationYaw = src.rotationYaw;
        dst.prevRotationPitch = src.rotationPitch;
        dst.prevPosX = src.posX;
        dst.prevPosY = src.posY;
        dst.prevPosZ = src.posZ;
        dst.lastTickPosX = src.posX;
        dst.lastTickPosY = src.posY;
        dst.lastTickPosZ = src.posZ;
    }

    public void deactivate() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!active) return;

        // Save current camera control state into the active viewport so it survives the toggle.
        ViewportRegistry.INSTANCE.saveActive();

        if (savedViewEntity != null) mc.renderViewEntity = savedViewEntity;
        savedViewEntity = null;
        cameraEntity = null;
        // Do NOT clear ViewportRegistry — viewports persist across toggles.
        // ViewportRegistry.INSTANCE.clear() is called on world disconnect (DimensiumMode.fullReset).
        resetMouseDragState();
        orbiting = false;
        active = false;
    }

    /** Zoom along the view direction, or towards the focused pivot or cursor in orbit mode. */
    public void zoom(float amount) {
        if (cameraEntity == null) return;
        FreecamEntity cam = cameraEntity;
        if (focusedPivot || DimensiumConfig.blenderNavigation) {
            Vec3DDouble origin = Vec3DDouble.from(cam.posX, cam.posY, cam.posZ);
            Vec3DDouble ray = focusedPivot ? pivot.minus(origin).normalize() : CameraTarget.direction(cam);
            double distance = focusedPivot ? pivot.minus(origin).length() : 0;
            if (!focusedPivot) {
                MovingObjectPosition hit = CameraTarget.raycast(cam, ray);
                if (hit != null)
                    distance = Vec3DDouble.fromVec3(hit.hitVec).minus(origin).length();
            }
            double step = amount * Math.max(0.25, distance > 0 ? distance / 10.0 : 1);
            if (distance > 0 && step > 0) step = Math.min(step, Math.max(0, distance - 0.35));
            Vec3DDouble pos = origin.plus(ray.times(step));
            cam.setPosition(pos.x(), pos.y(), pos.z());
            if (focusedPivot) orbitDist = distance - step;
            copyPosition(cam, cam);
            return;
        }
        double yaw = Math.toRadians(cam.rotationYaw);
        double pitch = Math.toRadians(cam.rotationPitch);
        cam.posX += -Math.sin(yaw) * Math.cos(pitch) * amount;
        cam.posY += -Math.sin(pitch) * amount;
        cam.posZ += Math.cos(yaw) * Math.cos(pitch) * amount;
    }

    public boolean isMoving() {
        return middleHeld || orbiting || lmbDragging || rmbDragging || cameraLmbDragActive || cameraRmbDragActive;
    }
}

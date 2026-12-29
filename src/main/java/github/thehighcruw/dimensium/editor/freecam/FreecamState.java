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
import net.minecraft.entity.player.EntityPlayer;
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
    public boolean focusedPivot, selectionFocus;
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

    private EntityPlayer body;
    private boolean enabledFlight;
    private boolean followed;
    private Vec3DDouble startPos;
    private float startYaw, startPitch;

    public void updateBody() {
        updateBody(false);
    }

    public void updateBody(boolean exiting) {
        var mc = Minecraft.getMinecraft();
        if (!active
                || body == null
                || body != mc.thePlayer
                || !body.isEntityAlive()
                || !body.capabilities.isCreativeMode
                || !body.capabilities.allowFlying
                || body.isRiding()) return;
        if (!body.capabilities.isFlying) {
            body.capabilities.isFlying = true;
            enabledFlight = true;
            body.sendPlayerAbilities();
        }
        body.motionX = body.motionY = body.motionZ = 0;
        body.fallDistance = 0;
        if ((!exiting && !DimensiumConfig.followCamera)
                || cameraEntity == null
                || mc.theWorld == null
                || body.worldObj != mc.theWorld
                || cameraEntity.worldObj != mc.theWorld) return;
        // Approach large orbit jumps gradually through ordinary player movement.
        if (exiting && !DimensiumConfig.exitAtCamera) {
            if (followed) body.setPositionAndRotation(startPos.x(), startPos.y(), startPos.z(), startYaw, startPitch);
            return;
        }
        var cam = cameraEntity;
        double dx = cam.posX - body.posX,
                dy = Math.max(1, Math.min(mc.theWorld.getHeight() - 1, cam.posY - body.getEyeHeight())) - body.posY,
                dz = cam.posZ - body.posZ;
        if (exiting) {
            if (Math.abs(cam.posX) < 29999984
                    && Math.abs(cam.posZ) < 29999984
                    && Double.isFinite(dy)
                    && Float.isFinite(cam.rotationYaw)
                    && Float.isFinite(cam.rotationPitch)) {
                body.setPositionAndRotation(cam.posX, body.posY + dy, cam.posZ, cam.rotationYaw, cam.rotationPitch);
            }
            return;
        }
        double factor = 6 / Math.max(6, Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (Double.isFinite(factor) && factor > 0) {
            followed = true;
            body.setPosition(body.posX + dx * factor, body.posY + dy * factor, body.posZ + dz * factor);
        }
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
        body = mc.thePlayer;
        followed = false;
        startPos = Vec3DDouble.from(body.posX, body.posY, body.posZ);
        startYaw = body.rotationYaw;
        startPitch = body.rotationPitch;
        enabledFlight = false;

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
        if (enabledFlight && body != null && body == mc.thePlayer && body.capabilities.allowFlying) {
            body.capabilities.isFlying = false;
            body.sendPlayerAbilities();
        }
        body = null;
        enabledFlight = false;
        ViewportRegistry.INSTANCE.saveActive();

        if (savedViewEntity != null) mc.renderViewEntity = savedViewEntity;
        savedViewEntity = null;
        cameraEntity = null;
        // Do NOT clear ViewportRegistry — viewports persist across toggles.
        // ViewportRegistry.INSTANCE.clear() is called on world disconnect (DimensiumMode.fullReset).
        resetMouseDragState();
        orbiting = false;
        if (fixedProjection) orthographic = false;
        fixedProjection = false;
        active = false;
    }

    /** Zoom along the view direction, or towards the focused pivot or cursor in orbit mode. */
    public boolean orthographic;

    public boolean fixedProjection;

    public float halfHeight = 16;

    public void zoom(float amount) {
        if (fixedProjection && amount != 0) {
            fixedProjection = false;
            orthographic = false;
            return;
        }
        if (orthographic) {
            halfHeight = Math.max(1, Math.min(256, halfHeight * (float) Math.exp(-amount * .12)));
            return;
        }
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

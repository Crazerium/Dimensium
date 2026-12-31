/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamEntity;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.DetachedWindow;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Second perspective on the loaded client world, without a second player, world tick or chunk request. */
public final class WorldViewScreen extends GuiScreen {

    private FreecamEntity camera;
    private int lastX, lastY;
    private long lastFrame;
    private float speed = 10;
    private boolean failed, help = true;

    @Override
    public String toString() {
        return "Dimensium - " + I18n.format("dimensium.window.world");
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private void home() {
        var view = mc.renderViewEntity;
        if (view == null) return;
        if (camera == null) camera = new FreecamEntity(mc.theWorld);
        camera.setPosition(view.posX, view.posY, view.posZ);
        camera.rotationYaw = view.rotationYaw;
        camera.rotationPitch = view.rotationPitch;
        FreecamState.copyPosition(camera, camera);
        lastFrame = System.nanoTime();
    }

    static double[] motion(float yaw, float pitch, double f, double s, double v, double step) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        double x = -Math.sin(a) * Math.cos(b) * f - Math.cos(a) * s;
        double y = v - Math.sin(b) * f;
        double z = Math.cos(a) * Math.cos(b) * f - Math.sin(a) * s;
        double scale = step / Math.max(1, Math.sqrt(x * x + y * y + z * z));
        return new double[] {x * scale, y * scale, z * scale};
    }

    private static int axis(int positive, int negative) {
        return (Keyboard.isKeyDown(positive) ? 1 : 0) - (Keyboard.isKeyDown(negative) ? 1 : 0);
    }

    @Override
    public void drawScreen(int x, int y, float partial) {
        if (mc.theWorld == null
                || mc.thePlayer == null
                || mc.renderViewEntity == null
                || !DimensiumEditorMode.INSTANCE.isActive()
                || camera != null && camera.worldObj != mc.theWorld) {
            DetachedWindow.WORLD.requestClose();
            return;
        }
        if (width < 1 || height < 1 || WorldViewPass.active()) return;
        if (!DetachedWindow.WORLD.active()) {
            // Offscreen can move a screen back to the game with F7. Do not clear the main target.
            if (mc.currentScreen == this) mc.displayGuiScreen(null);
            return;
        }
        if (!failed) {
            try {
                if (camera == null) home();
                long now = System.nanoTime();
                double dt = Math.min(.05, (now - lastFrame) * 1e-9);
                lastFrame = now;
                if (DetachedWindow.WORLD.focused()) {
                    var d = motion(
                            camera.rotationYaw,
                            camera.rotationPitch,
                            axis(Keyboard.KEY_W, Keyboard.KEY_S),
                            axis(Keyboard.KEY_D, Keyboard.KEY_A),
                            axis(Keyboard.KEY_SPACE, Keyboard.KEY_C),
                            speed * dt * (isCtrlKeyDown() ? 4 : 1));
                    camera.setPosition(camera.posX + d[0], camera.posY + d[1], camera.posZ + d[2]);
                    FreecamState.copyPosition(camera, camera);
                }
                WorldViewPass.render(mc, camera, partial);
            } catch (RuntimeException | LinkageError invalid) {
                failed = true;
                Dimensium.logger.warn("Secondary world render stopped. The primary view remains active.", invalid);
            }
        }
        if (failed || help) {
            drawRect(0, 0, width, 15, 0xa0000000);
            drawString(
                    fontRendererObj,
                    I18n.format(failed ? "dimensium.window.worldFailed" : "dimensium.window.worldHelp"),
                    4,
                    4,
                    0xffffff);
        }
    }

    @Override
    protected void keyTyped(char ch, int key) {
        if (key == Keyboard.KEY_ESCAPE) DetachedWindow.WORLD.requestClose();
        if (key == Keyboard.KEY_HOME) {
            failed = false;
            home();
        }
        if (key == Keyboard.KEY_H) help = !help;
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        lastX = x;
        lastY = y;
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long held) {
        if (camera != null && (button == 0 || button == 1 || button == 2)) {
            camera.rotationYaw += (x - lastX) * .45f;
            camera.rotationPitch = Math.max(-90, Math.min(90, camera.rotationPitch + (y - lastY) * .45f));
        }
        lastX = x;
        lastY = y;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) speed = Math.max(.25f, Math.min(128, speed * (wheel > 0 ? 1.25f : .8f)));
    }

    @Override
    public void onGuiClosed() {
        camera = null;
    }
}

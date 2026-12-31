/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.nio.IntBuffer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/** Perspective camera in recording space. No player or global render-view changes. */
final class ReelCamera {

    private long time;
    double x, y, z;
    boolean active;

    void home(ReelSession session, float yaw, float pitch) {
        double radius = Math.sqrt(session.width() * session.width()
                + session.height() * session.height()
                + session.depth() * session.depth());
        x = y = z = 0;
        move(yaw, pitch, 0, 0, -radius * 1.2);
        time = System.nanoTime();
    }

    void move(float yaw, float pitch, double right, double up, double forward) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        x += Math.cos(a) * right + Math.sin(a) * Math.cos(b) * forward;
        y += up - Math.sin(b) * forward;
        z += Math.sin(a) * right - Math.cos(a) * Math.cos(b) * forward;
    }

    private static int held(int key) {
        return Keyboard.isKeyDown(key) ? 1 : 0;
    }

    void view(IntBuffer viewport, int h, float yaw, float pitch, boolean input, boolean fast) {
        long now = System.nanoTime();
        double step = Math.min(.05, (now - time) * 1e-9) * (fast ? 24 : 6);
        time = now;
        if (input)
            move(
                    yaw,
                    pitch,
                    (held(Keyboard.KEY_D) - held(Keyboard.KEY_A)) * step,
                    (held(Keyboard.KEY_SPACE) - held(Keyboard.KEY_C)) * step,
                    (held(Keyboard.KEY_W) - held(Keyboard.KEY_S)) * step);
        GL11.glViewport(viewport.get(0), viewport.get(1) + viewport.get(3) - h, viewport.get(2), h);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        double half = .03 * viewport.get(2) / h;
        GL11.glFrustum(-half, half, -.03, .03, .05, 4096);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glRotatef(pitch, 1, 0, 0);
        GL11.glRotatef(yaw, 0, 1, 0);
        GL11.glTranslated(-x, -y, -z);
    }
}

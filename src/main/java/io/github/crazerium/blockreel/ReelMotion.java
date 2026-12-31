/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/** One transient gesture, shared by the editor panel and the standalone timeline. */
public final class ReelMotion {

    private ReelSession target;
    private int mode, axis;
    private float start;
    private float[] before, preview;
    private int tick, part;
    private ReelFiles original;
    private ReelTiming timing;
    private float stripX;

    public boolean timing() {
        return timing != null;
    }

    public int boundary(ReelSession session, int i) {
        return timing != null && target == session && original == session.model() ? timing.ticks[i] : session.start(i);
    }

    public boolean timeKey(ReelSession session, int key, int mark, float x, float left, float width) {
        if (active() || (key != Keyboard.KEY_G && key != Keyboard.KEY_S)) return false;
        int frame = session.index();
        if (mark < 0 || mark >= session.size() || session.playing()) mark = frame;
        start(session, 0, x);
        int[] boundaries = new int[session.size() + 1];
        for (int i = 0; i < boundaries.length; i++) boundaries[i] = session.start(i);
        stripX = left;
        timing = new ReelTiming(
                boundaries, Math.min(mark, frame), Math.max(mark, frame), tick, key == Keyboard.KEY_S, x - left, width);
        return true;
    }

    public boolean active() {
        return target != null;
    }

    public void cancel() {
        target = null;
        original = null;
        timing = null;
        before = preview = null;
    }

    public void start(ReelSession session, int operation, float x) {
        if (session == null || session.size() == 0 || operation < 0 || operation > 2) return;
        timing = null;
        target = session;
        original = session.model();
        tick = session.tick();
        part = session.activePart();
        session.seek(tick);
        start = x;
        before = session.pose();
        preview = before.clone();
        mode = operation;
        axis = mode == 0 ? 0 : mode == 1 ? 1 : -1;
    }

    public void update(float x) {
        if (target == null) return;
        if (target.activePart() != part || target.model() != original || target.tick() != tick || target.playing()) {
            cancel();
            return;
        }
        if (timing != null) {
            timing.update(x - stripX);
            return;
        }
        float drag = x - start;
        for (int i = 0; i < 3; i++) {
            int k = mode * 3 + i;
            float old = before[k];
            if (axis != -1 && i != axis) preview[k] = old;
            else
                preview[k] = switch (mode) {
                    case 0 -> Math.max(-256, Math.min(256, old + drag / 16));
                    case 1 -> Math.max(-3600, Math.min(3600, old + drag));
                    default -> Math.max(.01f, Math.min(32, old * (float) Math.pow(2, drag / 80)));
                };
        }
    }

    public void accept() throws IOException {
        if (target == null) return;
        try {
            if (target.activePart() == part
                    && target.model() == original
                    && target.tick() == tick
                    && !target.playing()) {
                if (timing != null) target.retime(timing);
                else target.transform(preview);
            }
        } finally {
            cancel();
        }
    }

    public boolean key(ReelSession session, int key, float x) throws IOException {
        if (active()) {
            if (key == Keyboard.KEY_ESCAPE) cancel();
            else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
                update(x);
                accept();
            } else if (key == Keyboard.KEY_X || key == Keyboard.KEY_Y || key == Keyboard.KEY_Z) {
                axis = key == Keyboard.KEY_X ? 0 : key == Keyboard.KEY_Y ? 1 : 2;
                update(x);
            }
            return true;
        }
        if (key != Keyboard.KEY_G && key != Keyboard.KEY_R && key != Keyboard.KEY_S) return false;
        start(session, key == Keyboard.KEY_G ? 0 : key == Keyboard.KEY_R ? 1 : 2, x);
        return true;
    }

    public String label() {
        if (timing != null) return timing.scale ? "S  |  Enter / Esc" : "G  |  Enter / Esc";
        return !active()
                ? ""
                : ("GRS".charAt(mode) + " "
                        + (axis < 0 ? "XYZ" : "XYZ".substring(axis, axis + 1))
                        + "  "
                        + String.format(
                                java.util.Locale.ROOT,
                                "%.2f   %.2f   %.2f",
                                preview[mode * 3],
                                preview[mode * 3 + 1],
                                preview[mode * 3 + 2]));
    }

    public float[] value(ReelSession session) {
        return target == session ? preview : session.pose();
    }

    public float[] value(ReelSession session, int id) {
        return target == session && timing == null && part == id ? preview : session.sample(id);
    }

    public static void applyAround(float[] pose, double x, double y, double z) {
        if (pose == null) return;
        GL11.glTranslated(x, y, z);
        apply(pose);
        GL11.glTranslated(-x, -y, -z);
    }

    public static void apply(float[] p) {
        if (p == null) return;
        GL11.glTranslatef(p[0], p[1], p[2]);
        GL11.glRotatef(p[5], 0, 0, 1);
        GL11.glRotatef(p[4], 0, 1, 0);
        GL11.glRotatef(p[3], 1, 0, 0);
        GL11.glScalef(p[6], p[7], p[8]);
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import github.thehighcruw.dimensium.Dimensium;
import java.lang.reflect.Method;
import org.lwjgl.opengl.GL11;

/**
 * Track only pushes performed inside Dimensium's own render events. Angelica owns its JOML stack
 * separately from the native GL stack. An external GUI may have pushed its own matrices on entry.
 */
public final class EditorMatrices {

    private static Method getter, depth;
    private static boolean reported;

    static {
        try {
            Class<?> api = Class.forName(
                    "com.gtnewhorizons.angelica.glsm.GLSMMatrices", false, EditorMatrices.class.getClassLoader());
            getter = api.getMethod("getModelViewMatrix");
            depth = api.getMethod("getMatrixStackDepth", getter.getReturnType());
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Vanilla and older releases don't expose a JOML stack.
            depth = null;
        }
    }

    private EditorMatrices() {}

    public static int mark() {
        if (depth == null) return -1;
        try {
            return (Integer) depth.invoke(null, getter.invoke(null));
        } catch (ReflectiveOperationException | LinkageError error) {
            depth = null;
            return -1;
        }
    }

    public static void restore(int mark, String pass) {
        if (mark < 0) return;
        int now = mark();
        if (now <= mark) return;
        if (!reported) {
            reported = true;
            Dimensium.logger.warn(
                    "Unbalanced Angelica model-view stack during {} ({} to {}). Restoring editor scope.",
                    pass,
                    mark,
                    now);
        }
        int mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        try {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            for (int i = now; i > mark; i--) {
                GL11.glPopMatrix();
                if (mark() != i - 1) break;
            }
        } finally {
            GL11.glMatrixMode(mode);
        }
    }
}

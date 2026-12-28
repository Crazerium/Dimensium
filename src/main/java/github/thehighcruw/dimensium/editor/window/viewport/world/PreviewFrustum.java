/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Clip section bounds in the same local coordinates used by the ghost tessellator. */
final class PreviewFrustum {

    private final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer model = BufferUtils.createFloatBuffer(16);
    private final float[] clip = new float[16];

    void capture() {
        projection.clear();
        model.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model);
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < 4; col++) {
                float value = 0;
                for (int k = 0; k < 4; k++) value += projection.get(row + 4 * k) * model.get(4 * col + k);
                clip[row * 4 + col] = value;
            }
    }

    float depth(int x, int y, int z) {
        return clip[12] * (x + 8) + clip[13] * (y + 8) + clip[14] * (z + 8) + clip[15];
    }

    boolean distant(float depth, int height) {
        return projection.get(15) == 0 && depth > 64 && Math.abs(projection.get(5)) * height < depth * 3;
    }

    boolean visible(int x, int y, int z) {
        // Include a small border for connected models that extend outside a cell.
        return visible(clip, x + 8, y + 8, z + 8, 9);
    }

    static boolean visible(float[] m, float x, float y, float z, float radius) {
        for (int i = 0; i < 12; i += 4) {
            for (int sign = -1; sign <= 1; sign += 2) {
                float a = m[12] + sign * m[i], b = m[13] + sign * m[i + 1], c = m[14] + sign * m[i + 2];
                float d = m[15] + sign * m[i + 3];
                if (a * x + b * y + c * z + d + radius * (Math.abs(a) + Math.abs(b) + Math.abs(c)) < 0) return false;
            }
        }
        return true;
    }
}

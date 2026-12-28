/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;

/** Draw a bounded proxy per occupied four-block region, keeping real bounds on thin walls. */
final class PreviewLod {

    private int id;
    private java.util.List<PlacementPreview.Section> displayed = java.util.Collections.emptyList();

    void clear() {
        if (id != 0) GL11.glDeleteLists(id, 1);
        id = 0;
        displayed = java.util.Collections.emptyList();
    }

    static int[] boxes(PlacementPreview.Section section) {
        int[] lo = new int[64 * 3], hi = new int[64 * 3];
        java.util.Arrays.fill(lo, Integer.MAX_VALUE);
        java.util.Arrays.fill(hi, Integer.MIN_VALUE);
        for (var p : section.positions) {
            int i = 3 * ((p.x() & 12) * 4 + (p.y() & 12) + ((p.z() & 12) >> 2));
            lo[i] = Math.min(lo[i], p.x());
            lo[i + 1] = Math.min(lo[i + 1], p.y());
            lo[i + 2] = Math.min(lo[i + 2], p.z());
            hi[i] = Math.max(hi[i], p.x() + 1);
            hi[i + 1] = Math.max(hi[i + 1], p.y() + 1);
            hi[i + 2] = Math.max(hi[i + 2], p.z() + 1);
        }
        int[] out = new int[64 * 6];
        int n = 0;
        for (int i = 0; i < lo.length; i += 3)
            if (lo[i] != Integer.MAX_VALUE) {
                System.arraycopy(lo, i, out, n, 3);
                System.arraycopy(hi, i, out, n + 3, 3);
                n += 6;
            }
        return java.util.Arrays.copyOf(out, n);
    }

    void draw(java.util.List<PlacementPreview.Section> far) {
        if (far.isEmpty()) {
            if (id != 0) clear();
            return;
        }
        if (id != 0 && displayed.equals(far)) {
            GL11.glCallList(id);
            return;
        }
        clear();
        id = GL11.glGenLists(1);
        if (id != 0) GL11.glNewList(id, GL11.GL_COMPILE_AND_EXECUTE);
        var t = Tessellator.instance;
        boolean ok = false;
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(.52f, .69f, .81f, .8f);
            t.startDrawingQuads();
            int batched = 0;
            for (var section : far) {
                if (section.coarse == null) section.coarse = boxes(section);
                var b = section.coarse;
                for (int i = 0; i < b.length; i += 6) {
                    t.setTranslation(b[i], b[i + 1], b[i + 2]);
                    GhostRenderer.addBoxFaces(t, b[i + 3] - b[i], b[i + 4] - b[i + 1], b[i + 5] - b[i + 2]);
                    if (++batched % 512 == 0) {
                        t.draw();
                        t.startDrawingQuads();
                    }
                }
            }
            t.draw();
            displayed = far;
            ok = true;
        } finally {
            t.setTranslation(0, 0, 0);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            if (id != 0) GL11.glEndList();
            if (!ok) clear();
        }
    }
}

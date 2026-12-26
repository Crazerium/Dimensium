/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.block.Block;
import org.lwjgl.opengl.GL11;

/**
 * Cache one stable, unmasked clipboard preview. Its proposal is replaced on each transform.
 * Only plain cubes and generated RGB cubes have bounded geometry and no live tile dependencies.
 */
final class PlacementPreview {

    private ChangeProposal current;
    private int list;
    private boolean eligible;

    void retain(ChangeProposal preview) {
        if (current == null || current == preview) return;
        if (list != 0) GL11.glDeleteLists(list, 1);
        list = 0;
        current = null;
        eligible = false;
    }

    static boolean cacheable(ChangeProposal proposal) {
        if (proposal.proposed.size() > 131072) return false;
        for (var data : proposal.proposed.values()) {
            if (data[0] == 0) return false;
            if (data.length == 4 && data[3] == TileMaterial.RGB) continue;
            if (data.length != 2) return false;
            Block block = Block.getBlockById(data[0]);
            if (block == null || block.getRenderType() != 0 || !block.isOpaqueCube() || block.hasTileEntity(data[1]))
                return false;
        }
        return true;
    }

    boolean draw(ChangeProposal preview, Runnable render) {
        if (current != preview) {
            retain(preview);
            current = preview;
            eligible = cacheable(preview);
            // Avoid rebuilding a display list on every mouse move.
            return false;
        }
        if (!eligible) return false;
        if (list == 0) {
            list = GL11.glGenLists(1);
            if (list == 0) {
                eligible = false;
                return false;
            }
            boolean complete = false;
            GL11.glNewList(list, GL11.GL_COMPILE);
            try {
                render.run();
                complete = true;
            } finally {
                GL11.glEndList();
                if (!complete) retain(null);
            }
        }
        GL11.glCallList(list);
        return true;
    }
}

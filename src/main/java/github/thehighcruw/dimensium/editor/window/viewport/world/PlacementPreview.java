/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import org.lwjgl.opengl.GL11;

/**
 * Cache one stable, unmasked clipboard preview. Its proposal is replaced on each transform.
 * Cull interior cells only for solid cubes. Keep all positions for a mixed, bounded preview.
 */
final class PlacementPreview {

    private ChangeProposal current;
    private int list;
    private boolean eligible;
    private long revision;

    void retain(ChangeProposal preview) {
        if (current == null || current == preview) return;
        if (list != 0) GL11.glDeleteLists(list, 1);
        list = 0;
        current = null;
        eligible = false;
    }

    private static final int MAX_SURFACE = 131072;

    static boolean cacheable(ChangeProposal proposal) {
        return geometry(proposal, Vec3DInt.ZERO) != null;
    }

    static List<Vec3DInt> geometry(ChangeProposal proposal, Vec3DInt origin) {
        if (solid(proposal)) return surface(proposal, origin);
        if (proposal.proposed.size() > MAX_SURFACE) return null;
        var positions = new ArrayList<Vec3DInt>(proposal.proposed.size());
        for (var entry : proposal.proposed.entrySet()) {
            if (entry.getValue()[0] == 0) return null;
            positions.add(ChangeProposal.unpackKey(entry.getKey()).minus(origin));
        }
        return positions;
    }

    private static boolean solid(ChangeProposal proposal) {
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

    // Only called after checking that every occupied cell is an opaque full cube.
    static List<Vec3DInt> surface(ChangeProposal proposal, Vec3DInt origin) {
        var blocks = proposal.proposed;
        var positions = new ArrayList<Vec3DInt>(Math.min(MAX_SURFACE, blocks.size()));
        for (long key : blocks.keySet()) {
            int y = ChangeProposal.unpackY(key);
            if (y != 0
                    && y != 255
                    && blocks.containsKey(key + (1L << 34))
                    && blocks.containsKey(key - (1L << 34))
                    && blocks.containsKey(key + 1)
                    && blocks.containsKey(key - 1)
                    && blocks.containsKey(key + (1L << 26))
                    && blocks.containsKey(key - (1L << 26))) continue;
            if (positions.size() == MAX_SURFACE) return null;
            positions.add(ChangeProposal.unpackKey(key).minus(origin));
        }
        return positions;
    }

    boolean draw(ChangeProposal preview, Vec3DInt origin, java.util.function.Consumer<List<Vec3DInt>> render) {
        long version = TileVisuals.INSTANCE.revision();
        if (current != preview || revision != version) {
            retain(null);
            current = preview;
            revision = version;
            eligible = true;
        }
        if (!eligible) return false;
        if (list == 0) {
            var positions = geometry(preview, origin);
            if (positions == null) {
                eligible = false;
                return false;
            }
            list = GL11.glGenLists(1);
            if (list == 0) {
                eligible = false;
                return false;
            }
            boolean complete = false;
            GL11.glNewList(list, GL11.GL_COMPILE);
            try {
                render.accept(positions);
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

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.tool;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.network.PacketTileCapture;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;

/** A single brush, extrusion or fill samples each tile once. Preview never sends a capture request. */
public final class TileSources {

    private final Map<Vec3DInt, Integer> handles = new HashMap<>();
    private final PacketTileCapture captures = new PacketTileCapture();

    public int[] material(World world, Vec3DInt source, Block block, int meta) {
        int id = Block.getIdFromBlock(block);
        if (!block.hasTileEntity(meta)) return new int[] {id, meta};
        Integer handle = handles.get(source);
        if (handle == null) {
            var tile = world.getTileEntity(source.x(), source.y(), source.z());
            if (tile == null
                    || !TileSnapshots.supported(tile) && !DimensiumConfig.trustedTileNbt
                    || captures.size() >= TileArchive.MAX_TILES) return null;
            handle = captures.add(source);
            TileVisuals.INSTANCE.capture(handle, tile);
            handles.put(source, handle);
        }
        return new int[] {id, meta, handle};
    }

    public int[] operation(World world, Vec3DInt source, Vec3DInt target, Block block, int meta, int group) {
        var data = material(world, source, block, meta);
        if (data == null) return null;
        if (group > 0 && data.length == 3)
            return new int[] {target.x(), target.y(), target.z(), data[0], meta, data[2], 0, group};
        return TileMaterial.operation(target, data);
    }

    public void request() {
        if (captures.size() > 0) captures.send(false);
    }
}

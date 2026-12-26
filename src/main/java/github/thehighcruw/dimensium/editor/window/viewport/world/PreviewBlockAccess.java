/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;

/** Detached render data. Shape tiles are never attached to the live world. */
@SideOnly(Side.CLIENT)
public abstract class PreviewBlockAccess implements IBlockAccess {

    private final Map<Vec3DInt, TileEntity> shapes = new HashMap<>();

    abstract TileVisuals.Visual visual(int x, int y, int z);

    @Override
    public final TileEntity getTileEntity(int x, int y, int z) {
        Block block = getBlock(x, y, z);
        if (!"gcewing.architecture.common.block.BlockShape"
                .equals(block.getClass().getName())) return null;
        return shapes.computeIfAbsent(Vec3DInt.from(x, y, z), pos -> {
            var data = visual(x, y, z);
            if (data == null
                    || data.shape() == null
                    || !data.block().equals(Block.blockRegistry.getNameForObject(block))) return null;
            try {
                TileEntity tile = block.createTileEntity(null, getBlockMetadata(x, y, z));
                if (tile == null
                        || !"gcewing.architecture.common.tile.TileShape"
                                .equals(tile.getClass().getName())) return null;
                var tag = (NBTTagCompound) data.shape().copy();
                tag.setInteger("x", x);
                tag.setInteger("y", y);
                tag.setInteger("z", z);
                tile.readFromNBT(tag);
                return tile;
            } catch (RuntimeException ignored) {
                return null;
            }
        });
    }

    public final void render(RenderBlocks renderer, Block block, Vec3DInt pos) {
        int x = pos.x(), y = pos.y(), z = pos.z();
        var data = visual(x, y, z);
        if (data == null || !data.block().equals(Block.blockRegistry.getNameForObject(block))) {
            renderer.renderBlockByRenderType(block, x, y, z);
            return;
        }
        if (data.shape() != null) {
            if (getTileEntity(x, y, z) != null && renderer.renderBlockByRenderType(block, x, y, z)) return;
            var shape = data.shape();
            draw(
                    renderer,
                    x,
                    y,
                    z,
                    new TileVisuals.Box(
                            0, 0, 0, 16, 16, 16, shape.getString("BaseName"), shape.getInteger("BaseData"), -1));
        } else for (var box : data.parts()) draw(renderer, x, y, z, box);
        renderer.setRenderBounds(0, 0, 0, 1, 1, 1);
    }

    boolean hiddenFace(int x, int y, int z, int side) {
        return false;
    }

    private void draw(RenderBlocks rb, int x, int y, int z, TileVisuals.Box box) {
        Block material = Block.getBlockFromName(box.material());
        if (material == null || material == Blocks.air) material = Blocks.stone;
        rb.setRenderBounds(
                box.x() / 16d, box.y() / 16d, box.z() / 16d, box.maxX() / 16d, box.maxY() / 16d, box.maxZ() / 16d);
        int color = box.rgb() < 0 ? material.getRenderColor(box.meta()) : box.rgb();
        var t = Tessellator.instance;
        t.setBrightness(0xf000f0);
        box.prepare();
        if (box.mesh() != null && !box.mesh().triangles().isEmpty()) {
            for (var face : box.mesh().triangles()) {
                int side = face.side();
                var icon = material.getIcon(side, box.meta());
                if (icon == null) icon = Blocks.stone.getIcon(side, 0);
                float shade = (side == 0 ? .5f : side == 1 ? 1f : side < 4 ? .8f : .6f) / 255;
                t.setColorOpaque_F(((color >> 16) & 255) * shade, ((color >> 8) & 255) * shade, (color & 255) * shade);
                // The caller owns a GL_QUADS batch. Repeat the last vertex of each triangle.
                for (int i = 0; i < 4; i++) {
                    var p = face.vertex(i);
                    t.addVertexWithUV(
                            x + p.x(),
                            y + p.y(),
                            z + p.z(),
                            icon.getInterpolatedU(16 * Math.max(0, Math.min(1, p.u(side)))),
                            icon.getInterpolatedV(16 * Math.max(0, Math.min(1, p.v(side)))));
                }
            }
            return;
        }
        for (int side = 0; side < 6; side++) {
            if (hiddenFace(x, y, z, side)) continue;
            float shade = (side == 0 ? .5f : side == 1 ? 1f : side < 4 ? .8f : .6f) / 255;
            t.setColorOpaque_F(((color >> 16) & 255) * shade, ((color >> 8) & 255) * shade, (color & 255) * shade);
            var icon = material.getIcon(side, box.meta());
            if (icon == null) continue;
            switch (side) {
                case 0 -> rb.renderFaceYNeg(material, x, y, z, icon);
                case 1 -> rb.renderFaceYPos(material, x, y, z, icon);
                case 2 -> rb.renderFaceZNeg(material, x, y, z, icon);
                case 3 -> rb.renderFaceZPos(material, x, y, z, icon);
                case 4 -> rb.renderFaceXNeg(material, x, y, z, icon);
                default -> rb.renderFaceXPos(material, x, y, z, icon);
            }
        }
    }
}

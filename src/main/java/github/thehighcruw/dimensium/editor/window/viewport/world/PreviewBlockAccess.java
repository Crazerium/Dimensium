/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.ArcLampPreview;
import github.thehighcruw.dimensium.editor.history.MicroMaterialIcons;
import github.thehighcruw.dimensium.editor.history.PartAccess;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

/** Detached render data. Shape tiles are never attached to the live world. */
@SideOnly(Side.CLIENT)
public abstract class PreviewBlockAccess implements IBlockAccess {

    abstract TileVisuals.Visual visual(int x, int y, int z);

    @Override
    public final TileEntity getTileEntity(int x, int y, int z) {
        // A detached TileShape has no World. ArchitectureCraft dereferences it even for bounds.
        return null;
    }

    public final void render(RenderBlocks renderer, Block block, Vec3DInt pos) {
        int x = pos.x(), y = pos.y(), z = pos.z();
        var data = visual(x, y, z);
        if (data == null || !data.block().equals(Block.blockRegistry.getNameForObject(block))) {
            if (!TileMaterial.shape(block)) renderer.renderBlockByRenderType(block, x, y, z);
            return;
        }
        if (data.lampPose() >= 0 && ArcLampPreview.render(x, y, z, data.lampPose())) return;
        var parts = TileVisuals.INSTANCE.geometry(data);
        try {
            for (int i = 0; i < parts.size(); i++) {
                var box = parts.get(i);
                var wire = box.wire();
                if (wire != null && wire.render(x, y, z)) {
                    for (var cover : wire.covers()) draw(renderer, x, y, z, cover);
                    i += wire.boxes() - 1;
                } else draw(renderer, x, y, z, box);
            }
        } finally {
            renderer.setRenderBounds(0, 0, 0, 1, 1, 1);
        }
    }

    boolean hiddenFace(int x, int y, int z, int side) {
        return false;
    }

    private void draw(RenderBlocks rb, int x, int y, int z, TileVisuals.Box box) {
        Block material = Block.getBlockFromName(box.material());
        var custom = material == null || material == Blocks.air ? MicroMaterialIcons.lookup(box.material()) : null;
        if (material == null || material == Blocks.air) material = Blocks.stone;
        var item = custom != null && custom.icon(0) == null ? custom.itemIcon(false) : null;
        if (item == null) {
            drawPart(rb, x, y, z, box, material, custom, null);
            return;
        }

        // The surrounding ghost batch uses the block atlas. Item-only micro materials
        // need their own draw before we can resume that batch.
        var t = Tessellator.instance;
        var textures = net.minecraft.client.Minecraft.getMinecraft().getTextureManager();
        t.draw();
        try {
            textures.bindTexture(TextureMap.locationItemsTexture);
            t.startDrawingQuads();
            try {
                drawPart(rb, x, y, z, box, material, custom, item);
            } finally {
                t.draw();
            }
        } finally {
            textures.bindTexture(TextureMap.locationBlocksTexture);
            t.startDrawingQuads();
            t.setBrightness(0xf000f0);
        }
    }

    private void drawPart(
            RenderBlocks rb,
            int x,
            int y,
            int z,
            TileVisuals.Box box,
            Block material,
            MicroMaterialIcons custom,
            IIcon item) {
        rb.setRenderBounds(
                box.x() / 16d, box.y() / 16d, box.z() / 16d, box.maxX() / 16d, box.maxY() / 16d, box.maxZ() / 16d);
        var access = new PartAccess(
                this, Vec3DInt.from(x, y, z), material, box.meta(), box, p -> visual(p.x(), p.y(), p.z()));
        int color = box.rgb() < 0 || box.rgb() == 0xffffff ? access.color() : box.rgb();
        var t = Tessellator.instance;
        t.setBrightness(0xf000f0);
        box.prepare();
        if (box.mesh() != null && !box.mesh().triangles().isEmpty()) {
            var sprites = new IIcon[6];
            for (var face : box.mesh().triangles()) {
                int side = face.side();
                var icon = sprites[side];
                if (icon == null) {
                    icon = item != null ? item : custom == null ? null : custom.icon(side);
                    if (icon == null) icon = access.icon(side);
                    if (icon == null) icon = Blocks.stone.getIcon(side, 0);
                    sprites[side] = icon;
                }
                float shade = (side == 0 ? .5f : side == 1 ? 1f : side < 4 ? .8f : .6f) / 255;
                int tint = custom == null ? color : custom.color(side, this, x, y, z);
                t.setColorOpaque_F(((tint >> 16) & 255) * shade, ((tint >> 8) & 255) * shade, (tint & 255) * shade);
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
            int tint = custom == null ? color : custom.color(side, this, x, y, z);
            t.setColorOpaque_F(((tint >> 16) & 255) * shade, ((tint >> 8) & 255) * shade, (tint & 255) * shade);
            var icon = item != null ? item : custom == null ? null : custom.icon(side);
            if (icon == null) icon = access.icon(side);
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

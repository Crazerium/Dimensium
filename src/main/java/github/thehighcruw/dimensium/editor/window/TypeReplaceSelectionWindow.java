/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.block.Block;

@SideOnly(Side.CLIENT)
public class TypeReplaceSelectionWindow extends AbstractReplaceWindow {

    public static final TypeReplaceSelectionWindow INSTANCE = new TypeReplaceSelectionWindow();

    private TypeReplaceSelectionWindow() {}

    @Override
    protected boolean flagDefault() {
        return true;
    }

    @Override
    protected String windowId() {
        return "###type_replace_selection_window";
    }

    @Override
    protected String titleKey() {
        return "dimensium.op.type_replace.title";
    }

    @Override
    protected String prefix() {
        return "trepl";
    }

    @Override
    protected String block1HeaderKey() {
        return "dimensium.op.type_replace.source";
    }

    @Override
    protected String block2HeaderKey() {
        return "dimensium.op.type_replace.target";
    }

    @Override
    protected String checkboxKey() {
        return "dimensium.op.type_replace.preserve";
    }

    @Override
    protected String applyActionKey() {
        return "dimensium.action.op.type_replace";
    }

    @Override
    protected int[] buildBlockOp(Vec3DInt coord, Block worldBlock, int worldMeta, BlockMapping mapping) {
        Block findBlock = Block.getBlockFromItem(mapping.source().getItem());
        if (worldBlock != findBlock) return null;
        Block replaceBlock = Block.getBlockFromItem(mapping.target().getItem());
        if (PaletteTiles.has(mapping.target())
                || TileMaterial.shape(replaceBlock) && mapping.target().hasTagCompound())
            return TileMaterial.palette(coord, mapping.target());
        int outMeta = flag ? worldMeta : mapping.target().getItemDamage();
        return coord.toBlockOp(Block.getIdFromBlock(replaceBlock), outMeta);
    }
}

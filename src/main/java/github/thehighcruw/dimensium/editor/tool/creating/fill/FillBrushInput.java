/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.fill;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.ExtrudeHelper;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.window.PaletteWindow;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class FillBrushInput implements BrushInput {

    public static final FillBrushInput INSTANCE = new FillBrushInput();

    private FillBrushInput() {}

    @Override
    public void onMouseClick(int button, Minecraft mc, MovingObjectPosition mop) {
        if (button == KeyConstants.LMB) {
            GuiDimensiumOverlay.cancelFillPreview();
            return;
        }
        if (button != KeyConstants.RMB) return;

        if (BuilderToolState.INSTANCE.fillPreview != null) {
            sendFillPackets();
            BuilderToolState.INSTANCE.fillPreview = null;
            return;
        }

        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;

        Vec3DInt airPos =
                Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ).plus(ExtrudeHelper.sideToOutwardDir(mop.sideHit));
        if (airPos.y() < 0 || airPos.y() > 255) return;
        if (WorldUtils.getBlock(mc.theWorld, airPos) != Blocks.air) {
            StatusBar.INSTANCE.showMessage("dimensium.fill.no_air");
            return;
        }

        SelectedBlockState selection = SelectedBlockState.INSTANCE;
        if (selection.selectedBlock == null || selection.selectedIsAir) {
            var world = mc.theWorld;
            OverlayRenderer.picker.open(block -> {
                if (block == null
                        || mc.theWorld != world
                        || DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.FILL) return;
                PaletteWindow.INSTANCE.applyPickedBlock(block);
                preview(mc, airPos);
            });
            return;
        }
        preview(mc, airPos);
    }

    private static void preview(Minecraft mc, Vec3DInt airPos) {
        FloodfillToolState ts = FloodfillToolState.INSTANCE;
        boolean goDown = ts.floodfillDir == FloodfillToolState.FloodfillDir.DOWN;
        Set<Long> airBlocks =
                SelectionState.floodFillAir(mc.theWorld, airPos, ts.floodfillLimit, goDown, ts.floodfillCorners);
        if (airBlocks.isEmpty()) {
            StatusBar.INSTANCE.showMessage("dimensium.fill.no_air");
            return;
        }

        ItemStack picked = SelectedBlockState.INSTANCE.selectedBlock;
        if (picked == null) return;
        Block paintBlock = Block.getBlockFromItem(picked.getItem());
        if (paintBlock == null || paintBlock == Blocks.air) return;
        int paintMeta = picked.getItemDamage();
        int paintId = Block.getIdFromBlock(paintBlock);

        ChangeProposal p = ChangeProposal.forPreview();
        for (long key : airBlocks) {
            Vec3DInt bv = SelectionState.unpack(key);
            if (!ChangeProposal.withinSelection(bv)) continue;
            p.proposed.put(ChangeProposal.packKey(bv), new int[] {paintId, paintMeta});
        }
        if (!p.proposed.isEmpty()) BuilderToolState.INSTANCE.fillPreview = p;
    }

    private static void sendFillPackets() {
        ChangeProposal p = BuilderToolState.INSTANCE.fillPreview;
        if (p == null) return;
        BlockSender.sendChunked(p.toOps(), I18n.format("dimensium.action.fill"));
    }
}

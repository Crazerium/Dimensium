/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.InputState;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec2DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import java.util.Set;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

@SideOnly(Side.CLIENT)
public class LassoBrushInput implements BrushInput {

    public static final LassoBrushInput INSTANCE = new LassoBrushInput();

    private LassoBrushInput() {}

    private static BooleanOp operation() {
        if (InputHandler.isCtrlDown()) return BooleanOp.SUBTRACT;
        if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) return BooleanOp.ADD;
        return BooleanOp.REPLACE;
    }

    @Override
    public void onMouseClick(int button, Minecraft mc, net.minecraft.util.MovingObjectPosition hit) {
        var lasso = LassoSelectToolState.INSTANCE;
        if (lasso.convex && button == KeyConstants.LMB) {
            var camera = FreecamState.INSTANCE;
            if (lasso.beginMove((int) camera.cursorX, (int) camera.cursorY)) return;
            lasso.hull.editing = hit != null
                            && hit.typeOfHit == net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK
                    ? lasso.hull.points.indexOf(Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ))
                    : -1;
            return;
        }
        if (button != KeyConstants.RMB) return;
        if (lasso.convex) {
            if (hit != null && hit.typeOfHit == net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK)
                lasso.hull.place(Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ));
            return;
        }
        if (!lasso.polygon) return;
        var fs = FreecamState.INSTANCE;
        lasso.addPoint(fs.cursorX, fs.cursorY);
    }

    public boolean key(int key, boolean confirm) {
        var lasso = LassoSelectToolState.INSTANCE;
        if (!lasso.editing()) return false;
        int mods = InputState.currentMods();
        if (key == Keyboard.KEY_ESCAPE
                || (mods == Dimensium.MOD_CTRL && (key == Keyboard.KEY_X || key == Keyboard.KEY_DELETE))) {
            lasso.cancel();
        } else if ((mods == 0 && (key == Keyboard.KEY_X || key == Keyboard.KEY_DELETE || key == Keyboard.KEY_BACK))
                || (key == Dimensium.actionErase.getKeyCode() && mods == Dimensium.actionEraseMods)) {
            lasso.removePoint();
        } else if (confirm) {
            if (lasso.convex) {
                if (!lasso.hull.ready()) return true;
                Set<Long> selected = new java.util.HashSet<>();
                var world = Minecraft.getMinecraft().theWorld;
                lasso.hull.visit(p -> {
                    var block = world.getBlock(p.x(), p.y(), p.z());
                    if (block != net.minecraft.init.Blocks.air && (lasso.lassoIncludeNonSolid || block.isOpaqueCube()))
                        selected.add(SelectionState.pack(p));
                });
                if (!selected.isEmpty())
                    SelectionState.INSTANCE.applyOp(ToolMaskRegistry.INSTANCE.filterSelection(selected), operation());
                lasso.cancel();
            } else if (lasso.polygonPoints.size() >= (!lasso.polygon || lasso.closed ? 3 : 2)) {
                Set<Long> blocks = LassoComputer.compute(
                        Minecraft.getMinecraft(),
                        lasso.polygonPoints,
                        lasso.lassoDepth,
                        lasso.lassoIncludeNonSolid,
                        RenderUtils.scaledWidth(),
                        RenderUtils.scaledHeight(),
                        !lasso.polygon || lasso.closed);
                SelectionState.INSTANCE.applyOp(ToolMaskRegistry.INSTANCE.filterSelection(blocks), operation());
                lasso.cancel();
            }
        } else return false;
        return true;
    }

    @Override
    public boolean onDragTick(Minecraft mc, int sw, int sh) {
        FreecamState fs = FreecamState.INSTANCE;
        LassoSelectToolState lasso = LassoSelectToolState.INSTANCE;
        if (lasso.convex || lasso.polygon) return true;
        if ((Mouse.isButtonDown(KeyConstants.RMB)
                        || (InputHandler.isCtrlDown() && Mouse.isButtonDown(KeyConstants.LMB)))
                && !fs.isMoving()) {
            lasso.dragging = true;
            float cx = fs.cursorX, cy = fs.cursorY;
            if (lasso.polygonPoints.isEmpty()) {
                lasso.addPoint(cx, cy);
            } else {
                float[] last = lasso.polygonPoints.get(lasso.polygonPoints.size() - 1);
                if (Vec2DFloat.from(cx - last[0], cy - last[1]).lengthSq() >= 4.0f) {
                    lasso.addPoint(cx, cy);
                }
            }
        } else if (lasso.dragging && !lasso.waitForEnter()) {
            lasso.dragging = false;
            if (lasso.polygonPoints.size() >= 3) {
                Set<Long> blocks = LassoComputer.compute(
                        mc,
                        lasso.polygonPoints,
                        lasso.lassoDepth,
                        lasso.lassoIncludeNonSolid,
                        RenderUtils.scaledWidth(),
                        RenderUtils.scaledHeight());
                SelectionState.INSTANCE.applyOp(ToolMaskRegistry.INSTANCE.filterSelection(blocks), operation());
            }
            lasso.cancel();
        }
        return true;
    }
}

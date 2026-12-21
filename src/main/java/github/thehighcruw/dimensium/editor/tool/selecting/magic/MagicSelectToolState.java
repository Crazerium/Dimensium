/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

public class MagicSelectToolState {

    public static final MagicSelectToolState INSTANCE = new MagicSelectToolState();

    public enum MagicCompareType {
        BLOCK_STATE("dimensium.magic_compare.block_state"),
        BLOCK("dimensium.magic_compare.block"),
        SOLID("dimensium.magic_compare.solid"),
        ANY("dimensium.magic_compare.any"),
        COLOR("dimensium.magic_compare.color");

        public final String label;

        MagicCompareType(String label) {
            this.label = label;
        }
    }

    public enum MagicDirection {
        BOTH("dimensium.magic_dir.both"),
        UP_ONLY("dimensium.magic_dir.up_only"),
        DOWN_ONLY("dimensium.magic_dir.down_only");

        public final String label;

        MagicDirection(String label) {
            this.label = label;
        }
    }

    public final float[] color = {.5f, .5f, .5f};
    public final int[] tolerance = {30};
    public boolean picking;
    private int sampled = -1;
    private java.nio.ByteBuffer pixel;

    public void sample(ViewportState view, int width, int height) {
        if (!picking) return;
        sampled = -1;
        var fs = FreecamState.INSTANCE;
        float px = fs.cursorX * RenderUtils.scaleFactor() - view.contentX;
        float py = fs.cursorY * RenderUtils.scaleFactor() - view.contentY;
        if (px < 0 || py < 0 || px >= view.contentW || py >= view.contentH) return;
        if (ViewState.INSTANCE.flipCanvas) px = view.contentW - 1 - px;
        int x = (int) ((width - view.contentW) * .5 + px);
        int y = height - 1 - (int) ((height - view.contentH) * .5 + py);
        if (x < 0 || y < 0 || x >= width || y >= height) return;
        if (pixel == null) pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        sampled = ((pixel.get(0) & 255) << 16) | ((pixel.get(1) & 255) << 8) | (pixel.get(2) & 255);
    }

    public void finish(boolean accept) {
        if (accept && sampled >= 0) {
            for (int i = 0; i < 3; i++) color[i] = (sampled >> (16 - i * 8) & 255) / 255f;
        }
        picking = false;
        sampled = -1;
    }

    public boolean matches(Block block, int meta) {
        int rgb = BlockColorCache.INSTANCE.blockColor(Block.getIdFromBlock(block), meta);
        return inRange(rgb, color, tolerance[0]);
    }

    static boolean inRange(int rgb, float[] color, int tolerance) {
        if (rgb < 0) return false;
        int sum = 0;
        for (int i = 0; i < 3; i++) {
            int d = (rgb >> (16 - i * 8) & 255) - Math.round(color[i] * 255);
            sum += d * d;
        }
        return sum <= 3 * tolerance * tolerance;
    }

    public int magicSelectLimit = 10000;
    public int magicSelectRange = 1;
    public boolean magicSelectSurface = false;
    public boolean magicSelectCorners = false;
    public MagicCompareType magicCompareType = MagicCompareType.BLOCK_STATE;
    public MagicDirection magicDirection = MagicDirection.BOTH;

    public Set<Long> floodFillFrom(World world, MovingObjectPosition mop) {
        if (magicCompareType == MagicCompareType.COLOR) BlockColorCache.INSTANCE.init();
        return SelectionState.floodFill(
                world,
                Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ),
                magicSelectLimit,
                magicSelectRange,
                magicSelectSurface,
                magicSelectCorners,
                magicCompareType,
                magicDirection);
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;

@SideOnly(Side.CLIENT)
public final class LassoComputer {

    private static final double RAY_MAX = 128.0;
    private static final int MIN_WORLD_Y = 0;
    private static final int MAX_WORLD_Y = 255;

    /**
     * Compute the set of blocks inside the screen-space lasso polygon.
     *
     * Projects each candidate block's center into screen space and tests it
     * against the polygon. Count the front block as layer one. Columns follow
     * the viewing direction in voxel space so changing resolution cannot change depth.
     */
    public static Set<Long> compute(
            Minecraft mc, List<float[]> polygon, int lassoDepth, boolean includeNonSolid, int sw, int sh) {
        return compute(mc, polygon, lassoDepth, includeNonSolid, sw, sh, true);
    }

    public static Set<Long> compute(
            Minecraft mc,
            List<float[]> polygon,
            int lassoDepth,
            boolean includeNonSolid,
            int sw,
            int sh,
            boolean closed) {
        Set<Long> result = new HashSet<>();
        if (mc.theWorld == null || mc.renderViewEntity == null || polygon.size() < (closed ? 3 : 2)) return result;

        EntityLivingBase eye = mc.renderViewEntity;
        Vec3DDouble eyePos = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);

        double yaw = Math.toRadians(eye.rotationYaw);
        double pitch = Math.toRadians(eye.rotationPitch);

        Vec3DDouble lookDir =
                Vec3DDouble.from(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        double rightX = Math.cos(yaw);
        double rightZ = Math.sin(yaw);
        Vec3DDouble upDir =
                Vec3DDouble.from(-Math.sin(yaw) * Math.sin(pitch), Math.cos(pitch), Math.cos(yaw) * Math.sin(pitch));

        FreecamState fs = FreecamState.INSTANCE;
        double tanHX = fs.projTanHX;
        double tanHY = fs.projTanHY;
        if (fs.orthographic) {
            tanHX = fs.halfHeight * sw / (double) sh;
            tanHY = fs.halfHeight;
        }

        // Determine viewport content center for the NDC → cursor mapping.
        // Mirrors the inverse of ViewportState.cursorToNdcX/Y, matching how
        // GuiDimensiumOverlay/TickHandler cast rays through the cursor.
        ViewportState vp = ViewportRegistry.INSTANCE.active();
        int sf = RenderUtils.scaleFactor();
        final double ndcCenterX, ndcCenterY;
        if (vp != null && vp.contentW > 1 && vp.contentH > 1) {
            ndcCenterX = (vp.contentX + vp.contentW * 0.5) / sf;
            ndcCenterY = (vp.contentY + vp.contentH * 0.5) / sf;
        } else {
            ndcCenterX = sw * 0.5;
            ndcCenterY = sh * 0.5;
        }

        int minBX = (int) Math.floor(eyePos.x() - RAY_MAX);
        int maxBX = (int) Math.ceil(eyePos.x() + RAY_MAX);
        int minBY = Math.max(MIN_WORLD_Y, (int) Math.floor(eyePos.y() - RAY_MAX));
        int maxBY = Math.min(MAX_WORLD_Y, (int) Math.ceil(eyePos.y() + RAY_MAX));
        int minBZ = (int) Math.floor(eyePos.z() - RAY_MAX);
        int maxBZ = (int) Math.ceil(eyePos.z() + RAY_MAX);

        DepthLimit limit = new DepthLimit(lookDir, lassoDepth);

        for (int bx = minBX; bx <= maxBX; bx++) {
            for (int bz = minBZ; bz <= maxBZ; bz++) {
                for (int by = minBY; by <= maxBY; by++) {
                    Block block = mc.theWorld.getBlock(bx, by, bz);
                    if (block == Blocks.air) continue;
                    if (!includeNonSolid && !block.isOpaqueCube()) continue;

                    Vec3DDouble delta =
                            Vec3DDouble.from(bx + 0.5 - eyePos.x(), by + 0.5 - eyePos.y(), bz + 0.5 - eyePos.z());

                    double fwd = delta.dot(lookDir);
                    if (fwd <= 0.0 || fwd > RAY_MAX) continue;

                    double right = delta.x() * rightX + delta.z() * rightZ;
                    double up = delta.dot(upDir);

                    // Inverse of cursorToNdcX/Y: ndcX = -right/(fwd*tanHX),
                    // cursorX = ndcCenterX - ndcX * sw/2
                    double depthScale = fs.orthographic ? 1 : fwd;
                    double ndcX = right / (depthScale * tanHX);
                    double ndcY = up / (depthScale * tanHY);
                    float sx = (float) (ndcCenterX - ndcX * sw * 0.5);
                    float sy = (float) (ndcCenterY - ndcY * sh * 0.5);

                    int isx = Math.round(sx);
                    int isy = Math.round(sy);
                    if (isx < 0 || isy < 0 || isx >= sw || isy >= sh) continue;

                    if (closed ? !pointInPolygon(sx, sy, polygon) : !nearLine(sx, sy, polygon)) continue;

                    var pos = Vec3DInt.from(bx, by, bz);
                    limit.add(pos);
                    result.add(SelectionState.pack(pos));
                }
            }
        }
        result.removeIf(key -> !limit.includes(SelectionState.unpack(key)));
        return result;
    }

    /** Shear the two transverse axes onto the grid perpendicular to the dominant axis. */
    static final class DepthLimit {

        private final Map<Long, Integer> nearest = new HashMap<>();
        private final int depth;
        private final int axis;
        private final int sign;
        private final double du;
        private final double dv;

        DepthLimit(Vec3DDouble direction, int depth) {
            this.depth = Math.max(1, depth);
            double x = Math.abs(direction.x()), y = Math.abs(direction.y()), z = Math.abs(direction.z());
            axis = x >= y && x >= z ? 0 : y >= z ? 1 : 2;
            double main = axis == 0 ? direction.x() : axis == 1 ? direction.y() : direction.z();
            sign = main < 0 ? -1 : 1;
            du = (axis == 0 ? direction.y() : direction.x()) / main;
            dv = (axis == 2 ? direction.y() : direction.z()) / main;
        }

        private int layer(Vec3DInt p) {
            return axis == 0 ? p.x() : axis == 1 ? p.y() : p.z();
        }

        private long column(Vec3DInt p, int layer) {
            long u = (axis == 0 ? p.y() : p.x()) - Math.round(du * layer);
            long v = (axis == 2 ? p.y() : p.z()) - Math.round(dv * layer);
            return (u << 32) | (v & 0xffffffffL);
        }

        void add(Vec3DInt p) {
            int layer = layer(p);
            nearest.merge(column(p, layer), sign * layer, Math::min);
        }

        boolean includes(Vec3DInt p) {
            int layer = layer(p);
            return sign * layer - nearest.get(column(p, layer)) < depth;
        }
    }

    static boolean nearLine(double x, double y, List<float[]> points) {
        for (int i = 1; i < points.size(); i++) {
            float[] a = points.get(i - 1), b = points.get(i);
            double dx = b[0] - a[0], dy = b[1] - a[1];
            double t =
                    Math.min(1, Math.max(0, ((x - a[0]) * dx + (y - a[1]) * dy) / Math.max(1e-8, dx * dx + dy * dy)));
            double u = x - a[0] - dx * t, v = y - a[1] - dy * t;
            if (u * u + v * v <= 16) return true;
        }
        return false;
    }

    private static boolean pointInPolygon(double px, double py, List<float[]> polygon) {
        int n = polygon.size();
        boolean inside = false;
        int j = n - 1;
        for (int i = 0; i < n; i++) {
            float xi = polygon.get(i)[0], yi = polygon.get(i)[1];
            float xj = polygon.get(j)[0], yj = polygon.get(j)[1];
            if (((yi > py) != (yj > py)) && (px < (double) (xj - xi) * (py - yi) / (yj - yi) + xi)) {
                inside = !inside;
            }
            j = i;
        }
        return inside;
    }

    private LassoComputer() {}
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.history.LittleMesh;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.window.viewport.world.PreviewShapes;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.List;
import net.minecraft.block.Block;

/** Intersect the same boxes and two-sided triangles used by the ghost pass. */
public final class PreviewRay {

    private static final double EPS = 1e-9;

    private PreviewRay() {}

    @Desugar
    public record Hit(Vec3DInt position, TileVisuals.Box part) {}

    static Hit intersect(
            ChangeProposal proposal, int[] data, Vec3DInt pos, Vec3DDouble origin, Vec3DDouble ray, double max) {
        if (data.length < 3) {
            try {
                var parts = PreviewShapes.parts(proposal, Block.getBlockById(data[0]), data[1], pos);
                if (parts != null && closest(parts, origin.minus(pos.toDouble()), ray, max) == null) return null;
            } catch (RuntimeException | LinkageError unsupported) {
                // Third-party bounds can depend on an actual world. Keep the cell selectable.
            }
            return new Hit(pos, null);
        }
        int code = data.length > 3 ? data[3] : 0;
        Block block = Block.getBlockById(data[0]);
        if (block == null) return null;
        var visual = TileMaterial.generated(code)
                ? TileVisuals.material(block, code, data[2], data[1])
                : TileVisuals.INSTANCE.find(data[2], code);
        if (visual == null || !visual.block().equals(Block.blockRegistry.getNameForObject(block)))
            return TileMaterial.shape(block) ? null : new Hit(pos, null);
        var part = closest(TileVisuals.INSTANCE.geometry(visual), origin.minus(pos.toDouble()), ray, max);
        if (part == null) return null;
        if (visual.itemMeta() >= 0)
            part = new TileVisuals.Box(
                    part.x(),
                    part.y(),
                    part.z(),
                    part.maxX(),
                    part.maxY(),
                    part.maxZ(),
                    visual.block(),
                    visual.itemMeta(),
                    -1);
        return new Hit(pos, TileMaterial.recoverable(block, data[1]) ? null : part);
    }

    static TileVisuals.Box closest(List<TileVisuals.Box> parts, Vec3DDouble local, Vec3DDouble ray, double max) {
        double best = max + EPS;
        TileVisuals.Box selected = null;
        for (var b : parts) {
            b.prepare();
            if (b.mesh() != null && !b.mesh().triangles().isEmpty()) {
                for (var face : b.mesh().triangles()) {
                    double t = triangle(local, ray, face);
                    if (t < best) {
                        selected = b;
                        best = t;
                    }
                }
            } else {
                double t = box(local, ray, b);
                if (t < best) {
                    selected = b;
                    best = t;
                }
            }
        }
        return selected;
    }

    private static double box(Vec3DDouble p, Vec3DDouble d, TileVisuals.Box b) {
        double near = 0, far = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            double o = i == 0 ? p.x() : i == 1 ? p.y() : p.z();
            double v = i == 0 ? d.x() : i == 1 ? d.y() : d.z();
            double lo = (i == 0 ? b.x() : i == 1 ? b.y() : b.z()) / 16d;
            double hi = (i == 0 ? b.maxX() : i == 1 ? b.maxY() : b.maxZ()) / 16d;
            if (Math.abs(v) < EPS) {
                if (o < lo || o > hi) return Double.POSITIVE_INFINITY;
                continue;
            }
            double a = (lo - o) / v, c = (hi - o) / v;
            near = Math.max(near, Math.min(a, c));
            far = Math.min(far, Math.max(a, c));
            if (near > far + EPS) return Double.POSITIVE_INFINITY;
        }
        return near;
    }

    private static Vec3DDouble point(LittleMesh.Vertex v) {
        return Vec3DDouble.from(v.x(), v.y(), v.z());
    }

    private static double triangle(Vec3DDouble p, Vec3DDouble d, LittleMesh.Triangle face) {
        var a = point(face.a());
        var u = point(face.b()).minus(a);
        var v = point(face.c()).minus(a);
        var h = d.cross(v);
        double det = u.dot(h);
        if (Math.abs(det) < EPS) return Double.POSITIVE_INFINITY;
        var s = p.minus(a);
        double x = s.dot(h) / det;
        if (x < -EPS || x > 1 + EPS) return Double.POSITIVE_INFINITY;
        var q = s.cross(u);
        double y = d.dot(q) / det;
        if (y < -EPS || x + y > 1 + EPS) return Double.POSITIVE_INFINITY;
        double t = v.dot(q) / det;
        return t < -EPS ? Double.POSITIVE_INFINITY : Math.max(0, t);
    }
}

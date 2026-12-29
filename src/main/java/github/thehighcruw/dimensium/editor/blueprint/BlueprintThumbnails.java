/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.MicroMaterialIcons;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.history.WirePreview;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;

// Generate missing sidecars serially. Never touch the live clipboard or OpenGL on a worker.
public final class BlueprintThumbnails {

    private static final class Job {

        final File file;
        final long version;
        final Blueprint blueprint;
        final Map<Integer, Integer> colors;
        final Map<String, Integer> materialColors = new java.util.HashMap<>();
        final Map<Integer, TileVisuals.Visual> visuals;
        final java.util.Iterator<Map.Entry<Integer, TileVisuals.Visual>> iterator;
        final Map<net.minecraft.nbt.NBTTagCompound, List<TileVisuals.Box>> cache = new java.util.HashMap<>();

        Job(File file, long version, Blueprint blueprint, Map<Integer, Integer> colors) {
            this.file = file;
            this.version = version;
            this.blueprint = blueprint;
            this.colors = colors;
            visuals = TileVisuals.read(blueprint.tileArchive(), blueprint.tileCount());
            iterator = visuals.entrySet().iterator();
        }

        boolean prepare() {
            int budget = 8;
            while (iterator.hasNext() && budget > 0) {
                var entry = iterator.next();
                var visual = entry.getValue();
                if (visual.lampPose() >= 0) {
                    entry.setValue(
                            new TileVisuals.Visual(visual.block(), TileVisuals.INSTANCE.geometry(visual), null, false));
                    budget--;
                    continue;
                }
                if (visual.shape() == null) {
                    var parts = WirePreview.thumbnail(visual.parts());
                    if (parts != visual.parts())
                        entry.setValue(new TileVisuals.Visual(visual.block(), parts, null, false));
                    for (var box : parts) {
                        if (box.rgb() < 0 && !Block.blockRegistry.containsKey(box.material())) {
                            materialColors.computeIfAbsent(box.material(), name -> {
                                var custom = MicroMaterialIcons.lookup(name);
                                return custom == null ? -1 : custom.average();
                            });
                        }
                        if (box.mesh() != null) {
                            box.prepare();
                            budget--;
                        }
                    }
                    continue;
                }
                var parts = cache.get(visual.shape());
                if (parts == null) {
                    budget--;
                    parts = ArchitectureThumbnail.boxes(visual.shape());
                    cache.put(visual.shape(), parts);
                }
                entry.setValue(new TileVisuals.Visual(visual.block(), parts, null, false));
            }
            return !iterator.hasNext();
        }
    }

    private volatile Job ready;
    private long revision = -1;
    private List<Map.Entry<File, Blueprint>> entries = java.util.Collections.emptyList();
    private int index;
    private CompletableFuture<Void> pending;
    private Map<Integer, Integer> colors;

    public void reset() {
        revision = -1;
        colors = null;
    }

    public void tick() {
        var registry = BlueprintRegistry.INSTANCE;
        if (registry.isLoading() || (pending != null && !pending.isDone())) return;
        var job = ready;
        if (job != null) {
            if (job.prepare()) {
                ready = null;
                pending = CompletableFuture.runAsync(() -> generate(job));
            }
            return;
        }
        if (revision != registry.revision()) {
            revision = registry.revision();
            entries = new ArrayList<>(registry.getAll());
            index = 0;
        }
        int limit = Math.min(DimensiumConfig.blueprintPreviewMax, DimensiumConfig.blueprintPreviewLimit);
        for (int i = 0; i < 8 && index < entries.size(); i++) {
            var entry = entries.get(index++);
            File file = entry.getKey();
            if (!fits(entry.getValue().clipDim(), limit)
                    || BlueprintIO.previewFile(file).exists()) continue;
            if (colors == null) colors = BlockColorCache.INSTANCE.snapshot();
            var snapshot = colors;
            pending = CompletableFuture.runAsync(() -> load(file, limit, snapshot));
            break;
        }
    }

    static boolean fits(Vec3DInt d, int limit) {
        return d.x() > 0 && d.y() > 0 && d.z() > 0 && d.x() <= limit / d.y() / d.z();
    }

    private void load(File file, int limit, Map<Integer, Integer> colors) {
        long version = file.lastModified();
        try {
            if (!file.isFile() || file.length() > TileArchive.READ_BUDGET) return;
            Blueprint bp = BlueprintIO.load(file, limit);
            if (!fits(bp.clipDim(), limit)
                    || bp.offsets().isEmpty()
                    || bp.offsets().size() > limit) return;
            ready = new Job(file, version, bp, colors);
        } catch (Exception error) {
            Dimensium.logger.warn("Cannot load preview for {}", file, error);
        }
    }

    private static void generate(Job job) {
        var file = job.file;
        long version = job.version;
        try {
            var image = render(job.blueprint, job.colors, job.visuals, job.materialColors);
            if (!file.isFile() || version != file.lastModified()) return;
            var out = BlueprintIO.sidecarFor(file).toPath();
            var data = new java.io.ByteArrayOutputStream();
            if (ImageIO.write(image, "png", data)) Files.write(out, data.toByteArray(), StandardOpenOption.CREATE_NEW);
        } catch (java.nio.file.FileAlreadyExistsException ignored) {
            // A thumbnail supplied with the blueprint always wins.
        } catch (Exception error) {
            Dimensium.logger.warn("Cannot generate preview for {}", file, error);
        }
    }

    private static void drawPart(
            java.awt.Graphics2D graphics, Vec3DInt p, Vec3DInt dim, double unit, TileVisuals.Box b, int rgb) {
        if (b.mesh() != null && !b.mesh().triangles().isEmpty()) {
            var base = new Color(rgb);
            int[] xs = new int[3], ys = new int[3];
            for (var face : b.mesh().triangles()) {
                for (int i = 0; i < 3; i++) {
                    var v = face.vertex(i);
                    double a = p.x() + v.x() - dim.x() * .5,
                            c = p.z() + v.z() - dim.z() * .5,
                            h = p.y() + v.y() - dim.y() * .5;
                    xs[i] = (int) Math.round(128 + (a - c) * unit);
                    ys[i] = (int) Math.round(128 + (.5 * (a + c) - h) * unit);
                }
                graphics.setColor(
                        face.side() == 1
                                ? base
                                : face.side() < 4
                                        ? base.darker()
                                        : base.darker().darker());
                graphics.fillPolygon(xs, ys, 3);
            }
            return;
        }
        double x = p.x() + b.x() / 16d - dim.x() * .5,
                z = p.z() + b.z() / 16d - dim.z() * .5,
                y = p.y() + b.maxY() / 16d - dim.y() * .5;
        int cx = (int) Math.round(128 + (x - z) * unit), cy = (int) Math.round(128 + (.5 * (x + z) - y) * unit);
        int w = Math.max(1, (int) Math.round((b.maxX() - b.x()) * unit / 16));
        int d = Math.max(1, (int) Math.round((b.maxZ() - b.z()) * unit / 16));
        int h = Math.max(1, (int) Math.round((b.maxY() - b.y()) * unit / 16));
        var color = new Color(rgb);
        int centerX = cx + w - d, centerY = cy + (w + d) / 2;
        graphics.setColor(color.darker());
        graphics.fillPolygon(
                new int[] {cx - d, centerX, centerX, cx - d},
                new int[] {cy + d / 2, centerY, centerY + h, cy + d / 2 + h},
                4);
        graphics.setColor(color.darker().darker());
        graphics.fillPolygon(
                new int[] {cx + w, centerX, centerX, cx + w},
                new int[] {cy + w / 2, centerY, centerY + h, cy + w / 2 + h},
                4);
        graphics.setColor(color);
        graphics.fillPolygon(
                new int[] {cx - d, cx, cx + w, centerX}, new int[] {cy + d / 2, cy, cy + w / 2, centerY}, 4);
    }

    private static BufferedImage render(
            Blueprint bp,
            Map<Integer, Integer> colors,
            Map<Integer, TileVisuals.Visual> visuals,
            Map<String, Integer> materialColors) {
        var image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            var blocks = new ArrayList<>(bp.offsets());
            blocks.sort(java.util.Comparator.comparingLong(
                    b -> (long) b.offset().x() + b.offset().y() + b.offset().z()));
            var dim = bp.clipDim();
            double unit = 232.0 / Math.max((double) dim.x() + dim.z(), dim.y() + .5 * (dim.x() + dim.z()));
            var ids = new java.util.HashMap<String, Integer>();
            for (var item : blocks) {
                if ("minecraft:air".equals(item.registryName())) continue;
                var visual = visuals.get(item.snapshot());
                if (visual != null && visual.block().equals(item.registryName())) {
                    var shapes = visual.parts();
                    for (var box : shapes) {
                        int tint = box.rgb();
                        if (tint < 0) tint = materialColors.getOrDefault(box.material(), -1);
                        if (tint < 0) {
                            int material = ids.computeIfAbsent(
                                    box.material(), name -> Block.getIdFromBlock(Block.getBlockFromName(name)));
                            tint = colors.getOrDefault(material * 65536 + box.meta(), 0x999999);
                        }
                        drawPart(graphics, item.offset(), dim, unit, box, tint);
                    }
                    continue;
                }
                int id = ids.computeIfAbsent(
                        item.registryName(), name -> Block.getIdFromBlock(Block.getBlockFromName(name)));
                int rgb = colors.getOrDefault(id * 65536 + item.meta(), 0x999999);
                var p = item.offset();
                double x = p.x() + .5 - dim.x() * .5, z = p.z() + .5 - dim.z() * .5, y = p.y() + .5 - dim.y() * .5;
                int cx = (int) Math.round(128 + (x - z) * unit);
                int cy = (int) Math.round(128 + (.5 * (x + z) - y) * unit);
                int w = Math.max(1, (int) Math.ceil(unit)), h = Math.max(1, (int) Math.round(.5 * unit));
                Color color = new Color(rgb);
                graphics.setColor(color.darker());
                graphics.fillPolygon(new int[] {cx - w, cx, cx, cx - w}, new int[] {cy - h, cy, cy + w, cy + w - h}, 4);
                graphics.setColor(color.darker().darker());
                graphics.fillPolygon(new int[] {cx + w, cx, cx, cx + w}, new int[] {cy - h, cy, cy + w, cy + w - h}, 4);
                graphics.setColor(color);
                graphics.fillPolygon(new int[] {cx - w, cx, cx + w, cx}, new int[] {cy - h, cy - 2 * h, cy - h, cy}, 4);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }
}

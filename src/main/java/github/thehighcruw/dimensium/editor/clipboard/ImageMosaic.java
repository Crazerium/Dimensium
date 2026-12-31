/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import com.github.bsideup.jabel.Desugar;
import com.github.weisj.jsvg.attributes.ViewBox;
import com.github.weisj.jsvg.parser.ElementLoader;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

public final class ImageMosaic {

    private ImageMosaic() {}

    public static final int MAX_SIDE = 256;

    @Desugar
    public record Material(String name, int meta, int rgb, int snapshot, int kind) {

        public Material(String name, int meta, int rgb) {
            this(name, meta, rgb, 0, 0);
        }

        ClipboardBlock at(Vec3DInt pos) {
            return new ClipboardBlock(pos, name, meta, snapshot, kind);
        }
    }

    public static BufferedImage load(File file) throws IOException {
        if (!file.isFile() || file.length() > 64L * 1024 * 1024)
            throw new IOException("Image file exceeds 64 MiB or is missing");
        if (file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".svg")) return svg(file);
        try (var stream = new FileImageInputStream(file)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("Unknown image format");
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!"png".equalsIgnoreCase(format) && !"jpeg".equalsIgnoreCase(format))
                    throw new IOException("Expected PNG or JPEG");
                reader.setInput(stream, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || (long) w * h > 67108864L || Math.max(w, h) > 16384)
                    throw new IOException("Image dimensions exceed limit");
                var params = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(w, h) / 1024);
                params.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, params);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage svg(File file) throws IOException {
        if (file.length() > 8 * 1024 * 1024) throw new IOException("SVG exceeds 8 MiB");
        byte[] content = Files.readAllBytes(file.toPath());
        String xml = new String(content, StandardCharsets.UTF_8);
        if (xml.indexOf(0) >= 0 || xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY"))
            throw new IOException("Expected standalone UTF-8 SVG");
        var context = LoaderContext.builder()
                .elementLoader(ElementLoader.create(ElementLoader.ExternalDocumentPolicy.DENY))
                .resourceLoader(uri -> {
                    throw new IOException("External SVG resources disabled");
                })
                .build();
        var doc = new SVGLoader().load(new ByteArrayInputStream(content), null, context);
        if (doc == null) throw new IOException("Invalid SVG");
        double w = doc.size().getWidth(), h = doc.size().getHeight();
        if (!(w > 0 && h > 0 && Double.isFinite(w + h))) throw new IOException("Invalid SVG bounds");
        double factor = 1024 / Math.max(w, h);
        BufferedImage image = new BufferedImage(
                Math.max(1, (int) Math.round(w * factor)),
                Math.max(1, (int) Math.round(h * factor)),
                BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            doc.render(null, graphics, new ViewBox(image.getWidth(), image.getHeight()));
        } finally {
            graphics.dispose();
        }
        return image;
    }

    public static int fit(int pixels, int longest, int side) {
        return Math.max(1, Math.min(MAX_SIDE, Math.round((float) pixels * side / longest)));
    }

    static Material closest(int rgb, List<Material> candidates) {
        int distance = Integer.MAX_VALUE;
        Material best = null;
        for (var block : candidates) {
            int r = (rgb >> 16 & 255) - (block.rgb() >> 16 & 255);
            int g = (rgb >> 8 & 255) - (block.rgb() >> 8 & 255);
            int b = (rgb & 255) - (block.rgb() & 255);
            int d = 2 * r * r + 4 * g * g + 3 * b * b;
            if (d < distance) {
                distance = d;
                best = block;
                if (d == 0) break;
            }
        }
        return best;
    }

    /** Orient image columns left to right as seen from the closest cardinal viewpoint. */
    public static Vec3DInt faceCamera(List<ClipboardBlock> blocks, int width, int height, float yaw) {
        int heading = Math.floorMod(Math.round(yaw / 90f), 4);
        boolean alongZ = (heading & 1) != 0;
        for (int i = 0; i < blocks.size(); i++) {
            var entry = blocks.get(i);
            int column = heading < 2
                    ? width - 1 - entry.offset().x()
                    : entry.offset().x();
            var pos = Vec3DInt.from(alongZ ? 0 : column, entry.offset().y(), alongZ ? column : 0);
            blocks.set(i, entry.at(pos));
        }
        return Vec3DInt.from(alongZ ? 1 : width, height, alongZ ? width : 1);
    }

    @Desugar
    public record Pixels(
            List<Vec3DInt> hosts, List<int[]> grids, List<ClipboardBlock> air, Vec3DInt size, boolean alongZ) {}

    /** Columns are already turned towards the camera. Group them before assigning snapshot handles. */
    public static Pixels pack(List<ClipboardBlock> rows, Vec3DInt size, int density, boolean alongZ) {
        if ((density != 2 && density != 4 && density != 8 && density != 16)
                || size.x() > MAX_SIDE
                || size.y() > MAX_SIDE
                || size.z() > MAX_SIDE) throw new IllegalArgumentException("Pixel grid");
        var tiles = new java.util.LinkedHashMap<Vec3DInt, int[]>();
        var empty = new java.util.LinkedHashSet<Vec3DInt>();
        for (var row : rows) {
            var p = row.offset();
            var host = Vec3DInt.from(p.x() / density, p.y() / density, p.z() / density);
            if (row.kind() != TileMaterial.RGB) {
                empty.add(host);
                continue;
            }
            int[] pixels = tiles.computeIfAbsent(host, k -> {
                int[] out = new int[density * density];
                java.util.Arrays.fill(out, -1);
                return out;
            });
            pixels[p.y() % density * density + (alongZ ? p.z() : p.x()) % density] = row.snapshot() & 0xffffff;
        }
        var air = new ArrayList<ClipboardBlock>();
        for (var pos : empty) if (!tiles.containsKey(pos)) air.add(new ClipboardBlock(pos, "minecraft:air", 0));
        var dim = Vec3DInt.from(
                (size.x() + density - 1) / density,
                (size.y() + density - 1) / density,
                (size.z() + density - 1) / density);
        return new Pixels(new ArrayList<>(tiles.keySet()), new ArrayList<>(tiles.values()), air, dim, alongZ);
    }

    public static List<ClipboardBlock> convert(
            BufferedImage source, int w, int h, boolean erase, List<Material> palette) {
        return convert(source, w, h, erase, palette, false);
    }

    public static List<ClipboardBlock> convert(
            BufferedImage source, int w, int h, boolean erase, List<Material> palette, boolean little) {
        if (w < 1 || w > MAX_SIDE || h < 1 || h > MAX_SIDE || (!little && palette.isEmpty()))
            throw new IllegalArgumentException("Invalid mosaic size or empty palette");
        var blocks = new ArrayList<ClipboardBlock>();
        var colors = new HashMap<Integer, Material>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = source.getRGB(
                        (2 * x + 1) * source.getWidth() / (2 * w), (2 * y + 1) * source.getHeight() / (2 * h));
                var offset = Vec3DInt.from(x, h - y - 1, 0);
                if ((argb >>> 24) < 128) {
                    if (erase) blocks.add(new ClipboardBlock(offset, "minecraft:air", 0));
                    continue;
                }
                if (little) {
                    blocks.add(new ClipboardBlock(
                            offset, TileMaterial.LITTLE_BLOCK, 0, Integer.MIN_VALUE | (argb & 0xffffff)));
                    continue;
                }
                var material = colors.computeIfAbsent(argb & 0xffffff, key -> closest(key, palette));
                blocks.add(material.at(offset));
            }
        }
        return blocks;
    }
}

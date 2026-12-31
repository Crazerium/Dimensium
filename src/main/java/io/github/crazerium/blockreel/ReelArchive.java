/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import com.google.gson.Gson;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/** A normal PNG with a bounded private ancillary chunk. The editor never decodes untrusted pixel data. */
final class ReelArchive {

    private ReelArchive() {}

    static final String EXT = ".branim.png";
    private static final int MAX = 4 * 1024 * 1024;
    private static final int DATA = 0x6272416E; // brAn
    private static final long HEADER = 0x89504e470d0a1a0aL;
    private static final Gson JSON = new Gson();

    static BufferedImage cover(Reel reel, int[] colors, int size) {
        return render(reel, colors, size, 0, 0);
    }

    static BufferedImage render(Reel reel, int[] colors, int size, int frame, int turn) {
        int pixels = Math.max(64, Math.min(512, size));
        if (!reel.tracks().isEmpty()) {
            int tick = 0;
            for (int i = 0; i < frame; i++) tick += reel.frames.get(i).ticks;
            return ReelPartCover.draw(reel, colors, pixels, tick, turn);
        }
        int w = (turn & 1) == 0 ? reel.w : reel.d, d = (turn & 1) == 0 ? reel.d : reel.w;
        var image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            double width = (reel.w + reel.d) * 2.0, height = reel.w + reel.d + reel.h * 2.0;
            double unit = pixels * .9 / Math.max(width, height);
            g.translate(
                    (pixels - width * unit) / 2 + d * 2 * unit, (pixels - height * unit) / 2 + (reel.h - 1) * 2 * unit);
            g.scale(unit, unit);
            int[] cells = reel.frames.get(frame).cells;
            for (int y = 0; y < reel.h; y++)
                for (int z = 0; z < d; z++)
                    for (int x = 0; x < w; x++) {
                        int sx =
                                switch (turn & 3) {
                                    case 1 -> z;
                                    case 2 -> reel.w - 1 - x;
                                    case 3 -> reel.w - 1 - z;
                                    default -> x;
                                };
                        int sz =
                                switch (turn & 3) {
                                    case 1 -> reel.d - 1 - x;
                                    case 2 -> reel.d - 1 - z;
                                    case 3 -> x;
                                    default -> z;
                                };
                        int id = cells[(y * reel.d + sz) * reel.w + sx];
                        if (id == 0) continue;
                        int u = (x - z) * 2, v = x + z - y * 2;
                        var color = new Color(colors[id]);
                        g.translate(u, v);
                        g.setColor(color);
                        g.fillPolygon(new int[] {0, 2, 0, -2}, new int[] {0, 1, 2, 1}, 4);
                        g.setColor(color.darker());
                        g.fillPolygon(new int[] {-2, 0, 0, -2}, new int[] {1, 2, 4, 3}, 4);
                        g.setColor(color.darker().darker());
                        g.fillPolygon(new int[] {0, 2, 2, 0}, new int[] {2, 1, 3, 4}, 4);
                        g.translate(-u, -v);
                    }
        } finally {
            g.dispose();
        }
        return image;
    }

    static byte[] encode(Reel reel, BufferedImage image) throws IOException {
        if (!reel.valid()) throw new IOException("Invalid recording");
        var bytes = JSON.toJson(reel).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX) throw new IOException("Recording too large");
        var buffer = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", buffer)) throw new IOException("No PNG writer");
        byte[] png = buffer.toByteArray();
        buffer.reset();
        try (var out = new DataOutputStream(buffer)) {
            out.write(png, 0, png.length - 12);
            out.writeInt(bytes.length);
            out.writeInt(DATA);
            out.write(bytes);
            var crc = new CRC32();
            crc.update(new byte[] {'b', 'r', 'A', 'n'});
            crc.update(bytes);
            out.writeInt((int) crc.getValue());
            out.write(png, png.length - 12, 12);
        }
        return buffer.toByteArray();
    }

    static Reel decode(byte[] png) throws IOException {
        var input = ByteBuffer.wrap(png);
        if (png.length < 20 || input.getLong() != HEADER) throw new IOException("Invalid recording PNG");
        Reel result = null;
        while (input.remaining() >= 12) {
            int len = input.getInt(), type = input.getInt();
            if (len < 0 || len > input.remaining() - 4) break;
            int start = input.position();
            var crc = new CRC32();
            crc.update(png, start - 4, len + 4);
            input.position(start + len);
            if (input.getInt() != (int) crc.getValue()) break;
            if (type == DATA) {
                if (len > MAX || result != null) break;
                result = JSON.fromJson(new String(png, start, len, StandardCharsets.UTF_8), Reel.class);
                if (result == null || !result.valid()) break;
            }
            if (type == 0x49454E44) {
                if (len == 0 && result != null && !input.hasRemaining()) return result;
                break;
            }
        }
        throw new IOException("Missing or corrupt Block Reel data");
    }

    static Path source(Path dir, String name) throws IOException {
        boolean png = name.endsWith(EXT);
        String base = png ? name.substring(0, name.length() - EXT.length()) : name;
        if (!base.matches("[a-zA-Z0-9_-]{1,48}")) throw new IOException("Invalid recording name");
        var source = dir.resolve(png ? name : name + ".json");
        if (!Files.isRegularFile(source, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || Files.size(source) > (png ? MAX * 2 : MAX)) throw new IOException("Missing or oversized recording");
        return source;
    }

    static Path exports(Path dir) throws IOException {
        return Files.createDirectories(dir.resolveSibling("blockreel").resolve("exports"));
    }

    static Path zip(Path dir, List<String> selected) throws IOException {
        if (selected.isEmpty() || selected.size() > 256) throw new IOException("Choose 1–256 recordings");
        var output = Files.createTempFile(exports(dir), "animations-pack-", ".zip");
        boolean complete = false;
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(output, StandardOpenOption.WRITE))) {
                for (String name : selected) {
                    Path path = source(dir, name);
                    zip.putNextEntry(new ZipEntry(path.getFileName().toString()));
                    Files.copy(path, zip);
                    zip.closeEntry();
                }
            }
            complete = true;
            return output;
        } finally {
            if (!complete) Files.deleteIfExists(output);
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/** One-based texture ids stay stable when an export exceeds its resident pixel budget. */
final class TextureStore implements AutoCloseable {

    @Desugar
    private record Entry(BufferedImage image, int width, int height, long offset) {}

    private final List<Entry> items = new ArrayList<>();
    private long remaining;
    private FileChannel spill;
    private IOException failure;
    private final ByteBuffer buffer = ByteBuffer.allocate(16384);
    private final int[] pixels = new int[4096];

    TextureStore(long limit) {
        remaining = limit;
    }

    int add(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        long size = (long) w * h;
        if (size <= remaining) {
            remaining -= size;
            items.add(new Entry(image, w, h, 0));
        } else {
            try {
                check();
                if (spill == null) {
                    var path = Files.createTempFile("dimensium-obj-", ".argb");
                    try {
                        spill = FileChannel.open(
                                path,
                                StandardOpenOption.READ,
                                StandardOpenOption.WRITE,
                                StandardOpenOption.DELETE_ON_CLOSE);
                    } catch (IOException e) {
                        Files.deleteIfExists(path);
                        throw e;
                    }
                }
                long offset = spill.size();
                spill.position(offset);
                transfer(image, true);
                items.add(new Entry(null, w, h, offset));
            } catch (IOException ex) {
                failure = ex;
                throw new UncheckedIOException(ex);
            }
        }
        return items.size();
    }

    private void transfer(BufferedImage image, boolean writing) throws IOException {
        int w = image.getWidth(), h = image.getHeight();
        for (int y = 0; y < h; ) {
            int rows = Math.min(h - y, Math.max(1, pixels.length / w));
            for (int x = 0; x < w; x += pixels.length) {
                int cols = Math.min(w - x, pixels.length);
                int length = cols * rows;
                buffer.clear();
                buffer.limit(length * 4);
                if (writing) {
                    image.getRGB(x, y, cols, rows, pixels, 0, cols);
                    buffer.asIntBuffer().put(pixels, 0, length);
                    while (buffer.hasRemaining()) spill.write(buffer);
                } else {
                    while (buffer.hasRemaining()) if (spill.read(buffer) < 0) throw new java.io.EOFException();
                    buffer.rewind();
                    buffer.asIntBuffer().get(pixels, 0, length);
                    image.setRGB(x, y, cols, rows, pixels, 0, cols);
                }
            }
            y += rows;
        }
    }

    BufferedImage get(int index) {
        var entry = items.get(index);
        if (entry.image != null) return entry.image;
        try {
            check();
            var image = new BufferedImage(entry.width, entry.height, BufferedImage.TYPE_INT_ARGB);
            spill.position(entry.offset);
            transfer(image, false);
            return image;
        } catch (IOException ex) {
            failure = ex;
            throw new UncheckedIOException(ex);
        }
    }

    int size() {
        return items.size();
    }

    void check() throws IOException {
        if (failure != null) throw failure;
    }

    @Override
    public void close() {
        items.clear();
        if (spill != null) {
            try {
                spill.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                spill = null;
            }
        }
    }
}

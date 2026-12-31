/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.GL11;

/** Keep only one uploaded frame and one pending job per visible recording. */
public final class ReelThumbnails {

    private ReelThumbnails() {}

    private static final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(0, 2, 10L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32), r -> {
                var t = new Thread(r, "Block Reel covers");
                t.setDaemon(true);
                return t;
            });
    private static final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(32, .75f, true);
    private static int uploads;
    private static long serial;

    private static final class Entry {

        CompletableFuture<ReelSession.Cover> load;
        CompletableFuture<BufferedImage> draw;
        ReelSession.Cover cover;
        long start, last;
        boolean playing, failed;
        int texture, frame = -1, angle, size;

        void release() {
            if (texture != 0) TextureUtil.deleteTexture(texture);
            if (load != null) load.cancel(false);
            if (draw != null) draw.cancel(false);
        }
    }

    public static void begin() {
        serial++;
        uploads = 0;
        entries.values().removeIf(e -> {
            if (serial - e.last <= 30) return false;
            e.release();
            return true;
        });
    }

    public static void clear() {
        for (var e : entries.values()) e.release();
        entries.clear();
        workers.getQueue().clear();
    }

    public static int current(String name) {
        var entry = entries.get(name);
        return entry == null ? 0 : entry.texture;
    }

    public static int show(ReelSession session, String name, boolean play, int pixels, int turn) {
        var entry = entries.get(name);
        if (entry == null) {
            if (entries.size() >= 48) {
                var it = entries.values().iterator();
                var eldest = it.next();
                if (eldest.last == serial) return 0;
                eldest.release();
                it.remove();
            }
            entry = new Entry();
            entries.put(name, entry);
        }
        final Entry e = entry;
        long time = System.nanoTime();
        if (play && (!e.playing || serial - e.last > 1)) e.start = time;
        e.playing = play;
        e.last = serial;
        if (e.failed) return -1;
        try {
            if (e.load == null && e.cover == null) {
                e.load = CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                return session.loadCover(name);
                            } catch (IOException error) {
                                throw new CompletionException(error);
                            }
                        },
                        workers);
            }
            if (e.load != null) {
                if (!e.load.isDone() || uploads >= 3) return 0;
                uploads++;
                e.cover = e.load.join();
                e.load = null;
                e.cover.prepare();
            }
            if (e.draw != null && e.draw.isDone() && uploads < 3) {
                var image = e.draw.join();
                e.draw = null;
                uploads++;
                int old = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                try {
                    if (e.texture == 0) e.texture = TextureUtil.glGenTextures();
                    TextureUtil.uploadTextureImageAllocate(e.texture, image, true, true);
                } finally {
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, old);
                }
            }
            int frame = play ? e.cover.thumbnailKey((time - e.start) / 50000000L) : 0;
            if (e.draw == null && (e.frame != frame || e.angle != turn || e.size != pixels)) {
                e.draw = CompletableFuture.supplyAsync(() -> e.cover.thumbnail(frame, pixels, turn), workers);
                e.frame = frame;
                e.angle = turn;
                e.size = pixels;
            }
            return e.texture;
        } catch (RejectedExecutionException busy) {
            return e.texture;
        } catch (IOException | RuntimeException | LinkageError invalid) {
            e.failed = true;
            org.apache.logging.log4j.LogManager.getLogger("Block Reel")
                    .warn("Cannot render recording {}", name, invalid);
            return -1;
        }
    }
}

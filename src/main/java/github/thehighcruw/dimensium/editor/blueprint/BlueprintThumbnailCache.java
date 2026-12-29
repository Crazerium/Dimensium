/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import com.github.bsideup.jabel.Desugar;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import javax.annotation.Nonnull;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL11;

/**
 * Uploads blueprint thumbnail PNGs as GL textures, evicting the oldest when full.
 *
 * Sidecar PNG files are read and decoded on a background thread pool so the render
 * thread never blocks. Returns -1 (placeholder) until decoding finishes, then the
 * texture is uploaded on the next render-thread call to get().
 */
@SideOnly(Side.CLIENT)
public class BlueprintThumbnailCache {

    private static final int MAX_ENTRIES = 256;

    private static final ExecutorService DECODE_POOL = Executors.newFixedThreadPool(2, new ThreadFactory() {

        private int n = 0;

        public Thread newThread(@Nonnull Runnable r) {
            Thread t = new Thread(r, "bp-thumb-decode-" + n++);
            t.setDaemon(true);
            return t;
        }
    });

    @Desugar
    private record DecodedImage(int w, int h, ByteBuffer buf) {}

    @Desugar
    private record Key(File file, int frame) {}

    private final Map<File, Integer> counts = new ConcurrentHashMap<>();
    private final Map<Key, Integer> cache = new LinkedHashMap<>(MAX_ENTRIES, 0.75f, true) {

        protected boolean removeEldestEntry(Map.Entry<Key, Integer> eldest) {
            if (size() > MAX_ENTRIES) {
                GL11.glDeleteTextures(eldest.getValue());
                return true;
            }
            return false;
        }
    };

    private final Set<Key> pending = ConcurrentHashMap.newKeySet();
    private final Map<Key, DecodedImage> ready = new ConcurrentHashMap<>();

    /**
     * Returns GL texture ID for the blueprint file, or -1 while loading / unavailable.
     * Reads the sidecar PNG (blueprintFile + ".png") lazily on a background thread.
     */
    public int get(File file) {
        return get(new Key(file, 0));
    }

    public int hover(File file, float fraction) {
        int count = counts.getOrDefault(file, 1);
        int frame = Math.max(0, Math.min(count - 1, (int) (fraction * count)));
        if (frame > 0) {
            int chosen = get(new Key(file, frame));
            if (chosen != -1) return chosen;
        }
        return get(file);
    }

    private int get(Key blueprintFile) {
        Integer cached = cache.get(blueprintFile);
        if (cached != null) return cached;

        DecodedImage decoded = ready.remove(blueprintFile);
        if (decoded != null) {
            int id = upload(decoded);
            if (id != -1) cache.put(blueprintFile, id);
            return id;
        }

        if (!pending.add(blueprintFile)) return -1;

        DECODE_POOL.submit(() -> {
            DecodedImage img = decode(blueprintFile);
            if (img != null) {
                if (ready.size() >= 32) {
                    var oldest = ready.keySet().iterator();
                    if (oldest.hasNext()) ready.remove(oldest.next());
                }
                ready.put(blueprintFile, img);
            }
            pending.remove(blueprintFile);
        });
        return -1;
    }

    /** Removes the cached texture for a single file so it can be re-loaded or skipped after deletion. */
    public void invalidate(File blueprintFile) {
        counts.remove(blueprintFile);
        cache.entrySet().removeIf(entry -> {
            if (!entry.getKey().file().equals(blueprintFile)) return false;
            GL11.glDeleteTextures(entry.getValue());
            return true;
        });
        ready.keySet().removeIf(key -> key.file().equals(blueprintFile));
    }

    private DecodedImage decode(Key key) {
        File sidecar = BlueprintIO.previewFile(key.file());
        if (!sidecar.exists()) return null;
        try {
            var frames = BlueprintFrames.split(BlueprintIO.previewBytes(sidecar));
            if (frames.size() > 1) counts.put(key.file(), frames.size());
            byte[] bytes = frames.get(key.frame());
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            int[] pixels = img.getRGB(0, 0, w, h, null, 0, w);
            ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4);
            for (int pixel : pixels) {
                buf.put((byte) ((pixel >> 16) & 0xFF));
                buf.put((byte) ((pixel >> 8) & 0xFF));
                buf.put((byte) (pixel & 0xFF));
                buf.put((byte) ((pixel >> 24) & 0xFF));
            }
            buf.flip();
            return new DecodedImage(w, h, buf);
        } catch (Exception e) {
            return null;
        }
    }

    private static int upload(DecodedImage img) {
        try {
            int id = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    img.w,
                    img.h,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    img.buf);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            return id;
        } catch (Exception e) {
            return -1;
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.util.ArrayList;
import java.util.List;

final class Reel {

    static final int MAX_TICKS = 24 * 3600 * 20;
    static final int MAX_BLOCKS = 4096, MAX_FRAMES = 64;

    static final class Frame {

        int ticks;
        int[] cells;

        Frame(int ticks, int[] cells) {
            this.ticks = ticks;
            this.cells = cells;
        }
    }

    int w, h, d;
    final List<String> palette = new ArrayList<>();
    final List<Frame> frames = new ArrayList<>();

    Reel(int w, int h, int d) {
        this.w = w;
        this.h = h;
        this.d = d;
        palette.add("minecraft:air@0");
    }

    static boolean validSize(int w, int h, int d) {
        return w >= 1 && h >= 1 && d >= 1 && w <= 64 && h <= 64 && d <= 64 && w * h * d <= MAX_BLOCKS;
    }

    int volume() {
        return w * h * d;
    }

    int duration() {
        int total = 0;
        for (Frame f : frames) total += f.ticks;
        return total;
    }

    int frame(long ticks, boolean reverse) {
        long t = Math.floorMod(ticks, (long) duration());
        if (reverse) t = duration() - 1 - t;
        for (int i = 0; i < frames.size(); i++) {
            t -= frames.get(i).ticks;
            if (t < 0) return i;
        }
        throw new IllegalStateException();
    }

    boolean valid() {
        if (!validSize(w, h, d)
                || frames == null
                || frames.isEmpty()
                || frames.size() > MAX_FRAMES
                || palette == null
                || palette.isEmpty()
                || palette.size() > MAX_BLOCKS
                || !"minecraft:air@0".equals(palette.get(0))) return false;
        for (String id : palette)
            if (id == null || id.length() > 256 || !id.matches("[A-Za-z0-9._-]+:[A-Za-z0-9._/-]+@[0-9]{1,2}"))
                return false;
        for (Frame f : frames) {
            if (f == null || f.ticks < 1 || f.ticks > MAX_TICKS || f.cells == null || f.cells.length != volume())
                return false;
            for (int i : f.cells) if (i < 0 || i >= palette.size()) return false;
        }
        return true;
    }
}

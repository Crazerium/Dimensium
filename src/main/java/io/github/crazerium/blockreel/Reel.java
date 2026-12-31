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

        String label;
        int ticks;
        // Zero on legacy recordings. Only change the displayed frame, never the position of the key.
        int blend;
        int[] cells;
        float[] pose;

        Frame(int ticks, int[] cells) {
            this(ticks, cells, 0);
        }

        Frame(int ticks, int[] cells, int blend) {
            this(ticks, cells, blend, null);
        }

        Frame(int ticks, int[] cells, int blend, float[] pose) {
            this(ticks, cells, blend, pose, null);
        }

        Frame(int ticks, int[] cells, int blend, float[] pose, String label) {
            this.label = label;
            this.pose = pose;
            this.blend = blend;
            this.ticks = ticks;
            this.cells = cells;
        }
    }

    static final int MODES = 5;
    int defaultBlend;
    List<ReelPart> parts;

    List<ReelPart> tracks() {
        return parts == null ? java.util.Collections.emptyList() : parts;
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

    // For two discrete models, the crossing of the half-way mark selects when to display the next one.
    // Fractions implement hold, linear, quadratic ease-in/out, and symmetric ease-in-out.
    static int switchTick(int length, int mode) {
        return switch (mode) {
            case 0 -> length;
            case 1, 4 -> (length + 1) / 2;
            case 2 -> Math.max(1, (int) Math.round(length * Math.sqrt(.5)));
            case 3 -> Math.max(1, (int) Math.round(length * (1 - Math.sqrt(.5))));
            default -> throw new IllegalArgumentException("Unknown interpolation");
        };
    }

    int key(int tick) {
        for (int i = 0; i < frames.size(); i++) {
            tick -= frames.get(i).ticks;
            if (tick < 0) return i;
        }
        throw new IllegalArgumentException("Time outside the recording");
    }

    int frame(long ticks, boolean reverse) {
        int length = duration();
        int t = (int) Math.floorMod(ticks, (long) length);
        if (reverse) t = length - 1 - t;
        for (int i = 0; i < frames.size(); i++) {
            Frame f = frames.get(i);
            if (t < f.ticks) return t < switchTick(f.ticks, f.blend) ? i : (i + 1) % frames.size();
            t -= f.ticks;
        }
        throw new IllegalStateException();
    }

    boolean valid() {
        if (defaultBlend < 0
                || defaultBlend >= MODES
                || !validSize(w, h, d)
                || frames == null
                || frames.isEmpty()
                || frames.size() > MAX_FRAMES
                || palette == null
                || palette.isEmpty()
                || palette.size() > MAX_BLOCKS
                || !"minecraft:air@0".equals(palette.get(0))) return false;
        if (!ReelPart.valid(this)) return false;
        for (String id : palette)
            if (id == null || id.length() > 256 || !id.matches("[A-Za-z0-9._-]+:[A-Za-z0-9._/-]+@[0-9]{1,2}"))
                return false;
        for (Frame f : frames) {
            if (f == null
                    || (f.label != null
                            && (f.label.length() > 48 || f.label.chars().anyMatch(Character::isISOControl)))
                    || !ReelPose.valid(f.pose)
                    || f.blend < 0
                    || f.blend >= MODES
                    || f.ticks < 1
                    || f.ticks > MAX_TICKS
                    || f.cells == null
                    || f.cells.length != volume()) return false;
            for (int i : f.cells) if (i < 0 || i >= palette.size()) return false;
        }
        return true;
    }
}

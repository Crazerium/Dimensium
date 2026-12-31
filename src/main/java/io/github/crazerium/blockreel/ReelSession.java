/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.world.World;

/** Local recordings only. Editing never calls the server playback or block placement APIs. */
public final class ReelSession {

    private final Path directory;
    private final ArrayDeque<State> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private Reel data;
    private ReelFiles model;
    private int position;
    private int speed;
    private long epoch;
    private int origin;
    private boolean dirty;

    // Published cell arrays never change. Edits replace a frame, so snapshots share only immutable data.
    private static final class State {

        final Reel data;
        final int position;

        State(Reel data, int position) {
            this.data = copy(data);
            this.position = position;
        }
    }

    private static Reel copy(Reel src) {
        var out = new Reel(src.w, src.h, src.d);
        out.defaultBlend = src.defaultBlend;
        out.palette.clear();
        out.palette.addAll(src.palette);
        for (var frame : src.frames) out.frames.add(new Reel.Frame(frame.ticks, frame.cells, frame.blend));
        return out;
    }

    public ReelSession(Path directory) {
        this.directory = directory;
    }

    ReelSession(Path directory, Reel data) throws IOException {
        this(directory);
        reset(new ReelFiles(data));
    }

    ReelFiles model() {
        return model;
    }

    public List<String> names() throws IOException {
        if (!Files.isDirectory(directory)) return Collections.emptyList();
        try (var stream = Files.list(directory)) {
            var result = new ArrayList<String>();
            stream.filter(f -> !Files.isSymbolicLink(f) && Files.isRegularFile(f))
                    .map(f -> f.getFileName().toString())
                    .filter(name -> name.matches("[a-zA-Z0-9_-]{1,48}(?:\\.json|\\.branim\\.png)"))
                    .map(name -> name.endsWith(ReelArchive.EXT) ? name : name.substring(0, name.length() - 5))
                    .sorted()
                    .forEach(result::add);
            return result;
        }
    }

    private Path file(String name) throws IOException {
        if (!name.matches("[a-zA-Z0-9_-]{1,48}")) throw new IOException("Invalid recording name");
        return directory.resolve(name + ".json");
    }

    private ReelFiles readRecording(String name) throws IOException {
        var file = ReelArchive.source(directory, name);
        return name.endsWith(ReelArchive.EXT)
                ? new ReelFiles(ReelArchive.decode(Files.readAllBytes(file)))
                : ReelFiles.read(file);
    }

    public String duplicate(String name) throws IOException {
        var reel = readRecording(name).reel;
        String base = baseName(name);
        for (int i = 1; i < 10000; i++) {
            String candidate = base.substring(0, Math.min(base.length(), 43)) + "-" + i;
            if (!Files.exists(file(candidate))) {
                ReelFiles.export(file(candidate), reel);
                return candidate;
            }
        }
        throw new IOException("No free recording name");
    }

    private static String baseName(String name) {
        return name.endsWith(ReelArchive.EXT) ? name.substring(0, name.length() - ReelArchive.EXT.length()) : name;
    }

    public java.util.concurrent.CompletableFuture<Path> exportSelection(java.util.Collection<String> selection) {
        var names = new ArrayList<>(selection);
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return ReelArchive.zip(directory, names);
            } catch (IOException error) {
                throw new java.util.concurrent.CompletionException(error);
            }
        });
    }

    private static int[] colors(ReelFiles recording) {
        int[] colors = new int[recording.blocks.length];
        for (int i = 1; i < colors.length; i++) {
            colors[i] = 0x888888;
            try {
                var map = recording.blocks[i].getMapColor(recording.metadata[i] & 15);
                if (map != null && map.colorValue != 0) colors[i] = map.colorValue;
            } catch (RuntimeException | LinkageError unsupported) {
                // A mod may only supply colors in a world.
            }
        }
        return colors;
    }

    /** Only file parsing and rasterisation run on workers. Query block registries on the client thread. */
    public static final class Cover {

        private final Reel data;
        private int[] colors;

        private Cover(Reel data) {
            this.data = data;
        }

        public void prepare() throws IOException {
            if (colors == null) colors = colors(new ReelFiles(data));
        }

        public int frame(long ticks) {
            return data.frame(ticks, false);
        }

        public java.awt.image.BufferedImage picture(int frame, int pixels, int turn) {
            return ReelArchive.render(data, colors, pixels, frame, turn);
        }
    }

    public Cover loadCover(String name) throws IOException {
        var file = ReelArchive.source(directory, name);
        return new Cover(
                name.endsWith(ReelArchive.EXT)
                        ? ReelArchive.decode(Files.readAllBytes(file))
                        : ReelFiles.readData(file));
    }

    public Path exportPng(String name, int size) throws IOException {
        return exportPng(name, size, 0);
    }

    public Path exportPng(String name, int size, int turn) throws IOException {
        var recording = readRecording(name);
        var image = ReelArchive.render(recording.reel, colors(recording), size, 0, turn);
        var bytes = ReelArchive.encode(recording.reel, image);
        var target = ReelArchive.exports(directory).resolve(baseName(name) + ReelArchive.EXT);
        return Files.write(target, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
    }

    public Object timelineScreen(String name, Runnable returnToEditor) {
        return data == null ? null : new ReelTimeline(name, this, returnToEditor);
    }

    public void open(String name) throws IOException {
        var loaded = readRecording(name);
        reset(loaded);
        dirty = false;
    }

    public void save(String name) throws IOException {
        Path target = file(name);
        if (data == null || Files.exists(target)) throw new IOException("Choose a new recording name");
        Files.createDirectories(directory);
        ReelFiles.export(target, data);
        dirty = false;
    }

    private void reset(ReelFiles value) {
        model = value;
        data = value.reel;
        past.clear();
        future.clear();
        position = speed = 0;
    }

    public boolean dirty() {
        return dirty;
    }

    public int size() {
        return data == null ? 0 : data.frames.size();
    }

    public int duration() {
        return data == null ? 0 : data.duration();
    }

    public int index() {
        return data == null ? 0 : data.key(position);
    }

    public int visibleFrame() {
        return data == null ? 0 : data.frame(position, false);
    }

    public int interpolation(int frame) {
        return frame < 0 ? data.defaultBlend : data.frames.get(frame).blend;
    }

    public int transition(int frame) {
        var f = data.frames.get(frame);
        return Reel.switchTick(f.ticks, f.blend);
    }

    public void interpolation(int frame, int mode) throws IOException {
        if (mode < 0 || mode >= Reel.MODES || frame < -1 || frame >= size() || data == null)
            throw new IOException("Invalid interpolation");
        if (interpolation(frame) == mode) return;
        var next = copy(data);
        if (frame < 0) next.defaultBlend = mode;
        else next.frames.get(frame).blend = mode;
        int time = position;
        change(next, index());
        seek(time);
    }

    /** Move one boundary without changing the loop duration or the position of the following keys. */
    public void retime(int key, int tick) throws IOException {
        if (key <= 0 || key >= size()) return;
        int begin = start(key - 1), end = start(key + 1);
        int clamped = Math.max(
                Math.max(begin + 1, end - Reel.MAX_TICKS), Math.min(Math.min(end - 1, begin + Reel.MAX_TICKS), tick));
        if (clamped == start(key)) return;
        var next = copy(data);
        next.frames.get(key - 1).ticks = clamped - begin;
        next.frames.get(key).ticks = end - clamped;
        change(next, key);
    }

    public int tick() {
        return position;
    }

    public int ticks() {
        return data.frames.get(index()).ticks;
    }

    public int start(int frame) {
        int time = 0;
        for (int i = 0; i < frame; i++) time += data.frames.get(i).ticks;
        return time;
    }

    public int width() {
        return data.w;
    }

    public int height() {
        return data.h;
    }

    public int depth() {
        return data.d;
    }

    public int volume() {
        return data.volume();
    }

    public Block block(int i) {
        return block(visibleFrame(), i);
    }

    public Block block(int frame, int i) {
        return model.blocks[data.frames.get(frame).cells[i]];
    }

    public int meta(int i) {
        return meta(visibleFrame(), i);
    }

    public int meta(int frame, int i) {
        return model.metadata[data.frames.get(frame).cells[i]];
    }

    public boolean playing() {
        return speed != 0;
    }

    public void seek(int time) {
        speed = 0;
        position = Math.max(0, Math.min(time, duration() - 1));
    }

    public void play(int direction, long now) {
        speed = Integer.signum(direction);
        epoch = now;
        origin = position;
    }

    public void advance(long now) {
        if (speed != 0 && data != null)
            position = (int) Math.floorMod(origin + speed * ((now - epoch) / 50000000L), (long) duration());
    }

    public boolean canStep(boolean redo) {
        return !(redo ? future : past).isEmpty();
    }

    public void step(boolean redo) throws IOException {
        if (!canStep(redo)) return;
        var from = redo ? future : past;
        var to = redo ? past : future;
        var state = from.getFirst();
        var restored = new ReelFiles(state.data);
        to.push(new State(data, position));
        from.pop();
        model = restored;
        data = restored.reel;
        seek(state.position);
        dirty = true;
    }

    private void change(Reel next, int frame) throws IOException {
        var loaded = new ReelFiles(next);
        if (data != null) {
            past.push(new State(data, position));
            if (past.size() > 64) past.removeLast();
            future.clear();
            model = loaded;
            data = next;
        } else reset(loaded);
        seek(start(frame));
        dirty = true;
    }

    public void capture(World world, int x, int y, int z, int w, int h, int d, boolean[] selection, boolean replace)
            throws IOException {
        if (!Reel.validSize(w, h, d)) throw new IOException("Max 4096 cells, 64 per axis");
        var next = data == null ? new Reel(w, h, d) : copy(data);
        if (w != next.w || h != next.h || d != next.d) throw new IOException("Frame dimensions changed");
        int at = size() == 0 ? 0 : index() + (replace ? 0 : 1);
        int length = 10;
        int mode = next.defaultBlend;
        if (size() > 0 && replace) {
            var old = next.frames.remove(at);
            length = old.ticks;
            mode = old.blend;
        }
        ReelFiles.append(world, next, x, y, z, length, selection);
        next.frames.add(at, next.frames.remove(next.frames.size() - 1));
        next.frames.get(at).blend = mode;
        change(next, at);
    }

    // Clipboard holds validated local frames only. Palette indices have meaning only within their source reel.
    private static Reel clipboard;

    public static int copied() {
        return clipboard == null ? 0 : clipboard.frames.size();
    }

    public void copyFrames(int first, int last) {
        if (first < 0 || first > last || last >= size()) return;
        var selected = copy(data);
        selected.frames.subList(last + 1, size()).clear();
        selected.frames.subList(0, first).clear();
        clipboard = selected;
    }

    static Reel inserted(Reel target, int at, Reel source) throws IOException {
        var next = target == null ? new Reel(source.w, source.h, source.d) : copy(target);
        if (next.w != source.w || next.h != source.h || next.d != source.d)
            throw new IOException("Frame dimensions differ");
        if (next.frames.size() + source.frames.size() > Reel.MAX_FRAMES) throw new IOException("Too many frames");
        var ids = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < next.palette.size(); i++) ids.put(next.palette.get(i), i);
        int[] remap = new int[source.palette.size()];
        java.util.Arrays.fill(remap, -1);
        for (var frame : source.frames) {
            int[] cells = frame.cells.clone();
            for (int i = 0; i < cells.length; i++) {
                int old = cells[i];
                if (remap[old] < 0) {
                    String name = source.palette.get(old);
                    if (!ids.containsKey(name)) {
                        if (next.palette.size() == Reel.MAX_BLOCKS) throw new IOException("Palette full");
                        ids.put(name, next.palette.size());
                        next.palette.add(name);
                    }
                    remap[old] = ids.get(name);
                }
                cells[i] = remap[old];
            }
            next.frames.add(at++, new Reel.Frame(frame.ticks, cells, frame.blend));
        }
        return next;
    }

    public void pasteFrames() throws IOException {
        if (clipboard == null) return;
        int at = data == null ? 0 : index() + 1;
        change(inserted(data, at, clipboard), at);
    }

    public void range(int first, int last, int delta) throws IOException {
        if (first < 0 || first > last || last >= size()) return;
        if (delta == 0 && last - first + 1 == size()) throw new IOException("Keep at least one frame");
        int to = Math.max(0, Math.min(size() - (last - first + 1), first + delta));
        if (delta != 0 && to == first) return;
        var next = copy(data);
        var selected = new ArrayList<>(next.frames.subList(first, last + 1));
        next.frames.subList(first, last + 1).clear();
        if (delta != 0) next.frames.addAll(to, selected);
        change(next, Math.min(to, next.frames.size() - 1));
    }

    public void edit(String command, int ticks) throws IOException {
        if (data == null) return;
        var next = copy(data);
        int at = index();
        var frame = next.frames.get(at);
        switch (command) {
            case "ticks" -> {
                int value = Math.max(1, Math.min(Reel.MAX_TICKS, ticks));
                if (value == frame.ticks) return;
                frame.ticks = value;
            }
            case "copy" -> next.frames.add(++at, new Reel.Frame(frame.ticks, frame.cells, next.defaultBlend));
            case "delete" -> {
                if (size() <= 1) return;
                next.frames.remove(at);
                at = Math.min(at, size() - 2);
            }
            case "left", "right" -> {
                int to = at + ("left".equals(command) ? -1 : 1);
                if (to < 0 || to >= size()) return;
                Collections.swap(next.frames, at, to);
                at = to;
            }
            default -> throw new IOException("Unknown frame operation");
        }
        change(next, at);
    }
}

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
    private int activePart;

    // Published cell arrays never change. Edits replace a frame, so snapshots share only immutable data.
    private static final class State {

        final Reel data;
        final int position;

        final String action;

        final int part;

        State(Reel data, int position, String action, int part) {
            this.part = part;
            this.action = action;
            this.data = copy(data);
            this.position = position;
        }
    }

    private static Reel copy(Reel src) {
        var out = new Reel(src.w, src.h, src.d);
        out.defaultBlend = src.defaultBlend;
        out.parts = src.parts;
        out.palette.clear();
        out.palette.addAll(src.palette);
        for (var frame : src.frames)
            out.frames.add(new Reel.Frame(frame.ticks, frame.cells, frame.blend, frame.pose, frame.label));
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
        private final boolean moving;
        private int[] colors;

        private Cover(Reel data) {
            this.data = data;
            moving = !data.tracks().isEmpty()
                    && (data.tracks().stream().anyMatch(p -> p.keys.size() > 1)
                            || data.frames.stream().anyMatch(f -> f.pose != null));
        }

        public void prepare() throws IOException {
            if (colors == null) colors = colors(new ReelFiles(data));
        }

        // Static clips keep the frame cache. Independently moving parts can
        // change between two ticks that refer to the same block frame.
        int thumbnailKey(long ticks) {
            return !moving ? frame(ticks) : (int) Math.floorMod(ticks, (long) data.duration());
        }

        java.awt.image.BufferedImage thumbnail(int key, int pixels, int turn) {
            return !moving
                    ? picture(key, pixels, turn)
                    : ReelPartCover.draw(data, colors, Math.max(64, Math.min(512, pixels)), key, turn);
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

    public String saveCopy(String name) throws IOException {
        String candidate = name;
        for (int i = 1; i <= 10000; i++) {
            if (!Files.exists(file(candidate))) {
                save(candidate);
                return candidate;
            }
            candidate = name.substring(0, Math.min(43, name.length())) + "-" + i;
        }
        throw new IOException("No available recording name");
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
        position = speed = activePart = 0;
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
        change(next, index(), "mode");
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
        change(next, key, "retime");
    }

    public int partCount() {
        return data == null ? 0 : data.tracks().size();
    }

    public int activePart() {
        return activePart;
    }

    public String partName(int id) {
        return data.tracks().get(id - 1).name;
    }

    public void selectPart(int id) {
        if (id >= 0 && id <= partCount()) activePart = id;
    }

    public int[] owners() {
        return ReelPart.owners(data);
    }

    public double[] pivot(int id) {
        return data.tracks().get(id - 1).centre(data);
    }

    private ReelPart current() {
        return data.tracks().get(activePart - 1);
    }

    private void revisePart(ReelPart updated, String action, boolean create) throws IOException {
        var next = copy(data);
        var list = new ArrayList<>(data.tracks());
        int head = position;
        if (create) list.add(updated);
        else if (updated == null) list.remove(activePart - 1);
        else list.set(activePart - 1, updated);
        next.parts = list.isEmpty() ? null : list;
        change(next, index(), action);
        if (create) activePart = list.size();
        else if (updated == null) activePart = 0;
        seek(head);
    }

    public void createPart(String name, boolean[] mask) throws IOException {
        if (data == null || mask == null || mask.length != volume()) throw new IOException("Invalid part mask");
        if (partCount() >= ReelPart.LIMIT) throw new IOException("Too many parts");
        var owner = owners();
        int count = 0;
        for (int i = 0; i < mask.length; i++)
            if (mask[i]) {
                if (owner[i] != 0) throw new IOException("Already assigned to " + partName(owner[i]));
                count++;
            }
        if (count == 0) throw new IOException("Select cells within the recording");
        int[] cells = new int[count];
        int n = 0;
        for (int i = 0; i < mask.length; i++) if (mask[i]) cells[n++] = i;
        String label = name.trim();
        if (label.isEmpty()) label = "Part " + (partCount() + 1);
        var part = new ReelPart(label, cells, Collections.singletonList(new ReelPart.Key(0, 1, null)));
        revisePart(part, "newPart", true);
    }

    public void removePart() throws IOException {
        if (activePart != 0) revisePart(null, "removePart", false);
    }

    public int[] partTicks() {
        if (activePart == 0) return new int[0];
        int end = duration();
        return current().keys.stream()
                .mapToInt(k -> k.tick)
                .filter(t -> t < end)
                .toArray();
    }

    public int partMode() {
        if (activePart == 0 || !current().keyed(position)) return -1;
        return current().keys.get(current().find(position)).mode;
    }

    public void editKey(int mode, int target) throws IOException {
        if (partMode() < 0 || target < 0 || target >= duration() || mode >= Reel.MODES) return;
        if (mode == partMode() && position == target) return;
        var change = mode < 0 ? null : new ReelPart.Key(target, mode, pose());
        revisePart(
                current().with(position, change),
                mode < 0 ? "removeKey" : position == target ? "mode" : "retime",
                false);
        seek(target);
    }

    private void putKey(float[] values, String action) throws IOException {
        var key = new ReelPart.Key(position, partMode() < 0 ? 1 : partMode(), values);
        revisePart(current().with(position, key), action, false);
    }

    float[] sample(int id) {
        return id == 0
                ? ReelPose.sample(data, position)
                : data.tracks().get(id - 1).sample(position, duration());
    }

    public float[] pose() {
        float[] p = sample(activePart);
        return p == null ? ReelPose.identity() : p.clone();
    }

    /** Split at the playhead if needed. Both the split and the edit are a single undo step. */
    private int keyForEdit(Reel next) throws IOException {
        int key = index(), elapsed = position - start(key);
        if (elapsed == 0) return key;
        if (next.frames.size() == Reel.MAX_FRAMES) throw new IOException("Frame limit reached");
        var old = next.frames.get(key);
        var inserted = new Reel.Frame(
                old.ticks - elapsed, next.frames.get(visibleFrame()).cells, old.blend, ReelPose.sample(data, position));
        old.ticks = elapsed;
        next.frames.add(key + 1, inserted);
        return key + 1;
    }

    void retime(ReelTiming timing) throws IOException {
        if (java.util.Arrays.equals(timing.ticks, timing.base)) return;
        int saved = position;
        var next = copy(data);
        for (int i = 0; i < size(); i++) next.frames.get(i).ticks = timing.ticks[i + 1] - timing.ticks[i];
        change(next, index(), timing.scale ? "scaleKeys" : "moveKeys");
        seek(saved);
    }

    public void transform(float[] values) throws IOException {
        if (data == null || !ReelPose.valid(values)) throw new IOException("Invalid frame transform");
        float[] before = pose(), after = values == null ? ReelPose.identity() : values;
        int first = 0;
        while (first < before.length && before[first] == after[first]) first++;
        if (first == before.length) return;
        String action = values == null ? "resetPose" : first < 3 ? "move" : first < 6 ? "rotate" : "scale";
        if (activePart != 0) {
            putKey(values, action);
            return;
        }
        var next = copy(data);
        int at = keyForEdit(next);
        next.frames.get(at).pose = ReelPose.stored(values);
        change(next, at, action);
    }

    public void insertKey() throws IOException {
        if (activePart != 0) {
            if (partMode() < 0) putKey(pose(), "insertKey");
            return;
        }
        if (data == null || position == start(index())) return;
        var next = copy(data);
        change(next, keyForEdit(next), "insertKey");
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

    public int historyIndex() {
        return past.size();
    }

    public int historySize() {
        return past.size() + future.size();
    }

    public String historyAction(int step) {
        if (step < 1 || step > historySize()) return null;
        boolean redo = step > past.size();
        int offset = redo ? step - past.size() - 1 : past.size() - step;
        for (var state : redo ? future : past) if (offset-- == 0) return state.action;
        return null;
    }

    public void step(boolean redo) throws IOException {
        if (!canStep(redo)) return;
        var from = redo ? future : past;
        var to = redo ? past : future;
        var state = from.getFirst();
        var restored = new ReelFiles(state.data);
        to.push(new State(data, position, state.action, activePart));
        from.pop();
        model = restored;
        data = restored.reel;
        activePart = state.part;
        seek(state.position);
        dirty = true;
    }

    private void change(Reel next, int frame, String action) throws IOException {
        var loaded = new ReelFiles(next);
        if (data != null) {
            past.push(new State(data, position, action, activePart));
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
        float[] transform = null;
        String label = null;
        if (size() > 0 && replace) {
            var old = next.frames.remove(at);
            length = old.ticks;
            mode = old.blend;
            transform = old.pose;
            label = old.label;
        }
        ReelFiles.append(world, next, x, y, z, length, selection);
        next.frames.add(at, next.frames.remove(next.frames.size() - 1));
        next.frames.get(at).blend = mode;
        next.frames.get(at).pose = transform;
        next.frames.get(at).label = label;
        change(next, at, replace ? "replace" : "capture");
    }

    // Patch only cells inside the editor mask. Published arrays may belong to multiple undo snapshots.
    static int[] patch(int[] before, boolean[] selection, int[] sampled) throws IOException {
        if (selection == null
                || selection.length != before.length
                || sampled != null && sampled.length != before.length) throw new IOException("Invalid frame mask");
        int[] cells = before.clone();
        for (int i = 0; i < cells.length; i++) if (selection[i]) cells[i] = sampled == null ? 0 : sampled[i];
        return cells;
    }

    public void patch(World world, int x, int y, int z, boolean[] selection, boolean remove) throws IOException {
        if (data == null || playing()) throw new IOException("Pause the recording first");
        var next = copy(data);
        int[] sampled = null;
        if (!remove) {
            // Use a scratch frame so replacing cells at the frame limit still works.
            var scratch = new Reel(data.w, data.h, data.d);
            scratch.palette.clear();
            scratch.palette.addAll(data.palette);
            ReelFiles.append(world, scratch, x, y, z, 1, selection);
            sampled = scratch.frames.get(0).cells;
            next.palette.clear();
            next.palette.addAll(scratch.palette);
        }
        int[] before = data.frames.get(visibleFrame()).cells;
        int[] cells = patch(before, selection, sampled);
        if (java.util.Arrays.equals(before, cells)) return;
        int key = keyForEdit(next);
        next.frames.get(key).cells = cells;
        change(next, key, remove ? "removeCells" : "updateCells");
    }

    public int blockCount() {
        return data == null ? 0 : blockCount(visibleFrame());
    }

    public String frameLabel(int frame) {
        var custom = data.frames.get(frame).label;
        return custom == null ? "Frame " + (frame + 1) : custom;
    }

    public void rename(int frame, String text) throws IOException {
        if (frame < 0 || frame >= size()) return;
        String label = text.trim();
        if (label.length() > 48 || label.chars().anyMatch(Character::isISOControl))
            throw new IOException("Invalid frame name");
        if (label.isEmpty()) label = null;
        if (java.util.Objects.equals(label, data.frames.get(frame).label)) return;
        var next = copy(data);
        next.frames.get(frame).label = label;
        change(next, frame, "rename");
    }

    public int blockCount(int frame) {
        int count = 0;
        for (int n : data.frames.get(frame).cells) if (n != 0) count++;
        return count;
    }

    // A recording owns a fixed, masked volume. A change creates a key, idle ticks extend the last key.
    public final class Recording {

        private final int x, y, z;
        private final boolean[] selection;
        private final World source;
        private long sampleTime, keyTime;
        private Reel current;
        private int key;

        private Recording(World world, int x, int y, int z, boolean[] mask) {
            source = world;
            this.x = x;
            this.y = y;
            this.z = z;
            selection = mask.clone();
            sampleTime = keyTime = world.getTotalWorldTime();
            current = data;
            key = index();
        }

        public boolean sample(World world, boolean stop) throws IOException {
            if (world == null || source != world || data != current || key != index() || playing())
                throw new IOException("Recording interrupted");
            long now = world.getTotalWorldTime();
            if (now == sampleTime && !stop) return false;
            sampleTime = now;
            int ticks = (int) Math.max(1, Math.min(Reel.MAX_TICKS, now - keyTime));
            var next = copy(current);
            if (!stop) {
                if (next.frames.size() >= Reel.MAX_FRAMES) throw new IOException("Frame limit reached");
                ReelFiles.append(world, next, x, y, z, 1, selection);
                var added = next.frames.remove(next.frames.size() - 1);
                if (java.util.Arrays.equals(added.cells, next.frames.get(key).cells)) return false;
                added.blend = next.defaultBlend;
                next.frames.add(key + 1, added);
            }
            next.frames.get(key).ticks = ticks;
            change(next, stop ? key : key + 1, "record");
            current = data;
            key = index();
            keyTime = now;
            return true;
        }
    }

    public Recording record(World world, int x, int y, int z, int w, int h, int d, boolean[] mask) throws IOException {
        capture(world, x, y, z, w, h, d, mask, false);
        return new Recording(world, x, y, z, mask);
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
        if (!data.tracks().isEmpty() && (first > 0 || last + 1 < size())) {
            int begin = start(first), end = start(last + 1);
            selected.parts = new ArrayList<>();
            for (var part : data.tracks()) {
                var keys = new ArrayList<ReelPart.Key>();
                if (!part.keyed(begin)) {
                    int a = part.find(begin) - 1;
                    if (a < 0) a = part.find(duration()) - 1;
                    keys.add(new ReelPart.Key(0, a < 0 ? 1 : part.keys.get(a).mode, part.sample(begin, duration())));
                }
                for (var k : part.keys)
                    if (k.tick >= begin && k.tick < end && keys.size() < ReelPart.KEYS)
                        keys.add(new ReelPart.Key(k.tick - begin, k.mode, k.pose));
                selected.parts.add(new ReelPart(part.name, part.cells, keys));
            }
        }
        clipboard = selected;
    }

    static Reel inserted(Reel target, int at, Reel source) throws IOException {
        var next = target == null ? new Reel(source.w, source.h, source.d) : copy(target);
        if (target == null) next.parts = source.parts;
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
            next.frames.add(at++, new Reel.Frame(frame.ticks, cells, frame.blend, frame.pose, frame.label));
        }
        return next;
    }

    public void pasteFrames() throws IOException {
        if (clipboard == null) return;
        int at = data == null ? 0 : index() + 1;
        change(inserted(data, at, clipboard), at, "paste");
    }

    public void range(int first, int last, int delta) throws IOException {
        if (first < 0 || first > last || last >= size()) return;
        if (delta == 0 && last - first + 1 == size()) throw new IOException("Keep at least one frame");
        int to = Math.max(0, Math.min(size() - (last - first + 1), first + delta));
        if (delta != 0 && to == first) return;
        var next = copy(data);
        var selected = new ArrayList<>(next.frames.subList(first, last + 1));
        next.frames.subList(first, last + 1).clear();
        if (delta != 0) {
            next.frames.addAll(to, selected);
            keepTimes(data, next);
        }
        change(next, Math.min(to, next.frames.size() - 1), delta < 0 ? "left" : delta > 0 ? "right" : "delete");
    }

    // Reordering changes what is shown at each key. Only a timing gesture
    // should move the key itself. A duplicate extends the loop by one slot.
    static void keepTimes(Reel before, Reel after) {
        for (int i = 0; i < before.frames.size(); i++) after.frames.get(i).ticks = before.frames.get(i).ticks;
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
            case "copy" -> {
                next.frames.add(
                        ++at, new Reel.Frame(frame.ticks, frame.cells, next.defaultBlend, frame.pose, frame.label));
                keepTimes(data, next);
                next.frames.get(size()).ticks = frame.ticks;
            }
            case "delete" -> {
                if (size() <= 1) return;
                next.frames.remove(at);
                at = Math.min(at, size() - 2);
            }
            case "left", "right" -> {
                int to = at + ("left".equals(command) ? -1 : 1);
                if (to < 0 || to >= size()) return;
                Collections.swap(next.frames, at, to);
                keepTimes(data, next);
                at = to;
            }
            default -> throw new IOException("Unknown frame operation");
        }
        change(next, at, "ticks".equals(command) ? "duration" : command);
    }
}

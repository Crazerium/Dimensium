/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/** Section lists are local to the anchor. Pure translations can reuse every compiled list. */
final class PlacementPreview {

    private final PreviewLod lod = new PreviewLod();
    private final PreviewFrustum frustum = new PreviewFrustum();
    private static final int MAX_LISTS = 2048;
    private static final int MAX_CACHED_CELLS = 524288;
    private final Map<Section, Integer> resident = new LinkedHashMap<>(64, .75f, true);
    private int cells;
    private List<Section> sections;
    private Object geometry;
    private long revision;
    private ChangeProposal raw, filtered;
    private String maskKey;
    private long nextCheck, selectionVersion;
    private World world;
    private java.util.Iterator<Map.Entry<Long, int[]>> checking;
    private ChangeProposal candidate, previous;
    private Vec3DInt previousOrigin;
    private boolean protectTiles;
    private boolean keepGroups;

    static final class Section {

        final int x, y, z;
        int[] coarse;
        float depth;
        final List<Vec3DInt> positions = new ArrayList<>();

        Section(Vec3DInt p) {
            x = p.x() & ~15;
            y = p.y() & ~15;
            z = p.z() & ~15;
        }
    }

    static List<Section> split(List<Vec3DInt> positions) {
        Map<Vec3DInt, Section> grid = new LinkedHashMap<>();
        for (var p : positions) {
            var key = Vec3DInt.from(p.x() >> 4, p.y() >> 4, p.z() >> 4);
            grid.computeIfAbsent(key, k -> new Section(p)).positions.add(p);
        }
        return new ArrayList<>(grid.values());
    }

    void retain(ChangeProposal preview) {
        if (preview == null || raw == null || raw.geometryKey() != preview.geometryKey()) {
            checking = null;
            candidate = null;
            raw = null;
            filtered = null;
            world = null;
        }
        if (preview == null && geometry != null) clear();
    }

    private void clear() {
        for (int id : resident.values()) GL11.glDeleteLists(id, 1);
        resident.clear();
        lod.clear();
        cells = 0;
        sections = null;
        geometry = null;
        previous = null;
        previousOrigin = null;
    }

    ChangeProposal visible(ChangeProposal input, World level, ToolMask mask) {
        return visible(input, level, mask, false);
    }

    ChangeProposal visible(ChangeProposal input, World level, ToolMask mask, boolean protect) {
        boolean masked = mask != null && mask.getRole().appliesToDestination();
        if (!masked && !protect) {
            raw = input;
            checking = null;
            filtered = candidate = null;
            world = null;
            return input;
        }
        String signature = masked ? mask.toMaskString() : "";
        var paste = ClipboardPlacementState.INSTANCE;
        boolean group = protect || (input == paste.preview && paste.allowPartial);
        long version = SelectionState.INSTANCE.renderVersion;
        long now = System.nanoTime();
        // The same mask can keep an individual row in strict mode and drop its entire group in partial mode.
        boolean reuse = raw != null
                && input.geometryKey() == raw.geometryKey()
                && level == world
                && filtered != null
                && group == keepGroups;
        boolean changed = !reuse
                || raw != input
                || protect != protectTiles
                || selectionVersion != version
                || !signature.equals(maskKey);
        if (changed || checking == null) {
            if (!changed && now < nextCheck) return filtered;
            if (!reuse) filtered = ChangeProposal.forPreview();
            else if (input != raw)
                filtered = filtered.translated(input.translationOffset().minus(raw.translationOffset()));
            checking = input.proposed.entrySet().iterator();
            candidate = filtered;
            world = level;
            raw = input;
            maskKey = signature;
            selectionVersion = version;
            protectTiles = protect;
            keepGroups = group;
        }
        // Masks read mutable world state on the client thread. Publish only complete passes.
        int visited = 0;
        while (checking.hasNext()) {
            var e = checking.next();
            var pos = ChangeProposal.unpackKey(e.getKey());
            boolean keep = !masked || mask.test(level, pos);
            if (keep && protect && level.blockExists(pos.x(), pos.y(), pos.z())) {
                var block = level.getBlock(pos.x(), pos.y(), pos.z());
                keep = !block.hasTileEntity(level.getBlockMetadata(pos.x(), pos.y(), pos.z()));
            }
            if (keep != filtered.proposed.containsKey(e.getKey())) {
                if (candidate == filtered) {
                    candidate = ChangeProposal.forPreview();
                    candidate.proposed.putAll(filtered.proposed);
                }
                if (keep) candidate.proposed.put(e.getKey(), e.getValue());
                else candidate.proposed.remove(e.getKey());
            }
            if ((++visited & 255) == 0 && input.proposed.size() > 4096 && System.nanoTime() - now >= 2500000L)
                return filtered;
        }
        if (group && candidate != filtered && candidate.proposed.size() < input.proposed.size()) {
            try {
                var groups = paste.groups();
                if (groups != null) {
                    groups.keepWhole(input, candidate);
                    if (filtered.proposed.equals(candidate.proposed)) candidate = filtered;
                }
            } catch (java.io.IOException | IllegalArgumentException invalid) {
                // Confirmation reports an invalid archive before sending any placements.
                candidate = ChangeProposal.forPreview();
            }
        }
        nextCheck = System.nanoTime() + 150000000L;
        checking = null;
        filtered = candidate;
        candidate = null;
        return filtered;
    }

    ChangeProposal displayed(ChangeProposal input) {
        return raw == input && filtered != null ? filtered : input;
    }

    static boolean cacheable(ChangeProposal proposal) {
        return geometry(proposal, Vec3DInt.ZERO) != null;
    }

    static List<Vec3DInt> geometry(ChangeProposal proposal, Vec3DInt origin) {
        var known = new HashMap<Integer, Boolean>();
        return geometry(
                proposal,
                origin,
                d -> known.computeIfAbsent(
                        (d[0] << 16) | (d[1] & 65535), k -> PreviewLayout.solid(Block.getBlockById(d[0]), d[1])),
                false);
    }

    static List<Vec3DInt> geometry(
            ChangeProposal proposal, Vec3DInt origin, java.util.function.Predicate<int[]> solid, boolean removals) {
        var opaque = new java.util.HashSet<Long>();
        int index = 0;
        for (var e : proposal.proposed.entrySet()) {
            if ((++index & 4095) == 0) PreviewLayout.check();
            int[] d = e.getValue();
            if (d[0] == 0) {
                if (!removals) return null;
                continue;
            }
            if ((d.length == 4 && d[3] == TileMaterial.RGB) || d.length == 2 && solid.test(d)) opaque.add(e.getKey());
        }
        return exposed(proposal, origin, opaque);
    }

    // Only called after checking that every occupied cell is an opaque full cube.
    static List<Vec3DInt> surface(ChangeProposal proposal, Vec3DInt origin) {
        return exposed(proposal, origin, proposal.proposed.keySet());
    }

    static List<Vec3DInt> exposed(ChangeProposal proposal, Vec3DInt origin, java.util.Set<Long> opaque) {
        var blocks = proposal.proposed;
        var positions = new ArrayList<Vec3DInt>(Math.min(65536, blocks.size()));
        for (long key : blocks.keySet()) {
            int y = ChangeProposal.unpackY(key);
            if (opaque.contains(key)
                    && y != 0
                    && y != 255
                    && opaque.contains(key + (1L << 34))
                    && opaque.contains(key - (1L << 34))
                    && opaque.contains(key + 1)
                    && opaque.contains(key - 1)
                    && opaque.contains(key + (1L << 26))
                    && opaque.contains(key - (1L << 26))) continue;
            positions.add(ChangeProposal.unpackKey(key).minus(origin));
        }
        return positions;
    }

    private static Vec3DInt corner(Section s) {
        return Vec3DInt.from(s.x, s.y, s.z);
    }

    // A block at a section edge may also change the connected faces on the other side.
    static java.util.Set<Vec3DInt> changed(
            ChangeProposal old, Vec3DInt oldOrigin, ChangeProposal next, Vec3DInt origin) {
        var dirty = new java.util.HashSet<Vec3DInt>();
        compare(old, oldOrigin, next, origin, dirty, false);
        compare(next, origin, old, oldOrigin, dirty, true);
        return dirty;
    }

    private static void compare(
            ChangeProposal a,
            Vec3DInt base,
            ChangeProposal b,
            Vec3DInt other,
            java.util.Set<Vec3DInt> dirty,
            boolean additions) {
        int index = 0;
        for (var entry : a.proposed.entrySet()) {
            if ((++index & 4095) == 0) PreviewLayout.check();
            var p = ChangeProposal.unpackKey(entry.getKey()).minus(base);
            var q = p.plus(other);
            int[] row = q.y() < 0 || q.y() > 255 ? null : b.proposed.get(ChangeProposal.packKey(q));
            if (row != null && (additions || java.util.Arrays.equals(row, entry.getValue()))) continue;
            for (int x = (p.x() - 1) & ~15; x <= p.x() + 1; x += 16)
                for (int y = (p.y() - 1) & ~15; y <= p.y() + 1; y += 16)
                    for (int z = (p.z() - 1) & ~15; z <= p.z() + 1; z += 16) dirty.add(Vec3DInt.from(x, y, z));
        }
    }

    private void update(ChangeProposal preview, Vec3DInt origin, long version, PreviewLayout layout) {
        if (layout != null && !layout.matches(preview, origin)) layout = null;
        if (revision != version || previous == null) clear();
        List<Section> next;
        if (layout != null) next = layout.sections;
        else {
            var known = new HashMap<Integer, Boolean>();
            next = split(geometry(
                    preview,
                    origin,
                    d -> known.computeIfAbsent(
                            (d[0] << 16) | (d[1] & 65535), k -> PreviewLayout.solid(Block.getBlockById(d[0]), d[1])),
                    true));
        }
        if (previous != null) {
            var dirty = layout != null && layout.compared(previous, previousOrigin)
                    ? layout.dirty
                    : changed(previous, previousOrigin, preview, origin);
            var reusable = new HashMap<Vec3DInt, Section>();
            for (var section : sections) if (!dirty.contains(corner(section))) reusable.put(corner(section), section);
            next.replaceAll(s -> reusable.getOrDefault(corner(s), s));
            var it = resident.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                if (reusable.containsKey(corner(e.getKey()))) continue;
                GL11.glDeleteLists(e.getValue(), 1);
                cells -= e.getKey().positions.size();
                it.remove();
            }
        }
        sections = next;
        geometry = preview.geometryKey();
        revision = version;
        previous = preview;
        previousOrigin = origin;
    }

    boolean draw(
            ChangeProposal preview,
            Vec3DInt origin,
            PreviewLayout layout,
            java.util.function.Consumer<List<Vec3DInt>> render) {
        long version = TileVisuals.INSTANCE.revision();
        if (geometry != preview.geometryKey() || version != revision) update(preview, origin, version, layout);
        if (sections == null) return false;
        frustum.capture();
        long deadline = System.nanoTime() + 4000000L;
        boolean built = false;
        var visible = new ArrayList<Section>();
        int count = 0;
        for (var s : sections)
            if (frustum.visible(s.x, s.y, s.z)) {
                s.depth = frustum.depth(s.x, s.y, s.z);
                visible.add(s);
                count += s.positions.size();
            }
        if (count > MAX_CACHED_CELLS || visible.size() > MAX_LISTS)
            visible.sort(java.util.Comparator.comparingDouble(s -> s.depth));
        var near = new ArrayList<Section>();
        var far = new ArrayList<Section>();
        int height = net.minecraft.client.Minecraft.getMinecraft().displayHeight;
        int selected = 0;
        for (var s : visible) {
            if (frustum.distant(s.depth, height)
                    || selected + s.positions.size() > MAX_CACHED_CELLS
                    || near.size() >= MAX_LISTS) {
                far.add(s);
                continue;
            }
            selected += s.positions.size();
            near.add(s);
            resident.get(s);
        }
        for (var s : near) {
            Integer loaded = resident.get(s);
            if (loaded != null) {
                GL11.glCallList(loaded);
                continue;
            }
            if (!DimensiumConfig.immediatePreviews && built && System.nanoTime() >= deadline) continue;
            while (cells + s.positions.size() > MAX_CACHED_CELLS || resident.size() >= MAX_LISTS) {
                var it = resident.entrySet().iterator();
                var victim = it.next();
                GL11.glDeleteLists(victim.getValue(), 1);
                cells -= victim.getKey().positions.size();
                it.remove();
            }
            int id = GL11.glGenLists(1);
            if (id == 0) {
                render.accept(s.positions);
                continue;
            }
            boolean complete = false;
            GL11.glNewList(id, GL11.GL_COMPILE);
            try {
                render.accept(s.positions);
                complete = true;
            } finally {
                GL11.glEndList();
                if (!complete) GL11.glDeleteLists(id, 1);
            }
            resident.put(s, id);
            cells += s.positions.size();
            built = true;
            GL11.glCallList(id);
        }
        lod.draw(far);
        return true;
    }
}

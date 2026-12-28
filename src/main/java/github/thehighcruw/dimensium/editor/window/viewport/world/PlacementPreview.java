/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/** Section lists are local to the anchor. Pure translations can reuse every compiled list. */
final class PlacementPreview {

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

    static final class Section {

        final int x, y, z;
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
            raw = null;
            filtered = null;
            world = null;
        }
        if (preview == null && geometry != null) clear();
    }

    private void clear() {
        for (int id : resident.values()) GL11.glDeleteLists(id, 1);
        resident.clear();
        cells = 0;
        sections = null;
        geometry = null;
    }

    ChangeProposal visible(ChangeProposal input, World level, ToolMask mask) {
        if (mask == null || !mask.getRole().appliesToDestination()) {
            raw = input;
            filtered = null;
            world = null;
            return input;
        }
        String signature = mask.toMaskString();
        long version = SelectionState.INSTANCE.renderVersion;
        long now = System.nanoTime();
        boolean same = raw != null && input.geometryKey() == raw.geometryKey() && level == world && filtered != null;
        if (same && input == raw && selectionVersion == version && signature.equals(maskKey) && now < nextCheck)
            return filtered;
        // Recheck mutable world conditions even with a stationary gizmo. Allocate only on a change.
        if (same && input != raw)
            filtered = filtered.translated(input.translationOffset().minus(raw.translationOffset()));
        ChangeProposal next = same ? filtered : ChangeProposal.forPreview();
        for (var e : input.proposed.entrySet()) {
            boolean keep = mask.test(level, ChangeProposal.unpackKey(e.getKey()));
            if (same && keep == filtered.proposed.containsKey(e.getKey())) continue;
            if (same && next == filtered) {
                next = ChangeProposal.forPreview();
                next.proposed.putAll(filtered.proposed);
            }
            if (keep) next.proposed.put(e.getKey(), e.getValue());
            else if (same) next.proposed.remove(e.getKey());
        }
        world = level;
        raw = input;
        maskKey = signature;
        selectionVersion = version;
        nextCheck = now + 150000000L;
        return filtered = next;
    }

    ChangeProposal displayed(ChangeProposal input) {
        return raw == input && filtered != null ? filtered : input;
    }

    static boolean cacheable(ChangeProposal proposal) {
        return geometry(proposal, Vec3DInt.ZERO) != null;
    }

    static List<Vec3DInt> geometry(ChangeProposal proposal, Vec3DInt origin) {
        if (solid(proposal)) return surface(proposal, origin);
        var positions = new ArrayList<Vec3DInt>(proposal.proposed.size());
        for (var entry : proposal.proposed.entrySet()) {
            if (entry.getValue()[0] == 0) return null;
            positions.add(ChangeProposal.unpackKey(entry.getKey()).minus(origin));
        }
        return positions;
    }

    private static boolean solid(ChangeProposal proposal) {
        for (var data : proposal.proposed.values()) {
            if (data[0] == 0) return false;
            if (data.length == 4 && data[3] == TileMaterial.RGB) continue;
            if (data.length != 2) return false;
            Block block = Block.getBlockById(data[0]);
            if (block == null || block.getRenderType() != 0 || !block.isOpaqueCube() || block.hasTileEntity(data[1]))
                return false;
        }
        return true;
    }

    // Only called after checking that every occupied cell is an opaque full cube.
    static List<Vec3DInt> surface(ChangeProposal proposal, Vec3DInt origin) {
        var blocks = proposal.proposed;
        var positions = new ArrayList<Vec3DInt>(Math.min(65536, blocks.size()));
        for (long key : blocks.keySet()) {
            int y = ChangeProposal.unpackY(key);
            if (y != 0
                    && y != 255
                    && blocks.containsKey(key + (1L << 34))
                    && blocks.containsKey(key - (1L << 34))
                    && blocks.containsKey(key + 1)
                    && blocks.containsKey(key - 1)
                    && blocks.containsKey(key + (1L << 26))
                    && blocks.containsKey(key - (1L << 26))) continue;
            positions.add(ChangeProposal.unpackKey(key).minus(origin));
        }
        return positions;
    }

    boolean draw(ChangeProposal preview, Vec3DInt origin, java.util.function.Consumer<List<Vec3DInt>> render) {
        long version = TileVisuals.INSTANCE.revision();
        if (geometry != preview.geometryKey() || version != revision) {
            clear();
            geometry = preview.geometryKey();
            revision = version;
            var positions = geometry(preview, origin);
            if (positions != null) sections = split(positions);
        }
        if (sections == null) return false;
        frustum.capture();
        long deadline = System.nanoTime() + 4000000L;
        boolean built = false;
        for (var section : sections) {
            if (!frustum.visible(section.x, section.y, section.z)) continue;
            resident.get(section); // Mark visible sections as recent before allocating more lists.
        }
        // Keep visible sections resident. Overflow is drawn directly to avoid cycling or starving a section.
        int visibleCells = 0, visibleLists = 0;
        for (var s : sections) {
            if (!frustum.visible(s.x, s.y, s.z)) continue;
            visibleCells += s.positions.size();
            visibleLists++;
            Integer loaded = resident.get(s);
            if (loaded != null) {
                GL11.glCallList(loaded);
                continue;
            }
            if (visibleCells > MAX_CACHED_CELLS || visibleLists > MAX_LISTS) {
                render.accept(s.positions);
                continue;
            }
            if (built && System.nanoTime() >= deadline) continue;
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
        return true;
    }
}

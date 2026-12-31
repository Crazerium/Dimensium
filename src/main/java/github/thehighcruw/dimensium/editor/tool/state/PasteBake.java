/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TilePlacement;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.window.viewport.world.PreviewLayout;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;

/** Immutable input snapshot. Only the client thread accesses the registry and the live tile cache. */
final class PasteBake {

    static final class Source {

        final Map<Long, int[]> lookup;
        final java.util.Set<Integer> solids = new java.util.HashSet<>();
        final Map<Integer, Block> blocks = new HashMap<>();
        final java.util.Set<Integer> linked = new java.util.HashSet<>();
        final List<ClipboardBlock> tiles = new ArrayList<>();
        final List<ClipboardBlock> offsets;
        final Vec3DInt size;
        final long revision = TileVisuals.INSTANCE.revision();

        Source(List<ClipboardBlock> input, Vec3DInt size) {
            this.size = size;
            offsets = new ArrayList<>(input);
            lookup = new HashMap<>(input.size());
            var checked = new java.util.HashSet<Integer>();
            for (var item : offsets) {
                var block = Block.getBlockFromName(item.registryName());
                if (block == null) continue;
                int id = Block.getIdFromBlock(block);
                blocks.putIfAbsent(id, block);
                int key = (id << 16) | (item.meta() & 65535);
                if (input.size() > 4096
                        && item.handle() == 0
                        && item.kind() == 0
                        && checked.add(key)
                        && PreviewLayout.solid(block, item.meta())) solids.add(key);
                lookup.put(SelectionState.clipboardKey(item.offset()), item.blockData(id));
                if (item.handle() > 0) {
                    tiles.add(item);
                    if (TileVisuals.INSTANCE.linked(item.handle())) linked.add(item.handle());
                }
            }
        }
    }

    PreviewLayout layout;
    final Source source;
    final Vec3DInt anchor, clipDim;
    final Vec3DFloat scale, rot;
    final boolean worldScale;
    final ChangeProposal p = ChangeProposal.forPreview();
    boolean outsideWorld;
    int bottomOffset = Integer.MAX_VALUE, topOffset = Integer.MIN_VALUE;

    PasteBake(Source source, Vec3DInt anchor, Vec3DFloat scale, Vec3DFloat rot) {
        this(source, anchor, scale, rot, false);
    }

    PasteBake(Source source, Vec3DInt anchor, Vec3DFloat scale, Vec3DFloat rot, boolean worldScale) {
        this.worldScale = worldScale;
        this.source = source;
        this.anchor = anchor;
        this.scale = scale;
        this.rot = rot;
        clipDim = source.size;
    }

    PasteBake build() {
        var offsets = source.offsets;
        if (rot.equals(Vec3DFloat.ZERO) && scale.equals(Vec3DFloat.ONE)) {
            for (var o : offsets) {
                var data = source.lookup.get(SelectionState.clipboardKey(o.offset()));
                if (data != null) addBlock(p, anchor.plus(o.offset()), data);
            }
            return this;
        }
        Mat3DFloat R = rot.equals(Vec3DFloat.ZERO) ? null : ShapeMath.buildRotationMatrix(rot.x(), rot.y(), rot.z());
        int scaledW = Math.max(1, Math.round(clipDim.x() * Math.abs(scale.x())));
        int scaledH = Math.max(1, Math.round(clipDim.y() * Math.abs(scale.y())));
        int scaledD = Math.max(1, Math.round(clipDim.z() * Math.abs(scale.z())));
        Vec3DFloat scaledCenter = Vec3DFloat.from(scaledW, scaledH, scaledD).divide(2f);

        var orientation = TileTransform.orientation(R, scale, worldScale);
        var signs = worldScale ? scale.abs() : scale;
        int code = TileTransform.placement(orientation, signs);
        var singles = new TilePlacement(code, scale, source.linked::contains);
        new PasteSampling(clipDim, scale, scaledCenter, R, worldScale).sample(offsets, (x, y, z, key) -> {
            int[] data = source.lookup.get(key);
            if (data == null || data.length == 3 && singles.unique(data[2])) return;
            if (data.length == 4 && data[3] == TileMaterial.EMPTY_FIXTURE)
                data = TileMaterial.orientFixture(data, code, source.blocks.get(data[0]));
            if (orientation != null && data.length == 2) {
                int meta = BlockMetaRotator.rotateOrKeep(source.blocks.get(data[0]), data[1], orientation);
                if (meta != data[1]) data = new int[] {data[0], meta};
            }
            addBlock(p, Vec3DInt.from(anchor.x() + x, anchor.y() + y, anchor.z() + z), data);
        });
        var centers = new ArrayList<Vec3DFloat>();
        var tiles = new ArrayList<int[]>();
        for (var item : source.tiles) {
            if (!singles.unique(item.handle())) continue;
            var data = source.lookup.get(SelectionState.clipboardKey(item.offset()));
            if (data == null) continue;
            var local = item.offset()
                    .toFloat()
                    .plus(.5f)
                    .minus(clipDim.toFloat().times(.5f))
                    .times(worldScale ? Vec3DFloat.ONE : scale);
            var rotated = R == null ? local : R.mul(local);
            var center = anchor.toFloat().plus(scaledCenter).plus(worldScale ? rotated.times(scale) : rotated);
            centers.add(center);
            tiles.add(data);
        }
        var assigned = singles.assign(centers, q -> p.proposed.containsKey(ChangeProposal.packKey(q)));
        for (int i = 0; i < assigned.length; i++) {
            int[] data = tiles.get(i);
            var pos = assigned[i];
            if (pos == null) {
                outsideWorld = true;
                continue;
            }
            addBlock(p, pos, new int[] {data[0], data[1], data[2], TileTransform.precise(orientation, signs)});
        }
        if (code != 0)
            p.proposed.replaceAll((k, data) -> data.length == 3 ? new int[] {data[0], data[1], data[2], code} : data);
        return this;
    }

    private void addBlock(ChangeProposal proposal, Vec3DInt pos, int[] data) {
        if ((proposal.proposed.size() & 4095) == 0 && Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.CancellationException();
        bottomOffset = Math.min(bottomOffset, pos.y() - anchor.y());
        topOffset = Math.max(topOffset, pos.y() - anchor.y());
        // ChangeProposal packs Y into eight bits. Reject overflow before it can wrap to the other end of the world.
        if (pos.y() < 0 || pos.y() > 255) {
            outsideWorld = true;
            return;
        }
        proposal.proposed.put(ChangeProposal.packKey(pos), data);
    }
}

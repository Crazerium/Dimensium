/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.List;
import java.util.Set;
import net.minecraft.block.Block;

/** Immutable input to the GL cache. Only the client thread looks up block properties. */
public final class PreviewLayout {

    final List<PlacementPreview.Section> sections;
    final Set<Vec3DInt> dirty;
    private final Object geometry;
    private final java.lang.ref.WeakReference<Object> prior;
    private final Vec3DInt origin, previous;

    public static boolean solid(Block block, int meta) {
        return block != null && block.isOpaqueCube() && !block.hasTileEntity(meta) && block.getRenderType() == 0;
    }

    static void check() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
    }

    public PreviewLayout(ChangeProposal next, Vec3DInt at, ChangeProposal old, Vec3DInt base, Set<Integer> solids) {
        geometry = next.geometryKey();
        origin = at.minus(next.translationOffset());
        previous = old == null ? base : base.minus(old.translationOffset());
        prior = new java.lang.ref.WeakReference<>(old == null ? null : old.geometryKey());
        var positions = PlacementPreview.geometry(next, at, d -> solids.contains((d[0] << 16) | (d[1] & 65535)), true);
        check();
        sections = PlacementPreview.split(positions);
        check();
        dirty = old == null ? java.util.Collections.emptySet() : PlacementPreview.changed(old, base, next, at);
    }

    boolean matches(ChangeProposal next, Vec3DInt at) {
        return geometry == next.geometryKey() && origin.equals(at.minus(next.translationOffset()));
    }

    boolean compared(ChangeProposal old, Vec3DInt at) {
        return prior.get() == old.geometryKey() && previous.equals(at.minus(old.translationOffset()));
    }
}

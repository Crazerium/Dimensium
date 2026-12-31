/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import java.util.ArrayList;
import java.util.List;

/** Small immutable snapshots. Keep the blueprint data shared, and the per-entry options independent. */
public final class StampHistory {

    private static final int LIMIT = 32;
    private final List<Snapshot> frames = new ArrayList<>();
    private int cursor;

    private static final class Snapshot {

        final StampToolState state = new StampToolState();
        final BrushState brush = new BrushState();
        final String label;

        Snapshot(StampToolState source, BrushState sourceBrush, String label) {
            state.copyFrom(source);
            copyBrush(brush, sourceBrush);
            this.label = label;
        }

        String change(StampToolState other, BrushState b) {
            if (brush.brushRadius != b.brushRadius) return "dimensium.stamp.radius";
            if (brush.brushShape != b.brushShape || brush.brushHeight != b.brushHeight || brush.hollow != b.hollow)
                return "dimensium.preview.settings";
            if (state.toolSeed != other.toolSeed) return "dimensium.stamp.reseed";
            if (state.baseChance != other.baseChance) return "dimensium.stamp.base_chance";
            if (state.minSpacingPct != other.minSpacingPct) return "dimensium.stamp.min_spacing";
            if (state.scatter != other.scatter) return "dimensium.stamp.scatter";
            if (state.flipsEnabled != other.flipsEnabled
                    || state.randomXFlip != other.randomXFlip
                    || state.randomYFlip != other.randomYFlip
                    || state.randomZFlip != other.randomZFlip) return "dimensium.stamp.flip";
            if (state.randomYaw != other.randomYaw) return "dimensium.stamp.random_yaw";
            if (state.allowPartial != other.allowPartial) return "dimensium.stamp.partial";
            if (state.keepExisting != other.keepExisting) return "dimensium.stamp.keep_existing";
            String entries = "dimensium.ui.section.stamp.blueprints";
            if (state.blueprints.size() != other.blueprints.size()) return entries;
            for (int i = 0; i < state.blueprints.size(); i++) {
                var a = state.blueprints.get(i);
                var c = other.blueprints.get(i);
                if (a.blueprint != c.blueprint
                        || a.pipeline != c.pipeline
                        || !java.util.Objects.equals(a.usageName, c.usageName)) return entries;
                if (a.chance != c.chance) return "dimensium.stamp.entry.chance";
                if (a.offsetY != c.offsetY) return "dimensium.stamp.entry.offset_y";
            }
            return state.options.difference(other.options);
        }
    }

    private static void copyBrush(BrushState dest, BrushState source) {
        dest.brushRadius = source.brushRadius;
        dest.brushShape = source.brushShape;
        dest.brushHeight = source.brushHeight;
        dest.hollow = source.hollow;
    }

    boolean remember(StampToolState next, BrushState brush) {
        String label = frames.isEmpty() ? null : frames.get(cursor).change(next, brush);
        if (label == null && !frames.isEmpty()) return false;
        if (cursor + 1 < frames.size())
            frames.subList(cursor + 1, frames.size()).clear();
        frames.add(new Snapshot(next, brush, label));
        if (frames.size() > LIMIT + 1) frames.remove(0);
        cursor = frames.size() - 1;
        return label != null;
    }

    void clear() {
        frames.clear();
        cursor = 0;
    }

    StampHistory copy() {
        var snapshot = new StampHistory();
        snapshot.frames.addAll(frames);
        snapshot.cursor = cursor;
        return snapshot;
    }

    void restore(StampHistory saved, StampToolState state, BrushState brush) {
        clear();
        frames.addAll(saved.frames);
        cursor = saved.cursor;
        if (!frames.isEmpty()) apply(state, brush);
    }

    private void apply(StampToolState state, BrushState brush) {
        var snapshot = frames.get(cursor);
        state.copyFrom(snapshot.state);
        copyBrush(brush, snapshot.brush);
    }

    boolean step(boolean forward, StampToolState state, BrushState brush) {
        if (!hasStep(forward)) return false;
        cursor += forward ? 1 : -1;
        apply(state, brush);
        return true;
    }

    public int index() {
        return cursor;
    }

    public int steps() {
        return Math.max(0, frames.size() - 1);
    }

    public boolean hasStep(boolean forward) {
        return forward ? cursor < steps() : cursor > 0;
    }

    public String stepName(int i) {
        return i > 0 && i <= steps() ? I18n.format(frames.get(i).label) : null;
    }

    public long historyBytes() {
        long sum = 0;
        for (var s : frames) sum += 384 + 48L * s.state.blueprints.size();
        return sum;
    }
}

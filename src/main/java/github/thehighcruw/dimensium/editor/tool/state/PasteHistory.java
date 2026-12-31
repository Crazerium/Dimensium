/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import java.util.ArrayList;
import java.util.List;

/** Stores only transforms. The clipboard itself is shared across the whole preview. */
public final class PasteHistory {

    private static final int LIMIT = 128;

    @Desugar
    public record Pose(
            Vec3DFloat position, Vec3DFloat rotation, Vec3DFloat scale, List<Vec3DFloat> corners, boolean worldScale) {

        public Pose(Vec3DFloat position, Vec3DFloat rotation, Vec3DFloat scale, List<Vec3DFloat> corners) {
            this(position, rotation, scale, corners, false);
        }

        public Pose(Vec3DFloat position, Vec3DFloat rotation, Vec3DFloat scale) {
            this(position, rotation, scale, java.util.Collections.emptyList());
        }
    }

    private final List<Pose> poses = new ArrayList<>();
    private int step;

    public int current() {
        return step;
    }

    public int steps() {
        return Math.max(0, poses.size() - 1);
    }

    public String action(int index) {
        if (index < 1 || index >= poses.size()) return null;
        Pose from = poses.get(index - 1), to = poses.get(index);
        if (!from.rotation.equals(to.rotation)) return "rotate";
        if (!from.corners.equals(to.corners)) return "deform";
        if (from.worldScale != to.worldScale || !from.scale.equals(to.scale)) return "scale";
        return "move";
    }

    public void recordPose(Pose pose) {
        if (!poses.isEmpty() && pose.equals(poses.get(step))) return;
        if (poses.size() > step + 1) poses.subList(step + 1, poses.size()).clear();
        poses.add(pose);
        if (poses.size() > LIMIT + 1) poses.remove(0);
        step = poses.size() - 1;
    }

    public Pose changeStep(int delta) {
        if (step + delta < 0 || step + delta >= poses.size()) return null;
        step += delta;
        return poses.get(step);
    }

    public void clear() {
        poses.clear();
        step = 0;
    }
}

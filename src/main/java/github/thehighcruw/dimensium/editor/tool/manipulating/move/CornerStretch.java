/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import github.thehighcruw.dimensium.editor.window.viewport.world.ViewPlaneGizmo;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.entity.EntityLivingBase;

/** Scale a bounding box in its local frame while keeping the opposite corner stationary. */
public final class CornerStretch {

    public boolean enabled, free, edges;
    java.util.List<Vec3DFloat> offsets = java.util.Collections.emptyList();
    private java.util.List<Vec3DFloat> original;
    private Vec3DFloat factors;
    private boolean edgeDrag;
    private int count = 8;

    public boolean deformed() {
        return !offsets.isEmpty();
    }

    public void clear(MoveToolState move) {
        offsets = java.util.Collections.emptyList();
        move.invalidateGhost();
        move.recordPose();
    }

    void deformedBounds(
            Vec3DFloat center, Mat3DFloat rotation, Vec3DFloat offset, Vec3DFloat size, Vec3DFloat worldFactors) {
        if (!dragging()) {
            axes = rotation;
            dimensions = size;
            factors = worldFactors;
            count = edges ? 12 : 8;
        }
        var vertices = new Vec3DFloat[8];
        for (int i = 0; i < 8; i++) {
            var local = sign(i).times(.5f);
            if (deformed()) local = local.plus(offsets.get(i));
            vertices[i] =
                    center.plus(rotation.mul(offset.plus(local.times(size))).times(worldFactors));
        }
        for (int i = 0; i < 8; i++) verticesForMeasurement[i] = vertices[i].toDouble();
        for (int i = 0; i < count; i++) {
            var p = count == 8
                    ? vertices[i]
                    : vertices[MoveCage.edgeStart(i)]
                            .plus(vertices[MoveCage.edgeEnd(i)])
                            .times(.5f);
            corners[i] = p.toDouble();
        }
    }

    private final ViewPlaneGizmo[] handles = new ViewPlaneGizmo[12];
    private final Vec3DDouble[] verticesForMeasurement = new Vec3DDouble[8];

    private static int firstVertex(int axis, int index) {
        return (index & 1) << ((axis + 1) % 3) | (index >> 1) << ((axis + 2) % 3);
    }

    public double edgeLength(int axis, int index) {
        int i = firstVertex(axis, index);
        var left = verticesForMeasurement[i];
        return left == null
                ? 0
                : verticesForMeasurement[i | (1 << axis)].minus(left).length();
    }

    public Vec3DDouble edgeCenter(int axis, int index) {
        int i = firstVertex(axis, index);
        var left = verticesForMeasurement[i];
        if (left == null) return null;
        return left.plus(verticesForMeasurement[i | (1 << axis)]).times(.5);
    }

    private final Vec3DDouble[] corners = new Vec3DDouble[12];
    private Vec3DFloat dimensions, baseScale, baseDelta;
    private Mat3DFloat axes;
    private int held = -1;

    public CornerStretch() {
        for (int i = 0; i < handles.length; i++) handles[i] = new ViewPlaneGizmo();
    }

    public boolean dragging() {
        return held >= 0;
    }

    public void end() {
        for (var handle : handles) handle.reset();
        held = -1;
    }

    void bounds(Vec3DFloat center, Mat3DFloat rotation, Vec3DFloat offset, Vec3DFloat halfSize, Vec3DFloat size) {
        if (!dragging()) {
            axes = rotation;
            dimensions = size;
            count = 8;
        }
        for (int i = 0; i < 8; i++)
            verticesForMeasurement[i] = corners[i] = center.plus(rotation.mul(offset.plus(halfSize.times(sign(i)))))
                    .toDouble();
    }

    static Vec3DFloat span(Mat3DFloat m, Vec3DFloat size) {
        var x = m.mul(Vec3DFloat.from(size.x(), 0, 0)).abs();
        var y = m.mul(Vec3DFloat.from(0, size.y(), 0)).abs();
        var z = m.mul(Vec3DFloat.from(0, 0, size.z())).abs();
        return x.plus(y).plus(z);
    }

    private static Vec3DFloat sign(int i) {
        return Vec3DFloat.from((i & 1) == 0 ? -1 : 1, (i & 2) == 0 ? -1 : 1, (i & 4) == 0 ? -1 : 1);
    }

    private boolean available(MoveToolState move) {
        return enabled && !move.command.handles() && corners[0] != null;
    }

    public void render(MoveToolState move, Vec3DDouble camera) {
        if (!available(move)) return;
        for (int i = 0; i < count; i++) handles[i].render(corners[i], camera);
    }

    public boolean begin(MoveToolState move, int x, int y, EntityLivingBase eye) {
        if (!available(move)) return false;
        int closest = -1;
        double distance = Double.POSITIVE_INFINITY;
        var origin = Vec3DDouble.from(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ);
        for (int i = 0; i < count; i++) {
            handles[i].updateHover(x, y, eye, corners[i]);
            double d = corners[i].minus(origin).lengthSq();
            if (handles[i].hovered && d < distance) {
                closest = i;
                distance = d;
            }
        }
        if (closest < 0) return false;
        held = closest;
        original = offsets;
        edgeDrag = count == 12;
        baseScale = move.scale;
        baseDelta = move.delta;
        handles[held].startDrag(x, y, eye, corners[held], Vec3DDouble.ZERO);
        return true;
    }

    static Vec3DFloat resize(Vec3DFloat size, Vec3DFloat change, int corner) {
        return size.plus(change.times(sign(corner))).round().max(Vec3DInt.ONE).toFloat();
    }

    public void update(MoveToolState move, int x, int y) {
        if (!dragging()) return;
        var change = handles[held].updateDrag(x, y);
        if (change == null) return;
        if (free || !original.isEmpty()) {
            var offset =
                    axes.mulTranspose(change.toFloat().divide(factors)).round().toFloat();
            if (offset.abs().max() > 4096) return;
            var next = MoveCage.stretch(original, held, edgeDrag, offset.divide(dimensions));
            if (!next.equals(offsets)) {
                offsets = next;
                move.invalidateGhost();
            }
            return;
        }
        var prev = dimensions.times(baseScale.abs()).round().max(Vec3DInt.ONE).toFloat();
        var next = resize(prev, axes.mulTranspose(change.toFloat()), held);
        if (next.max() > 4096 || next.x() * next.y() * next.z() > 16777216) return;
        var s = next.divide(dimensions);
        move.scale = Vec3DFloat.from(
                Math.copySign(s.x(), baseScale.x()),
                Math.copySign(s.y(), baseScale.y()),
                Math.copySign(s.z(), baseScale.z()));
        move.delta = baseDelta.plus(axes.mul(next.minus(prev).times(sign(held)).times(.5f)));
    }
}

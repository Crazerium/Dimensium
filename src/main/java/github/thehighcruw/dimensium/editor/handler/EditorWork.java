/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.TileSources;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

/** Cooperative client-side work. Only the client thread touches the world and live selection. */
public final class EditorWork {

    private static volatile EditorWork current;
    private static final long SLICE_NS = 3_000_000L;
    private final BooleanSupplier valid;
    private final BooleanSupplier ready;
    private final IntConsumer visit;
    private final Runnable finish;
    private Runnable after;

    public static void afterSuccess(Runnable action) {
        var task = current;
        if (task == null) action.run();
        else task.after = action;
    }

    private final Runnable abort;
    private final int total;
    private int processed;
    private int batchSize;

    private EditorWork(
            int total,
            BooleanSupplier valid,
            BooleanSupplier ready,
            IntConsumer visit,
            Runnable finish,
            Runnable abort) {
        this.ready = ready;
        this.batchSize = ready == null ? 256 : 8;
        this.total = total;
        this.valid = valid;
        this.visit = visit;
        this.finish = finish;
        this.abort = abort;
    }

    public static boolean active() {
        return current != null;
    }

    public static void start(int total, BooleanSupplier valid, IntConsumer visit, Runnable finish, Runnable abort) {
        startPaced(total, valid, null, visit, finish, abort);
    }

    /** A producer can yield its slice while a previous batch is still being written. */
    public static void startPaced(
            int total,
            BooleanSupplier valid,
            BooleanSupplier ready,
            IntConsumer visit,
            Runnable finish,
            Runnable abort) {
        if (active() || total <= 0) return;
        current = new EditorWork(total, valid, ready, visit, finish, abort);
        advance();
    }

    /** The ready callback is evaluated before each individual sample. */
    public static void sample(
            int total,
            BooleanSupplier valid,
            BooleanSupplier ready,
            IntConsumer visit,
            Runnable finish,
            Runnable abort) {
        if (active() || total <= 0) return;
        current = new EditorWork(total, valid, ready, visit, finish, abort);
        current.batchSize = 1;
        advance();
    }

    public static float fraction() {
        var task = current;
        return task == null || task.total <= 0 ? 0 : (float) task.processed / task.total;
    }

    public static String progress() {
        EditorWork task = current;
        return task == null ? "" : task.processed + " / " + task.total;
    }

    public static void cancel() {
        EditorWork task = current;
        current = null;
        if (task != null) task.abort.run();
    }

    public static void advance() {
        EditorWork task = current;
        if (task == null) return;
        if (!task.valid.getAsBoolean()) {
            cancel();
            return;
        }
        long start = System.nanoTime();
        do {
            if (task.ready != null && !task.ready.getAsBoolean()) return;
            int end = Math.min(task.total, task.processed + task.batchSize);
            while (task.processed < end && current == task) task.visit.accept(task.processed++);
            if (task.processed == task.total) {
                if (current != task) return;
                if (task.valid.getAsBoolean()) {
                    current = null;
                    task.finish.run();
                    if (task.after != null && current == null) task.after.run();
                } else cancel();
                return;
            }
        } while (current == task && System.nanoTime() - start < SLICE_NS);
    }

    /** Build large world-dependent edits in cancellable slices, preserving a single undo entry. */
    public static void place(int total, IntFunction<int[]> operation, String action) {
        place(total, operation, action, null);
    }

    public static void place(
            int total,
            IntFunction<int[]> operation,
            String action,
            java.util.function.BiConsumer<Integer, List<int[]>> onApplied) {
        place(total, operation, action, onApplied, null);
    }

    public static void place(
            int total,
            IntFunction<int[]> operation,
            String action,
            java.util.function.BiConsumer<Integer, List<int[]>> onApplied,
            TileSources sources) {
        World world = Minecraft.getMinecraft().theWorld;
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        boolean filter = mask != null && mask.getRole().appliesToDestination();
        List<int[]> result = new ArrayList<>();
        start(
                total,
                () -> world != null && world == Minecraft.getMinecraft().theWorld,
                i -> {
                    int[] op = operation.apply(i);
                    if (op == null) return;
                    if (!filter || mask.test(world, Vec3DInt.from(op[0], op[1], op[2]))) result.add(op);
                },
                () -> {
                    if (sources != null && !result.isEmpty()) sources.request();
                    BlockSender.sendChunkedLazy(() -> result, action, onApplied);
                },
                result::clear);
    }

    public static void distort(SelectionState sel, float scale, long seed, Vec3DFloat distance) {
        long version = sel.renderVersion;
        Iterator<Long> source = sel.getSelectedBlocks().iterator();
        Set<Long> result = new HashSet<>();
        float inverse = scale > 0 ? 1f / scale : 1f;
        start(
                sel.size(),
                () -> version == sel.renderVersion,
                ignored -> {
                    Vec3DInt warped = SelectionTransforms.warpPosition(
                            SelectionState.unpack(source.next()),
                            inverse,
                            seed,
                            distance.x(),
                            distance.y(),
                            distance.z());
                    if (warped.y() >= 0 && warped.y() < 256) result.add(SelectionState.pack(warped));
                },
                () -> sel.applyOp(result, BooleanOp.REPLACE),
                () -> {});
    }
}

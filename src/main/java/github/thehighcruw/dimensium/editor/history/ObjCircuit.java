/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntityComparator;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Export only the selected circuit and its immediate supports. No world coordinates or tile payloads. */
final class ObjCircuit {

    private static final int MAX_NODES = 4096;

    private static final class Node {

        final int[] pos;
        final String kind;
        final int meta, level;
        String label;
        List<int[]> events;

        Node(Vec3DInt p, String kind, int meta, int level) {
            pos = new int[] {p.x(), p.y(), p.z()};
            this.kind = kind;
            this.meta = meta;
            this.level = level;
            if (kind.equals("source")) events = new ArrayList<>();
        }
    }

    private final transient Map<Vec3DInt, Node> cells = new LinkedHashMap<>();
    private final transient List<Runnable> sensors = new ArrayList<>();
    private transient int time;
    private final int ticks;
    private final List<Node> nodes = new ArrayList<>();
    private boolean enabled = true;
    private String warning;

    ObjCircuit(int length) {
        ticks = length == 0 ? 200 : length;
    }

    private static String kind(Block b) {
        if (b == Blocks.redstone_wire) return "wire";
        if (b == Blocks.redstone_block) return "constant";
        if (b == Blocks.redstone_lamp || b == Blocks.lit_redstone_lamp) return "lamp";
        if (b == Blocks.redstone_torch || b == Blocks.unlit_redstone_torch) return "torch";
        if (b == Blocks.powered_repeater || b == Blocks.unpowered_repeater) return "repeater";
        if (b == Blocks.powered_comparator || b == Blocks.unpowered_comparator) return "comparator";
        if (b == Blocks.lever
                || b == Blocks.stone_button
                || b == Blocks.wooden_button
                || b == Blocks.wooden_pressure_plate
                || b == Blocks.stone_pressure_plate
                || b == Blocks.heavy_weighted_pressure_plate
                || b == Blocks.light_weighted_pressure_plate
                || b == Blocks.daylight_detector) return "source";
        return null;
    }

    static int signal(Block block, int meta) {
        if (block == Blocks.lever || block == Blocks.stone_button || block == Blocks.wooden_button)
            return (meta & 8) == 0 ? 0 : 15;
        if (block == Blocks.wooden_pressure_plate || block == Blocks.stone_pressure_plate) return meta == 0 ? 0 : 15;
        if (block == Blocks.lit_redstone_lamp
                || block == Blocks.powered_repeater
                || block == Blocks.redstone_torch
                || block == Blocks.redstone_block) return 15;
        if (block == Blocks.redstone_lamp || block == Blocks.unpowered_repeater || block == Blocks.unlit_redstone_torch)
            return 0;
        return meta & 15;
    }

    private void put(Vec3DInt pos, Node node) {
        if (cells.size() >= MAX_NODES && !cells.containsKey(pos)) {
            enabled = false;
            warning = "Circuit exceeds 4096 nodes. Select a smaller region.";
            sensors.clear();
            cells.clear();
        } else cells.put(pos, node);
    }

    void capture(
            World world, SelectionState sel, Vec3DInt at, Vec3DInt relative, Block block, int meta, boolean recording) {
        if (!enabled) return;
        String type = kind(block);
        if (type == null) return;
        int level = signal(block, meta);
        if (type.equals("comparator")) {
            var tile = world.getTileEntity(at.x(), at.y(), at.z());
            level = tile instanceof TileEntityComparator comparator
                    ? comparator.getOutputSignal()
                    : (meta & 8) != 0 ? 15 : 0;
        }
        // Plate metadata is pressure, not a wall attachment direction.
        int orientation = block == Blocks.wooden_pressure_plate
                        || block == Blocks.stone_pressure_plate
                        || block == Blocks.heavy_weighted_pressure_plate
                        || block == Blocks.light_weighted_pressure_plate
                        || block == Blocks.daylight_detector
                ? 5
                : meta;
        var node = new Node(relative, type, orientation, level);
        put(relative, node);
        if (!enabled) return;
        if (recording && node.events != null && sensors.size() < 512) {
            sensors.add(() -> {
                if (!world.blockExists(at.x(), at.y(), at.z()) || world.getBlock(at.x(), at.y(), at.z()) != block)
                    return;
                int value = signal(block, world.getBlockMetadata(at.x(), at.y(), at.z()));
                int last = node.events.isEmpty() ? node.level : node.events.get(node.events.size() - 1)[1];
                if (value != last) node.events.add(new int[] {time, value});
            });
        }
        for (var face : ForgeDirection.VALID_DIRECTIONS) {
            if (!enabled) return;
            var p = at.plus(face.offsetX, face.offsetY, face.offsetZ);
            if (!sel.contains(p) || !world.blockExists(p.x(), p.y(), p.z())) continue;
            var q = relative.plus(face.offsetX, face.offsetY, face.offsetZ);
            if (cells.containsKey(q)) continue;
            Block support = world.getBlock(p.x(), p.y(), p.z());
            if (kind(support) == null && support.isOpaqueCube()) put(q, new Node(q, "solid", 0, 0));
        }
    }

    void sample(int tick) {
        time = tick;
        for (var probe : sensors) probe.run();
    }

    void label(Vec3DInt pos, String prefix) {
        var node = cells.get(pos);
        if (node != null) node.label = prefix;
    }

    void write(Path root) throws IOException {
        if (enabled && cells.isEmpty()) return;
        nodes.clear();
        nodes.addAll(cells.values());
        try (var out = Files.newBufferedWriter(root.resolve("circuit.json"))) {
            new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(this, out);
        }
    }
}

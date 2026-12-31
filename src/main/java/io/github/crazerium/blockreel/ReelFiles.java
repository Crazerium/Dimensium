/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

final class ReelFiles {

    private static final Gson JSON = new Gson();
    private static final Map<String, ReelFiles> cache = new HashMap<>();
    final Reel reel;
    final Block[] blocks;
    final int[] metadata;

    private static Path file(String name) throws IOException {
        if (!name.matches("[a-zA-Z0-9_-]{1,48}")) throw new IOException("Invalid animation name");
        Path root = Files.createDirectories(
                MinecraftServer.getServer().getFile("blockreels").toPath());
        Path result = root.resolve(name + ".json");
        if (Files.isSymbolicLink(result)) throw new IOException("Invalid file");
        return result;
    }

    private static void validate(Block b, int meta) throws IOException {
        if (ReelLamp.supported(b) && meta >= 0 && meta <= 31) return;
        if (b == null
                || meta < 0
                || meta > 15
                || b.hasTileEntity(meta)
                || (!Block.blockRegistry.getNameForObject(b).startsWith("minecraft:")
                        && (!b.renderAsNormalBlock()
                                || b.getRenderType() != 0
                                || b.canProvidePower()
                                || b.getTickRandomly()
                                || b.getMaterial().isLiquid()))
                || b == Blocks.tnt
                || b == Blocks.redstone_block
                || b == Blocks.redstone_ore
                || b == Blocks.lit_redstone_ore
                || b == Blocks.sponge
                || b instanceof BlockFalling
                || (b != Blocks.air && b != Blocks.glass && b != Blocks.stained_glass && !b.isOpaqueCube()))
            throw new IOException("Only static cubes, ProjectRed lamps, glass and air are supported");
    }

    ReelFiles(Reel data) throws IOException {
        if (data == null || !data.valid()) throw new IOException("Invalid animation");
        reel = data;
        blocks = new Block[data.palette.size()];
        metadata = new int[blocks.length];
        for (int i = 0; i < blocks.length; i++) {
            String id = data.palette.get(i);
            int split = id.lastIndexOf('@');
            String name = id.substring(0, split);
            blocks[i] = Block.getBlockFromName(name);
            metadata[i] = Integer.parseInt(id.substring(split + 1));
            validate(blocks[i], metadata[i]);
            if (!name.equals(Block.blockRegistry.getNameForObject(blocks[i]))) throw new IOException("Unknown block");
        }
    }

    static void clear() {
        cache.clear();
    }

    static ReelFiles get(String name) throws IOException {
        if (cache.containsKey(name)) return cache.get(name);
        var result = read(file(name));
        cache.put(name, result);
        return result;
    }

    static ReelFiles read(Path path) throws IOException {
        return new ReelFiles(readData(path));
    }

    static Reel readData(Path path) throws IOException {
        if (Files.isSymbolicLink(path) || Files.size(path) > 4 * 1024 * 1024)
            throw new IOException("Animation too large");
        Reel data;
        try (var in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            data = JSON.fromJson(in, Reel.class);
        }
        if (data == null || !data.valid()) throw new IOException("Invalid recording");
        return data;
    }

    static void export(Path target, Reel data) throws IOException {
        if (!data.valid()) throw new IOException("Invalid animation");
        Path temp = Files.createTempFile(target.getParent(), "edit-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                JSON.toJson(data, writer);
            }
            Files.move(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static void create(String name, Reel data) throws IOException {
        if (Files.exists(file(name))) throw new IOException("Name already in use");
        save(name, data);
    }

    static void save(String name, Reel data) throws IOException {
        Path path = file(name);
        var checked = new ReelFiles(data);
        Path temp = Files.createTempFile(path.getParent(), "frame-", ".tmp");
        try {
            try (var out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                JSON.toJson(data, out);
            }
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            cache.put(name, checked);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static Reel copy(String name) throws IOException {
        return JSON.fromJson(JSON.toJson(get(name).reel), Reel.class);
    }

    static void capture(World world, String name, int x, int y, int z, int w, int h, int d, int ticks)
            throws IOException {
        if (x < -30000000
                || x > 30000000L - w
                || y < 0
                || y > 256L - h
                || z < -30000000
                || z > 30000000L - d
                || !Reel.validSize(w, h, d))
            throw new IOException("Use positive dimensions up to 64 and at most 4096 cells");
        Reel data = Files.exists(file(name)) ? copy(name) : new Reel(w, h, d);
        if (data.w != w || data.h != h || data.d != d) throw new IOException("Frame dimensions changed");
        append(world, data, x, y, z, ticks, null);
        save(name, data);
    }

    static void append(World world, Reel data, int x, int y, int z, int ticks, boolean[] selected) throws IOException {
        int w = data.w, h = data.h, d = data.d;
        if (data.frames.size() >= Reel.MAX_FRAMES
                || !Reel.validSize(w, h, d)
                || y < 0
                || y + h > 256
                || x < -30000000
                || x > 30000000L - w
                || z < -30000000
                || z > 30000000L - d
                || ticks < 1
                || ticks > Reel.MAX_TICKS
                || (selected != null && selected.length != data.volume()))
            throw new IOException("Frame outside limits");
        Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < data.palette.size(); i++) ids.put(data.palette.get(i), i);
        int[] cells = new int[data.volume()];
        for (int i = 0; i < cells.length; i++) {
            if (selected != null && !selected[i]) continue;
            int bx = x + i % w, by = y + i / (w * d), bz = z + i / w % d;
            if (!world.blockExists(bx, by, bz)) throw new IOException("Missing chunk");
            Block block = world.getBlock(bx, by, bz);
            int meta = ReelLamp.capture(block, world.getBlockMetadata(bx, by, bz), world.getTileEntity(bx, by, bz));
            validate(block, meta);
            String key = Block.blockRegistry.getNameForObject(block) + "@" + meta;
            if (!ids.containsKey(key)) {
                ids.put(key, data.palette.size());
                data.palette.add(key);
            }
            cells[i] = ids.get(key);
        }
        if (data.palette.size() > Reel.MAX_BLOCKS) throw new IOException("Palette too large");
        data.frames.add(new Reel.Frame(ticks, cells));
    }
}

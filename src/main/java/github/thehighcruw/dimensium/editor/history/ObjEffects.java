/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Capture client-observed transitions. Keep tile references and absolute coordinates out of the exported file. */
final class ObjEffects {

    static final class Track {

        final String label;
        final int[] outlet;
        String source;
        int[] images;
        final List<Integer> toggles = new ArrayList<>();

        Track(String label, int[] outlet) {
            this.label = label;
            this.outlet = outlet;
        }

        void sample(int tick, boolean active) {
            if (active != ((toggles.size() & 1) != 0)) toggles.add(tick);
        }
    }

    private final int ticks;
    private final transient ObjCircuit circuit;
    private int on, off;
    private final List<Track> tracks = new ArrayList<>();
    private final transient List<BooleanSupplier> probes = new ArrayList<>();
    private transient int smoke, lamps, torches, signals;
    private transient long lastTick = Long.MIN_VALUE, lastTime;

    ObjEffects(int length) {
        ticks = Math.max(0, Math.min(600, length));
        circuit = github.thehighcruw.dimensium.DimensiumConfig.exportRedstoneCircuit ? new ObjCircuit(ticks) : null;
    }

    void scan(
            World world,
            github.thehighcruw.dimensium.shared.SelectionState selection,
            Vec3DInt at,
            Vec3DInt relative,
            Block block,
            int meta) {
        if (circuit != null) circuit.capture(world, selection, at, relative, block, meta, ticks > 0);
    }

    String capture(
            World world,
            Vec3DInt pos,
            Vec3DInt relative,
            Block block,
            TileEntity tile,
            ObjTextures textures,
            String label) {
        if (ticks == 0 && circuit == null) return label;
        if (block == Blocks.redstone_lamp || block == Blocks.lit_redstone_lamp) {
            if (lamps >= 512) return label;
            if (lamps == 0) {
                off = textures.sprite(Blocks.redstone_lamp.getIcon(1, 0), 0xffffff);
                on = textures.sprite(Blocks.lit_redstone_lamp.getIcon(1, 0), 0xffffff);
            }
            String prefix = "DMLamp" + (++lamps) + "_";
            if (circuit != null) circuit.label(relative, prefix);
            var lamp = new Track(prefix, null);
            lamp.source = "lamp";
            tracks.add(lamp);
            probes.add(() -> world.blockExists(pos.x(), pos.y(), pos.z())
                    && world.getBlock(pos.x(), pos.y(), pos.z()) == Blocks.lit_redstone_lamp);
            return prefix + label;
        }
        if ((block == Blocks.redstone_torch || block == Blocks.unlit_redstone_torch) && torches < 512) {
            String prefix = "DMTorch" + (++torches) + "_";
            if (circuit != null) circuit.label(relative, prefix);
            var track = new Track(prefix, null);
            track.source = "torch";
            track.images = new int[] {
                textures.sprite(Blocks.unlit_redstone_torch.getIcon(1, 0), 0xffffff),
                textures.sprite(Blocks.redstone_torch.getIcon(1, 0), 0xffffff)
            };
            tracks.add(track);
            probes.add(() -> world.blockExists(pos.x(), pos.y(), pos.z())
                    && world.getBlock(pos.x(), pos.y(), pos.z()) == Blocks.redstone_torch);
            return prefix + label;
        }
        boolean repeater = block == Blocks.unpowered_repeater || block == Blocks.powered_repeater;
        boolean comparator = block == Blocks.unpowered_comparator || block == Blocks.powered_comparator;
        if ((repeater || comparator) && signals < 256) {
            String prefix = "DMGate" + (++signals) + "_";
            if (circuit != null) circuit.label(relative, prefix);
            var track = new Track(prefix, null);
            track.source = repeater ? "repeater" : "comparator";
            var offBlock = repeater ? Blocks.unpowered_repeater : Blocks.unpowered_comparator;
            var onBlock = repeater ? Blocks.powered_repeater : Blocks.powered_comparator;
            track.images = new int[] {
                textures.sprite(offBlock.getIcon(1, 0), 0xffffff), textures.sprite(onBlock.getIcon(1, 0), 0xffffff)
            };
            tracks.add(track);
            probes.add(() -> {
                if (!world.blockExists(pos.x(), pos.y(), pos.z())) return false;
                var live = world.getBlock(pos.x(), pos.y(), pos.z());
                return live == onBlock
                        || comparator
                                && live == offBlock
                                && (world.getBlockMetadata(pos.x(), pos.y(), pos.z()) & 8) != 0;
            });
            return prefix + label;
        }
        if (ticks > 0 && tile != null && smoke < 128) {
            try {
                register(tile, relative);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // Unknown integrations still keep their regular exported geometry.
            }
        }
        return label;
    }

    private void register(TileEntity tile, Vec3DInt relative) throws ReflectiveOperationException {
        var type = tile.getClass();
        ForgeDirection direction;
        BooleanSupplier active;
        if (type.getName().equals("mods.railcraft.common.blocks.machine.alpha.TileSmoker")) {
            var powered = type.getDeclaredField("powered");
            powered.setAccessible(true);
            direction = ForgeDirection.UP;
            active = () -> {
                try {
                    return !tile.isInvalid() && !powered.getBoolean(tile);
                } catch (IllegalAccessException e) {
                    return false;
                }
            };
        } else if (type.getName().equals(MachineSnapshot.GT)) {
            Object machine = type.getMethod("getMetaTileEntity").invoke(tile);
            if (machine == null || !muffler(machine.getClass().getName())) return;
            direction = (ForgeDirection) type.getMethod("getFrontFacing").invoke(tile);
            if (direction == null || direction == ForgeDirection.UNKNOWN) return;
            var state = type.getMethod("isActive");
            active = () -> {
                try {
                    return !tile.isInvalid() && Boolean.TRUE.equals(state.invoke(tile));
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            };
        } else return;
        tracks.add(new Track(null, new int[] {
            relative.x(), relative.y(), relative.z(), direction.offsetX, direction.offsetY, direction.offsetZ
        }));
        tracks.get(tracks.size() - 1).source = type.getName().equals(MachineSnapshot.GT) ? "muffler" : "smoker";
        probes.add(active);
        smoke++;
    }

    static boolean muffler(String name) {
        return name.equals("gregtech.api.metatileentity.implementations.MTEHatchMuffler")
                || name.equals("gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchMufflerAdvanced");
    }

    private boolean ready(World world) {
        long time = System.nanoTime(), tick = world.getTotalWorldTime();
        if (tick == lastTick && time - lastTime < 250_000_000L) return false;
        lastTick = tick;
        lastTime = time;
        return true;
    }

    void record(World world, BooleanSupplier valid, Runnable done, Runnable abort) {
        if (ticks == 0 || tracks.isEmpty()) {
            done.run();
            return;
        }
        StatusBar.INSTANCE.showMessage("dimensium.obj.effects", ticks);
        EditorWork.sample(
                ticks,
                valid,
                () -> ready(world),
                index -> {
                    if (circuit != null) circuit.sample(index);
                    for (int i = 0; i < tracks.size(); i++) {
                        boolean active = false;
                        try {
                            active = probes.get(i).getAsBoolean();
                        } catch (RuntimeException | LinkageError invalid) {
                            probes.set(i, () -> false);
                        }
                        tracks.get(i).sample(index, active);
                    }
                },
                () -> {
                    probes.clear();
                    done.run();
                },
                abort);
    }

    void write(Path folder) throws IOException {
        if (circuit != null) circuit.write(folder);
        if (tracks.isEmpty()) return;
        try (var out = Files.newBufferedWriter(folder.resolve("effects.json"))) {
            new com.google.gson.Gson().toJson(this, out);
        }
    }
}

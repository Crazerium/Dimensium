/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Compact, typed palette data. The server constructs the actual tile, never accepting arbitrary item tags. */
public final class TileMaterial {

    public static final int RGB = 50;
    public static final int SHAPE = 51;
    // Keep all 12 shape ID bits for large shapes. Codes below 124 fit the compact packet format.
    private static final int LARGE_SHAPE = 64;

    public static boolean shapeCode(int code) {
        return code == SHAPE || code >= LARGE_SHAPE && code < LARGE_SHAPE + 24;
    }

    static int shapeId(int value, int code) {
        return code == SHAPE ? shapeId(value) : value >>> 20;
    }

    static int orientation(int value, int code) {
        return code == SHAPE ? orientation(value) : code - LARGE_SHAPE;
    }

    static int[] shapeData(int blockId, int raw, NBTTagCompound tag) {
        if ((raw >>> 20) <= 127) return new int[] {blockId, 0, oriented(raw, tag), SHAPE};
        int side = tag.getByte("side"), turn = tag.getByte("turn");
        int index = side >= 0 && side < 6 && turn >= 0 && turn < 4 ? side * 4 + turn : 0;
        return new int[] {blockId, 0, raw, LARGE_SHAPE + index};
    }

    public static final int EMPTY_FIXTURE = 54;

    public static boolean auxiliaryLight(String name) {
        return "FloodLights:tilePhantomLight".equals(name) || "GalacticraftCore:tile.brightAir".equals(name);
    }

    /** Only block classes whose normal, empty tile can be safely placed without an archive. */
    static String defaultTile(String type) {
        return switch (type) {
            case "net.minecraft.block.BlockSign" -> TileSnapshots.SIGN;
            case "net.minecraft.block.BlockFlowerPot" -> TileSnapshots.FLOWER_POT;
            case "pcl.opensecurity.blocks.BlockData" -> TileSnapshots.DATA;
            case LampFixture.ARC_BLOCK -> LampFixture.ARC;
            case "crazypants.enderio.machine.light.BlockElectricLight" -> LampFixture.ELECTRIC;
            case "pcl.opensecurity.blocks.BlockAlarm" -> TileSnapshots.ALARM;
            case "de.keridos.floodlights.block.BlockElectricFloodlight" -> TileSnapshots.FLOOD;
            case "de.keridos.floodlights.block.BlockSmallElectricFloodlight" -> TileSnapshots.SMALL_FLOOD;
            case "gcewing.architecture.common.block.BlockSawbench" -> TileSnapshots.SAWBENCH;
            case "vazkii.botania.common.block.decor.BlockTinyPotato" -> TileSnapshots.POTATO;
            default -> SecurityDevices.defaultType(type);
        };
    }

    public static boolean recoverable(Block block, int meta) {
        return block != null
                && meta >= 0
                && meta < 16
                && defaultTile(block.getClass().getName()) != null
                && (!LampFixture.ARC_BLOCK.equals(block.getClass().getName()) || meta < 6)
                && block.hasTileEntity(meta);
    }

    public static final String LITTLE_BLOCK = "littletiles:BlockLittleTiles";
    private static final String ARCH_BLOCK = "gcewing.architecture.common.block.BlockShape";

    private TileMaterial() {}

    static boolean directionalFixture(String type) {
        return LampFixture.directional(type) || SecurityDevices.directional(type);
    }

    public static int[] orientFixture(int[] data, int code, Block block) {
        if (code != 0 && data.length >= 4 && shapeCode(data[3]) && shape(block)) {
            int orientation = orientation(data[2], data[3]);
            var tag = new NBTTagCompound();
            tag.setByte("side", (byte) (orientation / 4));
            tag.setByte("turn", (byte) (orientation % 4));
            new TileTransform(TileTransform.orthogonal(code)).architecture(tag);
            int raw = (shapeId(data[2], data[3]) << 20) | (data[2] & 0xfffff);
            return shapeData(data[0], raw, tag);
        }
        if (code == 0
                || block == null
                || !directionalFixture(defaultTile(block.getClass().getName()))) return data;
        return new int[] {data[0], data[1], TileTransform.orthogonal(code), EMPTY_FIXTURE};
    }

    public static boolean generated(int code) {
        return code == RGB || shapeCode(code) || code == EMPTY_FIXTURE;
    }

    public static boolean shape(Block block) {
        return block != null && ARCH_BLOCK.equals(block.getClass().getName());
    }

    /** The same data row is used in proposals, ghost rendering and the final placement. */
    public static int[] data(ItemStack stack) {
        if (stack == null) return null;
        Block block = Block.getBlockFromItem(stack.getItem());
        if (block == null || block == Blocks.air) return null;
        if (!shape(block) && !PaletteTiles.has(stack))
            return new int[] {Block.getIdFromBlock(block), stack.getItemDamage()};
        int[] op = palette(Vec3DInt.ZERO, stack);
        return op == null ? null : java.util.Arrays.copyOfRange(op, 3, op.length);
    }

    public static int[] operation(Vec3DInt pos, int[] material) {
        if (material.length == 2) return pos.toBlockOp(material[0], material[1]);
        var op = new int[material.length + 3];
        op[0] = pos.x();
        op[1] = pos.y();
        op[2] = pos.z();
        System.arraycopy(material, 0, op, 3, material.length);
        return op;
    }

    public static int[] palette(Vec3DInt pos, ItemStack stack) {
        Block block = Block.getBlockFromItem(stack.getItem());
        int id = Block.getIdFromBlock(block);
        if (PaletteTiles.has(stack)) {
            return PaletteTiles.operation(pos, stack);
        }
        if (shape(block) && stack.hasTagCompound()) {
            var nbt = stack.getTagCompound();
            Block material = Block.getBlockFromName(nbt.getString("BaseName"));
            int base = Block.getIdFromBlock(material),
                    shape = nbt.getInteger("Shape"),
                    meta = nbt.getInteger("BaseData");
            if (material != null
                    && material != Blocks.air
                    && base > 0
                    && base <= 65535
                    && meta >= 0
                    && meta < 16
                    && nbt.hasKey("Shape", 99)
                    && shape >= 0
                    && shape < 4096) {
                var data = shapeData(id, (shape << 20) | (meta << 16) | base, nbt);
                return new int[] {pos.x(), pos.y(), pos.z(), id, 0, data[2], data[3]};
            }
        }
        return pos.toBlockOp(id, stack.getItemDamage());
    }

    static boolean valid(Block block, int meta, int code, int value) {
        if (code == EMPTY_FIXTURE)
            return recoverable(block, meta)
                    && (value == 0
                            || value > 0
                                    && value < 48
                                    && directionalFixture(
                                            defaultTile(block.getClass().getName())));
        if (meta != 0 || !block.hasTileEntity(0)) return false;
        if (code == RGB)
            return (value & 0xff000000) == 0
                    && "com.creativemd.littletiles.common.blocks.BlockTile"
                            .equals(block.getClass().getName());
        if (!shape(block) || !shapeCode(code)) return false;
        Block material = Block.getBlockById(value & 65535);
        if (material == null || material == Blocks.air || material.hasTileEntity((value >>> 16) & 15)) return false;
        try {
            Class<?> type = Class.forName("gcewing.architecture.common.shape.Shape");
            Object shape = type.getMethod("forId", int.class).invoke(null, shapeId(value, code));
            return shape != null && type.getField("id").getInt(shape) == shapeId(value, code);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    // The 1.7.10 shapes fit in seven bits. Reserve the top 23 pages for the other side/turn pairs.
    static int orientation(int value) {
        return Math.max(0, (value >>> 27) - 8);
    }

    static int shapeId(int value) {
        return orientation(value) == 0 ? value >>> 20 : value >>> 20 & 127;
    }

    static int oriented(int value, NBTTagCompound tag) {
        int side = tag.getByte("side"), turn = tag.getByte("turn");
        if (shapeId(value) > 127 || turn < 0 || turn > 3 || side < 0 || side > 5) return value;
        int index = 4 * side + turn;
        return value & 0x07ffffff | (index == 0 ? 0 : (index + 8) << 27);
    }

    static NBTTagCompound shapeTag(int value, int code) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Shape", shapeId(value, code));
        int index = orientation(value, code);
        if (index != 0) {
            tag.setByte("side", (byte) (index / 4));
            tag.setByte("turn", (byte) (index % 4));
        }
        tag.setInteger("BaseData", (value >>> 16) & 15);
        tag.setString("BaseName", Block.blockRegistry.getNameForObject(Block.getBlockById(value & 65535)));
        return tag;
    }

    /** A single generated RGB cube is fully represented by one int. Never compact a custom part. */
    static int compactColor(NBTTagCompound tag) {
        if (tag == null || tag.getInteger("tilesCount") != 1) return -1;
        var tile = tag.getCompoundTag("t0");
        int rgb = tile.getInteger("color");
        if ((rgb & 0xff000000) != 0 || !"BlockTileColored".equals(tile.getString("tID"))) return -1;
        var expected = colorTag(rgb).getCompoundTag("t0");
        if (!tile.func_150296_c().equals(expected.func_150296_c())) return -1;
        for (Object key : expected.func_150296_c()) {
            String field = (String) key;
            if (expected.hasKey(field, 99)) {
                if (!tile.hasKey(field, 99) || tile.getDouble(field) != expected.getDouble(field)) return -1;
            } else if (!tile.getTag(field).equals(expected.getTag(field))) return -1;
        }
        return rgb;
    }

    private static final class ColorBlock {

        private static final String NAME = resolve();

        private static String resolve() {
            try {
                var block = (Block) Class.forName("com.creativemd.littletiles.LittleTiles")
                        .getField("coloredBlock")
                        .get(null);
                if (block != null && block != Blocks.air) {
                    String name = Block.blockRegistry.getNameForObject(block);
                    if (name != null) return name;
                }
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                // Legacy versions used a tinted vanilla block.
            }
            return "minecraft:quartz_block";
        }
    }

    static String colorMaterial() {
        return ColorBlock.NAME;
    }

    static NBTTagCompound colorTag(int color) {
        var tag = new NBTTagCompound();
        var tile = new NBTTagCompound();
        tag.setInteger("tilesCount", 1);
        tag.setTag("t0", tile);
        tile.setString("tID", "BlockTileColored");
        tile.setString("block", colorMaterial());
        tile.setInteger("color", color & 0xffffff);
        tile.setInteger("meta", 0);
        tile.setInteger("bSize", 1);
        for (String axis : new String[] {"X", "Y", "Z"}) {
            tile.setInteger("bBox0min" + axis, 0);
            tile.setInteger("bBox0max" + axis, 16);
            tile.setInteger("cVec" + axis.toLowerCase(java.util.Locale.ROOT), 0);
        }
        return tag;
    }
}

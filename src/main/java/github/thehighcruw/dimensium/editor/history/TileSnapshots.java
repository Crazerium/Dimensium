/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.mojang.authlib.GameProfile;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Server-owned, session-local tile data. Clients can request a copy of a loaded block, never supply NBT. */
public final class TileSnapshots {

    static final String LITTLE = "com.creativemd.littletiles.common.tileentity.TileEntityLittleTiles";
    static final String ARCH = "gcewing.architecture.common.tile.TileShape";
    static final String POTATO = "vazkii.botania.common.block.tile.TileTinyPotato";
    static final String SAWBENCH = "gcewing.architecture.common.tile.TileSawbench";
    private static final String PR_LAMP = "mrtjp.projectred.illumination.TileLamp";
    static final String SMOKER = "mods.railcraft.common.blocks.machine.alpha.TileSmoker";
    static final String ALARM = "pcl.opensecurity.tileentity.TileEntityAlarm";
    static final String DATA = "pcl.opensecurity.tileentity.TileEntityDataBlock";
    private static final String CARPENTER = "com.carpentersblocks.tileentity.TEBase";
    static final String SMALL_FLOOD = "de.keridos.floodlights.tileentity.TileEntitySmallFloodlight";
    static final String FLOOD = "de.keridos.floodlights.tileentity.TileEntityElectricFloodlight";
    private static final String WOOD_SIGN = "ganymedes01.etfuturum.tileentities.TileEntityWoodSign";
    private static final String BANNER = "ganymedes01.etfuturum.tileentities.TileEntityBanner";
    static final String FLOWER_POT = "net.minecraft.tileentity.TileEntityFlowerPot";
    static final String SIGN = "net.minecraft.tileentity.TileEntitySign";
    private static final String SKULL = "net.minecraft.tileentity.TileEntitySkull";
    private static final String PIPE = GregTechParts.PIPE;
    private static final Map<UUID, TileSnapshots> sessions = new HashMap<>();
    private final SnapshotStore saved = new SnapshotStore();
    final Map<Integer, CraftingTransfer.Route> cpuHistory = new HashMap<>();
    // An undo may remove an energized lamp only while the same tile placed by this
    // session still exists. Unloaded tiles and replacement blocks lose this privilege.
    private final Map<TileEntity, NBTTagCompound> placedLamps = new java.util.WeakHashMap<>();
    public static final int FORCE_ERASE = 53;
    public static final int FORCE_REPLACE = 55;
    private static final String ERASED = "erase-only/";
    private boolean canForce;
    private boolean trusted;
    private GameProfile actor;
    private int nextHistoryKey = -1;
    private int weight;
    public final PacketTileArchive.Receiver transfer = new PacketTileArchive.Receiver();

    public static TileSnapshots forPlayer(EntityPlayerMP player) {
        TileSnapshots session = sessions.computeIfAbsent(player.getUniqueID(), ignored -> new TileSnapshots());
        session.actor = player.getGameProfile();
        session.canForce = player.capabilities.isCreativeMode && player.canCommandSenderUseCommand(2, "dimensium");
        session.trusted = DimensiumConfig.trustedTileNbt && session.canForce;
        return session;
    }

    public static void clear(UUID id) {
        var session = sessions.remove(id);
        if (session != null) session.saved.close();
    }

    public static boolean supported(TileEntity tile) {
        if (tile == null) return false;
        String name = tile.getClass().getName();
        if (CARPENTER.equals(name))
            return tile.getBlockType() != null
                    && "com.carpentersblocks.block.BlockCarpentersBarrier"
                            .equals(tile.getBlockType().getClass().getName());
        if (SecurityDevices.supported(name)) return true;
        if (!PIPE.equals(name))
            return WOOD_SIGN.equals(name)
                    || BANNER.equals(name)
                    || FLOWER_POT.equals(name)
                    || SIGN.equals(name)
                    || SKULL.equals(name)
                    || LITTLE.equals(name)
                    || ARCH.equals(name)
                    || FLOOD.equals(name)
                    || SMALL_FLOOD.equals(name)
                    || LampFixture.ARC.equals(name)
                    || LampFixture.ELECTRIC.equals(name)
                    || POTATO.equals(name)
                    || SAWBENCH.equals(name)
                    || PR_LAMP.equals(name)
                    || SMOKER.equals(name)
                    || ALARM.equals(name)
                    || DATA.equals(name)
                    || MultipartTiles.isMultipart(tile.getClass())
                    || (DimensiumConfig.extraDecorations
                            && !(tile instanceof net.minecraft.inventory.IInventory)
                            && !(tile instanceof net.minecraftforge.fluids.IFluidHandler)
                            && DecorativeTiles.accepts(tile.getBlockType()));
        try {
            Object pipe = tile.getClass().getMethod("getMetaTileEntity").invoke(tile);
            return pipe != null
                    && (GregTechParts.structuralPipe(pipe.getClass().getName())
                            || switch (GregTechParts.classify(pipe.getClass())) {
                                case CABLE, ITEM_PIPE, FLUID_PIPE -> true;
                                default -> false;
                            });
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static int turnYaw(int yaw, TileTransform transform) {
        int south = transform.facing(3);
        int base =
                switch (south) {
                    case 3 -> 0;
                    case 4 -> 4;
                    case 2 -> 8;
                    case 5 -> 12;
                    default -> throw new IllegalArgumentException("Vertical sign");
                };
        int west = transform.facing(4);
        return (base + (west == new int[] {4, 2, 5, 3}[base / 4] ? yaw : -yaw)) & 15;
    }

    static NBTTagCompound fields(NBTTagCompound tag, String... names) {
        NBTTagCompound out = new NBTTagCompound();
        for (String name : names)
            if (tag.hasKey(name)) out.setTag(name, tag.getTag(name).copy());
        return out;
    }

    static NBTTagCompound extract(TileEntity tile, boolean replacing) {
        if (!supported(tile)) return null;
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        if (MultipartTiles.isMultipart(tile.getClass())) {
            return MultipartTiles.remap(tag, new TileTransform(0)) ? fields(tag, "parts") : null;
        }
        if (SecurityDevices.supported(tile.getClass().getName()))
            return SecurityDevices.snapshot(tile.getClass().getName(), tag, replacing);
        switch (tile.getClass().getName()) {
            case BANNER:
                return fields(tag, "Base", "IsStanding", "Patterns");
            case WOOD_SIGN:
                try {
                    tag.setBoolean(
                            "DimensiumStanding",
                            tile.getBlockType().getClass().getField("standing").getBoolean(tile.getBlockType()));
                } catch (ReflectiveOperationException invalid) {
                    return null;
                }
                return fields(tag, "Text1", "Text2", "Text3", "Text4", "DimensiumStanding");
            case FLOWER_POT:
                var plant = ((net.minecraft.tileentity.TileEntityFlowerPot) tile).getFlowerPotItem();
                var pot = fields(tag, "Data");
                if (plant != null) {
                    String name = net.minecraft.item.Item.itemRegistry.getNameForObject(plant);
                    if (name == null || name.isEmpty()) return null;
                    pot.setString("Plant", name);
                }
                return pot;
            case SIGN:
                return fields(tag, "Text1", "Text2", "Text3", "Text4");
            case SKULL:
                return tag.getByte("SkullType") == 3 ? null : fields(tag, "SkullType", "Rot");
            case POTATO:
                return fields(tag, "name");
            case PR_LAMP:
                return fields(tag, "inv", "pow");
            case SMOKER:
                return fields(tag, "powered");

            case ALARM:
                return SecurityDevices.alarm(tag);
            case DATA:
                // The data component runs a built-in ROM. Copies must get fresh OC addresses.
                return replacing ? fields(tag, "oc:node", "oc:fs") : new NBTTagCompound();
            case CARPENTER:
                NBTTagCompound barrier = fields(tag, "cbMetadata", "cbAttrList", "cbDesign", "cbOwner");
                for (int i = 0; i < 7; i++) {
                    String name = "cbChiselDesign_" + i;
                    if (tag.hasKey(name, 8)) barrier.setString(name, tag.getString(name));
                }
                return barrier;
            case LITTLE:
                if (!LittleTileLinks.supported(tag)
                        || !LittleTileLinks.matchesTileCount(tile, tag.getInteger("tilesCount"))) return null;
                NBTTagCompound out = fields(tag, "tilesCount");
                for (int i = 0; i < tag.getInteger("tilesCount"); i++) out.setTag("t" + i, tag.getCompoundTag("t" + i));
                return out;
            case SAWBENCH:
                return emptySawbench(tag);
            case ARCH:
                return tag.hasKey("Shape") && tag.hasKey("BaseName")
                        ? fields(
                                tag,
                                "side",
                                "turn",
                                "offsetX",
                                "Shape",
                                "BaseName",
                                "BaseData",
                                "Disconnected",
                                "Name2",
                                "Data2")
                        : null;
            case LampFixture.ARC:
                return LampFixture.arc(tag, tile.getBlockMetadata());
            case LampFixture.ELECTRIC:
                return LampFixture.electric(tag, replacing);
            case FLOOD, SMALL_FLOOD:
                // Only duplicate the fixture, never owner, inventory, stored energy or active light sources.
                return fixture(tag, replacing);
            case PIPE:
                return pipeData(tag, replacing);
            default:
                return DecorativeTiles.extract(tile.getBlockType(), tag);
        }
    }

    // Never discard sawbench contents. A populated inventory needs the separate
    // operator-approved full machine path, including the original item and result slots.
    static NBTTagCompound pipeData(NBTTagCompound tag, boolean replacing) {
        if (tag.getInteger("mID") <= 0) return null;
        // A portable copy is empty. Never overwrite a loaded pipe if undo would discard its contents.
        if (replacing)
            for (Object field : tag.func_150296_c()) {
                String name = field.toString();
                String key = name.toLowerCase(java.util.Locale.ROOT);
                if (key.contains("cover")
                        || key.contains("fluid")
                        || key.contains("inventory")
                        || key.contains("item")) {
                    var value = tag.getTag(name);
                    if (value instanceof NBTTagList list && list.tagCount() == 0) continue;
                    if (value instanceof NBTTagCompound compound && compound.hasNoTags()) continue;
                    if (tag.hasKey(name, 11)
                            && java.util.Arrays.stream(tag.getIntArray(name)).allMatch(v -> v == 0)) continue;
                    if (tag.hasKey(name, 99) && tag.getLong(name) == 0) continue;
                    return null;
                }
            }
        return fields(
                tag,
                "mID",
                "mConnections",
                "mColor",
                "mWorks",
                "mDisableInput",
                "mLastReceivedFrom",
                "mStrongRedstone",
                "mRedstoneSided");
    }

    static NBTTagCompound emptySawbench(NBTTagCompound tag) {
        if (!tag.hasKey("inventory", 9)
                || !tag.hasKey("Slots", 11)
                || !tag.hasKey("Page", 3)
                || ((NBTTagList) tag.getTag("inventory")).tagCount() != 0
                || tag.getBoolean("PMU")) return null;
        return fields(tag, "side", "turn", "Page", "Slots", "PMU", "inventory");
    }

    private static void rotateSawbench(NBTTagCompound tag, TileTransform transform) {
        transform.architecture(tag);
        // TileArchitecture omits zero-valued orientation fields on save.
        if (tag.getByte("side") == 0) tag.removeTag("side");
        if (tag.getByte("turn") == 0) tag.removeTag("turn");
    }

    static NBTTagCompound fixture(NBTTagCompound tag, boolean replacing) {
        // FloodLights uses teMode for the live state byte and teState for the beam mode.
        if (!tag.hasKey("teDirection")
                || (replacing
                        && (tag.getTagList("Items", 10).tagCount() != 0
                                || tag.getDouble("storageEU") != 0
                                || tag.getDouble("Energy") != 0
                                || tag.getByte("teMode") != 0
                                || tag.getBoolean("wasActive")
                                || !tag.getString("owner").isEmpty()
                                || !tag.getString("CustomName").isEmpty()))) return null;
        return fields(tag, "teDirection", "teState", "inverted", "color", "teRotationState");
    }

    static boolean matchesLamp(NBTTagCompound current, NBTTagCompound placed) {
        return placed != null
                && placed.equals(fixture(current, false))
                && current.getTagList("Items", 10).tagCount() == 0
                && current.getString("owner").isEmpty()
                && current.getString("CustomName").isEmpty();
    }

    static final class State {

        final Block block;
        final int meta;
        final String type;
        final NBTTagCompound data;

        final Vec3DInt pos;
        byte[] outline = new byte[0];
        int erasedReplacement;
        private int encodedSize;

        int payloadBytes() {
            if (encodedSize == 0) encodedSize = SnapshotStore.encodedSize(data);
            return encodedSize;
        }

        int bytes() {
            return payloadBytes() + outline.length;
        }

        State(TileEntity tile, NBTTagCompound data) {
            this(
                    tile.getBlockType(),
                    tile.getBlockMetadata(),
                    MultipartTiles.isMultipart(tile.getClass())
                            ? MultipartTiles.TYPE
                            : tile.getClass().getName(),
                    data,
                    Vec3DInt.from(tile.xCoord, tile.yCoord, tile.zCoord));
        }

        State(Block block, int meta, String type, NBTTagCompound data, Vec3DInt pos) {
            this.block = block;
            this.meta = meta;
            this.type = type;
            this.data = data;
            this.pos = pos;
        }
    }

    /** Make stable file indices independent of session handles. All positions are relative to the first block. */
    public byte[] exportTiles(int first, int count) {
        return exportTiles(first, count, false);
    }

    public byte[] exportTiles(int first, int count, boolean partial) {
        if (count < 1 || count > TileArchive.MAX_TILES || first <= 0) return null;
        try {
            NBTTagCompound root = new NBTTagCompound();
            NBTTagList list = new NBTTagList();
            LittleTileLinks links = new LittleTileLinks();
            var unavailable = new java.util.BitSet();
            int[] sizes = partial ? new int[count] : null;
            int bytes = 0;
            int extra = 0;
            MachineLinks buses = new MachineLinks();
            Vec3DInt origin = null;
            for (int i = 0; i < count; i++) {
                State state = saved.get(first + i);
                boolean allowed = state != null
                        && (trusted || !requiresTrust(state.type, state.data))
                        && (!state.type.startsWith(MachineSnapshot.PREFIX)
                                || trusted
                                        && MachineSnapshot.permitted(
                                                state.block,
                                                state.type.substring(MachineSnapshot.PREFIX.length()),
                                                state.data));
                if (!allowed || state.payloadBytes() > TileArchive.MAX_PAYLOAD - bytes) {
                    if (!partial) return null;
                    unavailable.set(i);
                    list.appendTag(new NBTTagCompound());
                    continue;
                }
                bytes += state.payloadBytes();
                if (partial) sizes[i] = state.payloadBytes();
                else {
                    buses.include(state.type, state.pos, state.data);
                    if (LITTLE.equals(state.type)) links.add(state.pos, state.data, state.data, 0);
                }
                if (origin == null) origin = state.pos;
                NBTTagCompound entry = new NBTTagCompound();
                entry.setString("block", Block.blockRegistry.getNameForObject(state.block));
                entry.setInteger("meta", state.meta);
                entry.setString("type", state.type);
                entry.setTag("data", state.data);
                if (state.outline.length > 0 && extra < 8 * 1024 * 1024) {
                    entry.setByteArray("outline", state.outline);
                    extra += state.outline.length + 16;
                }
                Vec3DInt relative = state.pos.minus(origin);
                entry.setIntArray("offset", new int[] {relative.x(), relative.y(), relative.z()});
                list.appendTag(entry);
            }
            if (bytes + extra > TileArchive.MAX_PAYLOAD) stripOutlines(list);
            if (partial) {
                var groups = new TileGroups(list);
                var key = TileArchive.key();
                int budget = TileArchive.MAX_PAYLOAD;
                root.setInteger("version", 1);
                while (budget > 0) {
                    var kept = groups.retain(unavailable, sizes, budget);
                    if (kept.isEmpty()) return null;
                    if (kept.cardinality() != count) {
                        var compact = new NBTTagList();
                        int[] retained = kept.stream().toArray();
                        for (int index : retained) compact.appendTag(list.getCompoundTagAt(index));
                        root.setIntArray("retained", retained);
                        root.setTag("tiles", compact);
                    } else root.setTag("tiles", list);
                    var archive = TileArchive.sealIfFits(root, key);
                    if (archive != null) return archive;
                    // Incompressible NBT can hit the transfer limit before the decoded limit.
                    // Retry whole components only, without changing strict Copy.
                    if (stripOutlines(list)) continue;
                    budget /= 2;
                }
                return null;
            }
            if (!links.complete() || !buses.complete()) return null;
            root.setTag("tiles", list);
            root.setInteger("version", 1);
            byte[] key = TileArchive.key();
            byte[] result = TileArchive.sealIfFits(root, key);
            if (result == null && stripOutlines(list)) result = TileArchive.sealIfFits(root, key);
            return result;
        } catch (IOException | RuntimeException ex) {
            Dimensium.logger.warn("Cannot archive special blocks", ex);
            return null;
        }
    }

    private static boolean stripOutlines(NBTTagList list) {
        boolean removed = false;
        for (int i = 0; i < list.tagCount(); i++) {
            var tag = list.getCompoundTagAt(i);
            if (tag.hasKey("outline")) {
                tag.removeTag("outline");
                removed = true;
            }
        }
        return removed;
    }

    private State importState(NBTTagCompound entry) {
        Block block = Block.getBlockFromName(entry.getString("block"));
        // Keep signed index positions stable. Missing blocks never get a usable handle.
        if (block == null || block == net.minecraft.init.Blocks.air) return null;
        String type = entry.getString("type");
        if (type.startsWith(MachineSnapshot.PREFIX)) {
            var payload = entry.getCompoundTag("data");
            String name = DebugGenerator.upgrade(type.substring(MachineSnapshot.PREFIX.length()), payload);
            type = MachineSnapshot.PREFIX + name;
            if (!trusted
                    || !MachineSnapshot.permitted(block, name, payload)
                    || !GridSnapshot.owned(name, payload, actor)
                    || !MachineSnapshot.validArchive(payload, name)) return null;
        } else if (type.startsWith(TrustedTile.PREFIX)) {
            if (!trusted || TrustedTile.payload(entry.getCompoundTag("data"), TrustedTile.listed(block)) == null)
                return null;
        } else if (MultipartTiles.TYPE.equals(type)) {
            if (!trusted && requiresTrust(type, entry.getCompoundTag("data"))) return null;
        } else if (!nativeAdapter(type)
                && (!DecorativeTiles.accepts(block)
                        || DecorativeTiles.extract(block, entry.getCompoundTag("data")) == null)) return null;
        int meta = entry.getInteger("meta");
        if (!block.hasTileEntity(meta)) return null;
        if (SecurityDevices.supported(type)) {
            var payload = entry.getCompoundTag("data");
            if (!payload.equals(SecurityDevices.snapshot(type, payload, false))) return null;
        }
        if (FLOWER_POT.equals(type)
                && entry.getCompoundTag("data").hasKey("Plant")
                && !net.minecraft.item.Item.itemRegistry.containsKey(
                        entry.getCompoundTag("data").getString("Plant"))) return null;
        NBTTagCompound data = entry.getCompoundTag("data");
        int[] pos = entry.getIntArray("offset");
        if (pos.length != 3) return null;
        State state = new State(block, meta, type, data, Vec3DInt.from(pos[0], pos[1], pos[2]));
        byte[] outline = entry.getByteArray("outline");
        if (TileBounds.valid(outline)) state.outline = outline;
        return state;
    }

    public boolean importTiles(int first, int count, byte[] archive) {
        return importTiles(first, count, archive, null);
    }

    public boolean importTiles(int first, int count, byte[] archive, java.util.BitSet skipped) {
        if (first <= 0 || count < 1 || first > Integer.MAX_VALUE - count || count > TileArchive.MAX_TILES) return false;
        try {
            NBTTagList list = TileArchiveSet.verified(archive, count, TileArchive.key());
            Map<Integer, State> incoming = new HashMap<>();
            var absent = new java.util.BitSet();
            int bytes = 0;
            for (int i = 0; i < count; i++) {
                if (saved.containsKey(first + i)) return false;
                NBTTagCompound entry = list.getCompoundTagAt(i);
                State state;
                try {
                    state = importState(entry);
                } catch (IllegalArgumentException | LinkageError incompatible) {
                    state = null;
                }
                if (state == null) {
                    if (skipped == null) return false;
                    absent.set(i);
                    continue;
                }
                if (state.bytes() > TileArchive.MAX_PAYLOAD - bytes) {
                    if (skipped == null) return false;
                    absent.set(i);
                    continue;
                }
                bytes += state.bytes();
                incoming.put(first + i, state);
            }
            if (skipped != null) {
                var excluded = new TileGroups(list).excluded(absent);
                skipped.or(excluded);
                for (int i = excluded.nextSetBit(0); i >= 0; i = excluded.nextSetBit(i + 1)) {
                    var omitted = incoming.remove(first + i);
                    if (omitted != null) bytes -= omitted.bytes();
                }
            }
            if (incoming.isEmpty()) return skipped != null;
            return insertTiles(first, count, incoming, bytes);
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    public boolean importPixels(int first, int count, byte[] bytes) {
        if (first <= 0 || count < 1 || first > Integer.MAX_VALUE - count || count > TileArchive.MAX_TILES) return false;
        var block = Block.getBlockFromName(TileMaterial.LITTLE_BLOCK);
        if (block == null || !TileMaterial.valid(block, 0, TileMaterial.RGB, 0)) return false;
        try {
            Map<Integer, State> incoming = new HashMap<>();
            LittlePixels.decode(bytes, count, (index, tag) -> {
                if (saved.containsKey(first + index)) throw new IllegalArgumentException("Duplicate snapshot");
                incoming.put(first + index, new State(block, 0, LITTLE, tag, Vec3DInt.ZERO));
            });
            int total = 0;
            for (var state : incoming.values()) {
                if (state.bytes() > TileArchive.MAX_PAYLOAD - total) return false;
                total += state.bytes();
            }
            return insertTiles(first, count, incoming, total);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private boolean insertTiles(int first, int count, Map<Integer, State> incoming, int bytes) {
        int inserted = 0;
        try {
            while (inserted < count) {
                var tile = incoming.get(first + inserted);
                if (tile != null && !saved.put(first + inserted, tile)) return false;
                inserted++;
            }
        } finally {
            if (inserted < count) while (inserted > 0) saved.remove(first + --inserted);
        }
        weight += bytes;
        return true;
    }

    public boolean capture(World world, int key, int x, int y, int z) {
        return capture(world, key, x, y, z, false, false);
    }

    public boolean captureRequested(World world, int key, int x, int y, int z, boolean raw) {
        return capture(world, key, x, y, z, false, raw);
    }

    private boolean capture(World world, int key, int x, int y, int z, boolean replay, boolean raw) {
        if (saved.containsKey(key) || !world.blockExists(x, y, z)) return false;
        try {
            TileEntity tile = world.getTileEntity(x, y, z);
            NBTTagCompound data = extract(tile, key < 0);
            if (data == null
                    && replay
                    && tile != null
                    && (FLOOD.equals(tile.getClass().getName())
                            || SMALL_FLOOD.equals(tile.getClass().getName())
                            || LampFixture.ELECTRIC.equals(tile.getClass().getName()))) {
                // This full backup is only used to roll back a failed replay. It is
                // discarded in replay's finally block and never copied to a blueprint.
                NBTTagCompound backup = new NBTTagCompound();
                tile.writeToNBT(backup);
                var placed = placedLamps.get(tile);
                if (LampFixture.ELECTRIC.equals(tile.getClass().getName())) {
                    if (placed != null && placed.equals(LampFixture.electric(backup, false))) {
                        data = LampFixture.electric(backup, false);
                        data.setInteger("storedEnergyRF", backup.getInteger("storedEnergyRF"));
                    }
                } else if (matchesLamp(backup, placed)) data = backup;
            }
            String override = null;
            if (raw && trusted && tile != null) {
                String type = tile.getClass().getName();
                boolean pipe = PIPE.equals(type) && !DimensiumConfig.trustedMachineBlocks.isEmpty();
                if (pipe || data == null && (!nativeAdapter(type) || SAWBENCH.equals(type))) {
                    var full = new NBTTagCompound();
                    tile.writeToNBT(full);
                    var descriptor = MachineSnapshot.describe(tile, full);
                    if (descriptor != null) {
                        override = MachineSnapshot.PREFIX + descriptor;
                        if (!GridSnapshot.owned(descriptor, full, actor)) return false;
                        data = MachineSnapshot.capture(full, descriptor, world.provider.dimensionId, key < 0);
                    } else if (!pipe && TrustedTile.eligible(tile)) {
                        override = TrustedTile.PREFIX + type;
                        data = TrustedTile.payload(full, TrustedTile.listed(tile.getBlockType()));
                    }
                }
            }
            if (data == null) return false;
            if (MultipartTiles.isMultipart(tile.getClass())
                    && !(trusted && raw)
                    && ProjectRedParts.containsInventory(data)) return false;
            State state = override == null
                    ? new State(tile, data)
                    : new State(tile.getBlockType(), tile.getBlockMetadata(), override, data, Vec3DInt.from(x, y, z));
            if (key > 0) state.outline = TileBounds.capture(tile);
            if (!saved.put(key, state)) return false;
            weight += state.bytes();
            return true;
        } catch (RuntimeException e) {
            Dimensium.logger.warn("Cannot capture tile at {}, {}, {}", x, y, z, e);
            return false;
        }
    }

    private static boolean requiresTrust(String type, NBTTagCompound data) {
        return type.startsWith(TrustedTile.PREFIX)
                || MultipartTiles.TYPE.equals(type) && ProjectRedParts.containsInventory(data);
    }

    /** Each queued edit owns its transformed data. Undo always uses the unmodified snapshot. */
    private static boolean nativeAdapter(String type) {
        if (SecurityDevices.supported(type)) return true;
        return switch (type) {
            case SMOKER,
                    BANNER,
                    WOOD_SIGN,
                    FLOWER_POT,
                    SIGN,
                    SKULL,
                    LITTLE,
                    ARCH,
                    SAWBENCH,
                    POTATO,
                    ALARM,
                    DATA,
                    PR_LAMP,
                    CARPENTER,
                    FLOOD,
                    SMALL_FLOOD,
                    LampFixture.ARC,
                    LampFixture.ELECTRIC,
                    PIPE,
                    MultipartTiles.TYPE -> true;
            default -> false;
        };
    }

    static boolean normalizePlainEdit(List<int[]> ops, int index, boolean operator) {
        var row = ops.get(index);
        if (!forceErase(row) && !forceReplace(row)) return false;
        // A preference sent with all plain edits must not require OP for an ordinary edit.
        ops.set(index, java.util.Arrays.copyOf(row, 5));
        return operator;
    }

    static boolean forceErase(int[] row) {
        return row.length == 7 && row[3] == 0 && row[4] == 0 && row[5] == 0 && row[6] == FORCE_ERASE;
    }

    // This is a server-only Undo record. It never becomes a transferable material.
    static boolean forceReplace(int[] row) {
        return row.length == 7 && row[3] > 0 && row[4] >= 0 && row[4] < 16 && row[5] == 0 && row[6] == FORCE_REPLACE;
    }

    private boolean backupForErase(World world, int key, Vec3DInt pos, Batch batch, int replacement) {
        var tile = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!canForce
                || key >= 0
                || tile == null
                || supported(tile)
                || tile instanceof net.minecraft.inventory.IInventory
                || tile instanceof net.minecraftforge.fluids.IFluidHandler) return false;
        String type = tile.getClass().getName();
        if (type.startsWith("appeng.")
                || type.startsWith("gregtech.")
                || type.startsWith("li.cil.oc.")
                || type.startsWith("pcl.opensecurity.")) return false;
        var tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        if (!SnapshotFields.DECORATION.safe(tag)
                || tag.getString("id").isEmpty()
                || tag.hasKey("owner")
                || tag.hasKey("Owner")
                || tag.hasKey("password")
                || tag.hasKey("Items")
                || tag.hasKey("Inventory")
                || tag.hasKey("Fluid")) return false;
        State state = new State(
                tile.getBlockType(),
                tile.getBlockMetadata(),
                ERASED + world.provider.dimensionId + "/" + type,
                tag,
                pos);
        state.erasedReplacement = replacement;
        if (!saved.put(key, state)) return false;
        weight += state.bytes();
        batch.machines.add(pos);
        batch.erasing.put(pos, tile);
        return true;
    }

    static final class Batch {

        private boolean replay;
        boolean verifyWrites, restoreFailed, rollingBack;
        Vec3DInt nbtFailure;
        ChunkTileUsage live = new ChunkTileUsage();
        final java.util.Set<Long> groupedChunks = new java.util.HashSet<>();

        boolean grouped(int[] op) {
            return !groupedChunks.isEmpty() && groupedChunks.contains(ChunkTileUsage.key(op[0], op[2]));
        }

        final ChunkNbtBudget budget = ChunkNbtBudget.configured();
        private boolean trusted;
        private GameProfile actor;
        final SpecialNeighbors neighbors = new SpecialNeighbors();
        // Keep Existing must survive stripping the packet guards and reordering a linked batch.
        final java.util.BitSet needsAir = new java.util.BitSet();

        final Map<Vec3DInt, TileEntity> erasing = new HashMap<>();

        final Map<int[], Integer> guarded = new java.util.IdentityHashMap<>();

        boolean canPlace(World world, int index, int[] op) {
            Integer expected = guarded.get(op);
            if (expected != null) {
                Block current = world.getBlock(op[0], op[1], op[2]);
                int meta = world.getBlockMetadata(op[0], op[1], op[2]);
                if (current.hasTileEntity(meta) || expected != SourceGuard.packed(Block.getIdFromBlock(current), meta))
                    return false;
            }
            if (!erasing.isEmpty()) {
                var expectedTile = erasing.get(Vec3DInt.from(op[0], op[1], op[2]));
                if (expectedTile != null && expectedTile != world.getTileEntity(op[0], op[1], op[2])) return false;
            }
            return !needsAir.get(index) || world.getBlock(op[0], op[1], op[2]) == net.minecraft.init.Blocks.air;
        }

        final Map<int[], NBTTagCompound> transformed = new java.util.IdentityHashMap<>();
        final Map<int[], Integer> mounts = new java.util.IdentityHashMap<>();
        final java.util.Set<Vec3DInt> lightSources = new java.util.HashSet<>();
        final LittleTileLinks sources = new LittleTileLinks(), destinations = new LittleTileLinks();

        final java.util.Set<Vec3DInt> machines = new java.util.HashSet<>();
        final Map<Integer, LinkedRotation> rotations = new HashMap<>();
        final Map<Integer, MachineLinks> stampBuses = new HashMap<>();
        Vec3DInt failure;
        final SecurityDevices.DoorPairs doors = new SecurityDevices.DoorPairs();
        final MachineLinks machineLinks = new MachineLinks();
        final MachineLinks sourceBuses = new MachineLinks();
        final CraftingTransfer crafting = new CraftingTransfer();
        final DeviceTransfers devices = new DeviceTransfers();
        boolean boundItem;
        private java.util.function.LongSupplier gridIds;
        final Map<Integer, Long> counters = new HashMap<>();

        boolean sourceMatches(int handle, State expected, State live) {
            if (expected == null
                    || expected.block != live.block
                    || expected.meta != live.meta
                    || !expected.type.equals(live.type)) return false;
            sourceBuses.include(live.type, live.pos, live.data);
            if (live.type.startsWith(MachineSnapshot.PREFIX)
                    && GregTechParts.kind(live.type.substring(MachineSnapshot.PREFIX.length()))
                            == GregTechParts.Kind.LINKED_BUS) devices.source(handle);
            if (DATA.equals(live.type) || expected.data.equals(live.data)) return true;
            if (SecurityDevices.supported(live.type))
                return SecurityDevices.matches(live.type, expected.data, live.data);
            if (live.type.equals(MachineSnapshot.PREFIX + GridSnapshot.SECURITY)
                    || live.type.equals(MachineSnapshot.PREFIX + GridSnapshot.ACCESS)) {
                var sanitized = (NBTTagCompound) live.data.copy();
                GridSnapshot.stripIdentity(live.type.substring(MachineSnapshot.PREFIX.length()), sanitized);
                return expected.data.equals(sanitized);
            }
            if (!MachineSnapshot.onlyRuntimeChanged(live.type, expected.data, live.data)) return false;
            counters.put(handle, live.data.getLong("mTotalRunTime"));
            return true;
        }

        boolean complete() {
            if (!counters.isEmpty())
                transformed.forEach((op, tag) -> {
                    Long ticks = counters.get(op[5]);
                    if (ticks != null && tag.hasKey("mTotalRunTime", 4)) tag.setLong("mTotalRunTime", ticks);
                });
            failure = doors.incomplete();
            if (failure != null) return false;
            failure = devices.finish();
            boundItem = failure != null;
            if (boundItem) return false;
            if (!sources.complete()) failure = sources.failure;
            else if (!sourceBuses.complete()) failure = sourceBuses.failure;
            else {
                for (var rotation : rotations.values())
                    if (!rotation.finish(destinations)) {
                        failure = rotation.failure;
                        return false;
                    }
                if (!destinations.complete()) failure = destinations.failure;
                else if (!machineLinks.resolve()) failure = machineLinks.failure;
                else {
                    for (var links : stampBuses.values())
                        if (!links.resolve()) {
                            failure = links.failure;
                            return false;
                        }
                    return true;
                }
            }
            return false;
        }

        boolean linked() {
            return !groupedChunks.isEmpty() || !machines.isEmpty() || sources.linked() || destinations.linked();
        }

        // Group all participating positions, including any previously linked blocks being overwritten.
        // Keep the remaining operations in their original order and send the same order to the history.
        int groupLinked(List<int[]> ops, int[][] before) {
            if (!linked()) return 0;
            int next = 0;
            List<int[]> other = new ArrayList<>();
            List<int[]> prior = new ArrayList<>();
            var otherAir = new java.util.BitSet();
            for (int i = 0; i < ops.size(); i++) {
                int[] row = ops.get(i);
                Vec3DInt position = Vec3DInt.from(row[0], row[1], row[2]);
                if (machines.contains(position)
                        || sources.contains(position)
                        || destinations.contains(position)
                        || (row.length > 5 || before[i].length > 5) && grouped(row)) {
                    needsAir.set(next, needsAir.get(i));
                    ops.set(next, row);
                    before[next++] = before[i];
                } else {
                    if (needsAir.get(i)) otherAir.set(other.size());
                    other.add(row);
                    prior.add(before[i]);
                }
            }
            for (int i = 0; i < other.size(); i++) {
                needsAir.set(next + i, otherAir.get(i));
                ops.set(next + i, other.get(i));
                before[next + i] = prior.get(i);
            }
            return next;
        }

        boolean add(int[] op, State state, boolean before) {
            boolean machine = state.type.startsWith(MachineSnapshot.PREFIX);
            if (machine) {
                if (!trusted
                        || !MachineSnapshot.permitted(
                                state.block, state.type.substring(MachineSnapshot.PREFIX.length()), state.data))
                    return false;
                machines.add(Vec3DInt.from(op[0], op[1], op[2]));
            } else if (requiresTrust(state.type, state.data)) {
                if (!trusted) return false;
                // Keep both ends of a move in the same rollback batch even for large edits.
                machines.add(Vec3DInt.from(op[0], op[1], op[2]));
            } else if (!nativeAdapter(state.type) && !DecorativeTiles.accepts(state.block)) return false;
            int group = op.length == 8 ? op[7] : 0;
            int code = op.length > 6 ? op[6] : 0;
            if (code < 0 || (code >= 48 && !TileTransform.detailed(code))) return false;
            if (machine) {
                String descriptor = state.type.substring(MachineSnapshot.PREFIX.length());
                if (!GridSnapshot.owned(descriptor, state.data, actor)) return false;
                if (gridIds == null && (GridSnapshot.supported(descriptor) || state.data.hasKey("proxy")))
                    gridIds = GridSnapshot.allocator();
                devices.device(descriptor, state.data, Vec3DInt.from(op[0], op[1], op[2]), before);
                if (before) return true;
                if (CraftingTransfer.cpu(descriptor))
                    crafting.target(op[5], state.pos, Vec3DInt.from(op[0], op[1], op[2]), descriptor);
                var kind = GregTechParts.kind(descriptor);
                var transform = new TileTransform(TileTransform.orthogonal(code));
                var copy = (NBTTagCompound) state.data.copy();
                if (code != 0) {
                    if (GregTechParts.gt(descriptor)) GregTechParts.turn(copy, transform, kind);
                    else if (GridSnapshot.supported(descriptor)) GridSnapshot.turn(copy, transform);
                    else if (SAWBENCH.equals(descriptor)) rotateSawbench(copy, transform);
                    else if (!ProjectRedParts.machine(descriptor, copy, transform))
                        TileDirections.turn(state.block, copy, transform);
                }
                if (kind == GregTechParts.Kind.TELEPORTER) MachineLinks.turnTarget(copy, transform);
                if (op[5] > 0) {
                    var to = Vec3DInt.from(op[0], op[1], op[2]);
                    if (kind == GregTechParts.Kind.LINKED_BUS)
                        devices.bus(op[5], group, state.pos, to, transform, copy);
                    var links = group == 0 ? machineLinks : stampBuses.computeIfAbsent(group, k -> new MachineLinks());
                    links.add(kind, state.pos, to, transform, copy);
                    links.grid.add(descriptor, state.pos, to, transform, copy);
                }
                transformed.put(op, copy);
                return true;
            }
            if (SecurityDevices.DOOR.equals(state.type)) {
                int transform = TileTransform.orthogonal(code);
                if (!doors.add(state.pos, Vec3DInt.from(op[0], op[1], op[2]), state.meta, group, transform, before))
                    return false;
                if (!before) mounts.put(op, SecurityDevices.doorMeta(state.meta, new TileTransform(transform)));
            }
            if (before && LampFixture.directional(state.type)) lightSources.add(Vec3DInt.from(op[0], op[1], op[2]));
            // Recreate Data Blocks even on replacement so a copy cannot inherit a live OC address.
            if (DATA.equals(state.type) || SecurityDevices.supported(state.type) || PIPE.equals(state.type))
                machines.add(Vec3DInt.from(op[0], op[1], op[2]));
            NBTTagCompound tag = state.data;
            if (MultipartTiles.TYPE.equals(state.type)) {
                if (before) return true;
                var copy = (NBTTagCompound) tag.copy();
                if (!MultipartTiles.remap(copy, new TileTransform(TileTransform.orthogonal(code)))) return false;
                if (op[5] > 0) ProjectRedParts.freshRouters(copy);
                transformed.put(op, copy);
                return true;
            }
            if (code != 0) {
                tag = (NBTTagCompound) tag.copy();
                transformed.put(op, tag);
                if (TileTransform.detailed(code) && LITTLE.equals(state.type)) {
                    if (MicroRotation.apply(state.data, tag, code)) return true;
                    for (int i = 0; i < state.data.getInteger("tilesCount"); i++)
                        if (state.data.getCompoundTag("t" + i).getBoolean("isStructure"))
                            return rotations
                                    .computeIfAbsent(group, k -> new LinkedRotation())
                                    .add(state.pos, Vec3DInt.from(op[0], op[1], op[2]), state.data, tag, code);
                }
                code = TileTransform.orthogonal(code);
            }
            if (LITTLE.equals(state.type)) {
                (before ? sources : destinations).add(Vec3DInt.from(op[0], op[1], op[2]), state.data, tag, code);
            } else if (code != 0) {
                TileTransform transform = new TileTransform(code);
                if (!before && SecurityDevices.directional(state.type))
                    mounts.put(op, SecurityDevices.facing(state.type, state.meta, transform));
                switch (state.type) {
                    case WOOD_SIGN, BANNER, SIGN, SKULL -> {
                        if (transform.facing(1) != 1) return false;
                        boolean sign = !SKULL.equals(state.type);
                        if (state.block == net.minecraft.init.Blocks.standing_sign
                                || WOOD_SIGN.equals(state.type) && tag.getBoolean("DimensiumStanding")
                                || BANNER.equals(state.type) && tag.getBoolean("IsStanding"))
                            mounts.put(op, turnYaw(state.meta, transform));
                        else if (!sign && (state.meta & 7) == 1)
                            tag.setByte("Rot", (byte) turnYaw(tag.getByte("Rot"), transform));
                        else mounts.put(op, (state.meta & 8) | transform.facing(state.meta & 7));
                    }
                    case ARCH -> transform.architecture(tag);
                    case SAWBENCH -> rotateSawbench(tag, transform);
                    case SMOKER, FLOWER_POT, POTATO, ALARM, DATA, PR_LAMP, CARPENTER -> {
                        /* no tile orientation */
                    }
                    case LampFixture.ARC -> mounts.put(op, LampFixture.rotateArc(tag, state.meta, transform));
                    case LampFixture.ELECTRIC, FLOOD, SMALL_FLOOD ->
                        LampFixture.rotateDirection(state.type, tag, transform);
                    case PIPE -> GregTechParts.turn(tag, transform, GregTechParts.pipeKind(tag.getInteger("mID")));
                    default -> {
                        if (SecurityDevices.supported(state.type)) {
                            SecurityDevices.turn(tag, transform);
                            break;
                        }
                        if (!state.type.startsWith(TrustedTile.PREFIX)
                                || !ProjectRedParts.machine(
                                        state.type.substring(TrustedTile.PREFIX.length()), tag, transform))
                            TileDirections.turn(state.block, tag, transform);
                    }
                }
            }
            return true;
        }
    }

    private int[] failedOperation;
    boolean cpuFailure, deviceFailure, budgetFailure;
    int missingSnapshot;

    private State snapshotForEdit(int handle) {
        State state = saved.get(handle);
        if (state == null && handle > 0 && !saved.containsKey(handle)) missingSnapshot = handle;
        return state;
    }

    void rejectBudget(int[] op) {
        failedOperation = op;
        budgetFailure = true;
    }

    Vec3DInt failurePosition() {
        return failedOperation == null || failedOperation.length < 3
                ? null
                : Vec3DInt.from(failedOperation[0], failedOperation[1], failedOperation[2]);
    }

    /** Validate the entire batch before clearing even one source position. */
    int[][] prepare(World world, List<int[]> ops, Batch batch) {
        failedOperation = null;
        budgetFailure = false;
        var budget = batch.budget;
        cpuFailure = false;
        missingSnapshot = 0;
        deviceFailure = false;
        batch.trusted = trusted;
        batch.actor = actor;
        int initialKey = nextHistoryKey;
        int initialWeight = weight;
        int[][] before = new int[ops.size()][];
        boolean ready = false;
        try {
            for (int i = 0; i < ops.size(); i++) {
                int[] op = ops.get(i);
                failedOperation = op;
                int x = op[0], y = op[1], z = op[2];
                if (y < 0
                        || y >= world.getHeight()
                        || x < -30000000
                        || x >= 30000000
                        || z < -30000000
                        || z >= 30000000
                        || op[3] < 0
                        || op[4] < 0
                        || op[4] > 65535) return null;
                Block target = Block.getBlockById(op[3]);
                if (target == null || Block.getIdFromBlock(target) != op[3]) return null;
                int expectedTile = 0;
                if (SourceGuard.expectsTile(op)) {
                    expectedTile = SourceGuard.expected(op);
                    op = SourceGuard.placement(op);
                    ops.set(i, op);
                } else if (SourceGuard.guarded(op)) {
                    Block previous = world.getBlock(x, y, z);
                    int previousMeta = world.getBlockMetadata(x, y, z);
                    if (previous.hasTileEntity(previousMeta)
                            || SourceGuard.expected(op)
                                    != SourceGuard.packed(Block.getIdFromBlock(previous), previousMeta)) return null;
                    int expected = SourceGuard.expected(op);
                    if (expected == 0) batch.needsAir.set(i);
                    op = SourceGuard.placement(op);
                    if (expected != 0) batch.guarded.put(op, expected);
                    ops.set(i, op);
                }
                boolean forced = false;
                if (forceErase(op) || forceReplace(op)) {
                    if (expectedTile != 0 || target.hasTileEntity(op[4])) return null;
                    forced = normalizePlainEdit(ops, i, canForce);
                    op = ops.get(i);
                }
                boolean checkedCut = op.length > 6 && op[6] == 49 && op[3] == 0;
                if (op.length > 6 && TileMaterial.generated(op[6])) {
                    if (!TileMaterial.valid(target, op[4], op[6], op[5])) return null;
                    // Compact materials expand into a small tile at every destination.
                    if (!batch.rollingBack
                            && (!budget.reserve(x, z, ChunkNbtBudget.GENERATED_BYTES)
                                    || !batch.live.plan(world, op, ChunkNbtBudget.GENERATED_BYTES, budget.limit))) {
                        budgetFailure = true;
                        return null;
                    }
                    if (op[6] == TileMaterial.EMPTY_FIXTURE) {
                        if (op.length != 7) return null;
                        if (op[5] != 0) {
                            String block = target.getClass().getName();
                            var transform = new TileTransform(op[5]);
                            String device = TileMaterial.defaultTile(block);
                            if (LampFixture.ARC_BLOCK.equals(block)) batch.mounts.put(op, transform.facing(op[4]));
                            else if (SecurityDevices.directional(device))
                                batch.mounts.put(op, SecurityDevices.facing(device, op[4], transform));
                        }
                        batch.machines.add(Vec3DInt.from(x, y, z));
                    }
                } else if (op.length > 5 && !checkedCut) {
                    State state = snapshotForEdit(op[5]);
                    if (state == null || state.block != target || state.meta != op[4]) return null;
                    if (state.type.startsWith(ERASED)) {
                        Vec3DInt here = Vec3DInt.from(x, y, z);
                        if (!batch.replay
                                || !canForce
                                || op.length != 6
                                || op[5] >= 0
                                || !state.pos.equals(here)
                                || !state.type.startsWith(ERASED + world.provider.dimensionId + "/")) return null;
                        if (state.erasedReplacement == 0) {
                            if (world.getBlock(x, y, z) != net.minecraft.init.Blocks.air) return null;
                            batch.needsAir.set(i);
                        } else {
                            Block previous = world.getBlock(x, y, z);
                            int previousMeta = world.getBlockMetadata(x, y, z);
                            if (previous.hasTileEntity(previousMeta)
                                    || SourceGuard.packed(Block.getIdFromBlock(previous), previousMeta)
                                            != state.erasedReplacement) return null;
                            batch.guarded.put(op, state.erasedReplacement);
                        }
                        batch.machines.add(here);
                    } else if (!batch.add(op, state, false)) return null;
                    if (!batch.rollingBack) {
                        var transformed = batch.transformed.get(op);
                        int bytes = transformed == null ? state.payloadBytes() : SnapshotStore.encodedSize(transformed);
                        if (!budget.plan(batch.live, world, op, bytes, transformed != null)) {
                            budgetFailure = true;
                            return null;
                        }
                    }
                } else if (target.hasTileEntity(op[4] & 15)) {
                    Dimensium.logger.warn(
                            "Edit rejected at {},{},{} for {} meta {}. Missing target tile data",
                            x,
                            y,
                            z,
                            Block.blockRegistry.getNameForObject(target),
                            op[4]);
                    return null;
                }
                Block old = world.getBlock(x, y, z);
                int meta = world.getBlockMetadata(x, y, z);
                int id = Block.getIdFromBlock(old);
                if (old.hasTileEntity(meta)) {
                    // Undo of a 256x256 RGB mosaic must not consume 65,536 session handles.
                    if (expectedTile == 0 && !checkedCut && TileMaterial.valid(old, meta, TileMaterial.RGB, 0)) {
                        var tile = world.getTileEntity(x, y, z);
                        if (tile != null && LITTLE.equals(tile.getClass().getName())) {
                            int color = TileMaterial.compactColor(extract(tile, true));
                            if (color >= 0) {
                                before[i] = new int[] {x, y, z, id, meta, color, TileMaterial.RGB};
                                continue;
                            }
                        }
                    }
                    int key = nextHistoryKey--;
                    if (!capture(world, key, x, y, z, batch.replay, true)) {
                        if (forced
                                && backupForErase(
                                        world, key, Vec3DInt.from(x, y, z), batch, SourceGuard.packed(op[3], op[4]))) {
                            ops.set(i, failedOperation);
                            before[i] = new int[] {x, y, z, id, meta, key};
                            continue;
                        }
                        var tile = world.getTileEntity(x, y, z);
                        Dimensium.logger.warn(
                                "Edit rejected at {},{},{} on {} meta {}. Cannot preserve tile {} ({} snapshots, {} bytes)",
                                x,
                                y,
                                z,
                                Block.blockRegistry.getNameForObject(old),
                                meta,
                                tile == null ? "missing" : tile.getClass().getName(),
                                saved.size(),
                                weight);
                        return null;
                    }
                    before[i] = new int[] {x, y, z, id, meta, key};
                    State prior = saved.get(key);
                    if (!batch.add(before[i], prior, true)) return null;
                    if (prior.type.startsWith(MachineSnapshot.PREFIX)) {
                        String descriptor = prior.type.substring(MachineSnapshot.PREFIX.length());
                        if (CraftingTransfer.cpu(descriptor))
                            batch.crafting.source(prior.pos, expectedTile, key, descriptor);
                    }
                    if (checkedCut || expectedTile != 0) {
                        int handle = expectedTile == 0 ? op[5] : expectedTile;
                        if (!batch.sourceMatches(handle, snapshotForEdit(handle), prior)) return null;
                    }
                } else {
                    if (checkedCut || expectedTile != 0) return null;
                    before[i] = new int[] {x, y, z, id, meta};
                }
            }
            failedOperation = null;
            if (!batch.crafting.prepare(world, ops, batch.replay, cpuHistory)) {
                cpuFailure = true;
                var p = batch.crafting.failure;
                if (p != null) failedOperation = new int[] {p.x(), p.y(), p.z()};
                Dimensium.logger.warn(
                        "Cannot move crafting CPU. Select the complete cluster once and keep its requester on the original network.");
                return null;
            }
            if (!batch.complete()) {
                var p = batch.failure;
                if (p != null) failedOperation = new int[] {p.x(), p.y(), p.z()};
                deviceFailure = batch.boundItem;
                if (deviceFailure) Dimensium.logger.warn("Cannot duplicate or delete a bound AE2 item at {}", p);
                else
                    Dimensium.logger.warn(
                            "Edit rejected because the selection includes only part of a linked structure at {}", p);
                return null;
            }
            failedOperation = budget.overflow(batch.transformed, batch.live, world);
            if (failedOperation == null && !batch.rollingBack)
                failedOperation = batch.live.finishPlan(before, ops, budget.limit, batch.groupedChunks);
            if (failedOperation != null) {
                budgetFailure = true;
                return null;
            }
            ready = true;
            return before;
        } catch (RuntimeException e) {
            Dimensium.logger.warn("Cannot validate edit before writing", e);
            return null;
        } finally {
            if (!ready) {
                while (nextHistoryKey < initialKey) saved.remove(++nextHistoryKey);
                weight = initialWeight;
            }
        }
    }

    // Large terrain jobs send only references to server-validated, reusable palette entries.
    int terrainBytes(int[] row) {
        Block block = Block.getBlockById(row[3]);
        if (block == null || !block.hasTileEntity(row[4])) return -1;
        if (row.length == 7)
            return TileMaterial.valid(block, row[4], row[6], row[5]) ? ChunkNbtBudget.GENERATED_BYTES : -1;
        State state = saved.get(row[5]);
        if (state == null || state.block != block || state.meta != row[4] || DATA.equals(state.type)) return -1;
        Batch batch = new Batch();
        batch.actor = actor;
        batch.trusted = trusted;
        if (!batch.add(row, state, false) || !batch.complete()) return -1;
        var tag = batch.transformed.get(row);
        return (tag == null ? state.payloadBytes() : SnapshotStore.encodedSize(tag)) + ChunkNbtBudget.COORDINATE_BYTES;
    }

    static boolean matchesCompactColor(State template, int color) {
        return template != null
                && LITTLE.equals(template.type)
                && color >= 0
                && TileMaterial.compactColor(template.data) == color;
    }

    private boolean matchesTerrain(int[] row, int[] before) {
        if (before.length < 6 || before[3] != row[3] || before[4] != row[4]) return false;
        if (before.length == 7 && before[6] == TileMaterial.RGB)
            return row.length == 6 && matchesCompactColor(saved.get(row[5]), before[5]);
        State current = saved.get(before[5]);
        if (current == null) return false;
        if (row.length == 7) {
            if (!ARCH.equals(current.type) || !TileMaterial.shapeCode(row[6])) return false;
            var expected = TileMaterial.shapeTag(row[5], row[6]);
            var actual = current.data;
            return actual.getInteger("Shape") == expected.getInteger("Shape")
                    && actual.getInteger("BaseData") == expected.getInteger("BaseData")
                    && actual.getString("BaseName").equals(expected.getString("BaseName"))
                    && actual.getInteger("side") == expected.getInteger("side")
                    && actual.getInteger("turn") == expected.getInteger("turn")
                    && actual.getInteger("offsetX") == 0
                    && actual.getInteger("Disconnected") == 0
                    && actual.getString("Name2").isEmpty();
        }
        var original = saved.get(row[5]);
        if (original == null || !original.type.equals(current.type)) return false;
        return original.data.equals(current.data)
                || MachineSnapshot.onlyRuntimeChanged(original.type, original.data, current.data);
    }

    /** Undo/redo needs a rollback copy only until the replay returns. */
    boolean replay(World world, List<int[]> ops) {
        return replay(world, ops, null);
    }

    boolean replay(World world, List<int[]> ops, int[] expectedTerrain) {
        return replay(world, ops, expectedTerrain, false);
    }

    boolean replay(World world, List<int[]> ops, int[] expectedTerrain, boolean rollback) {
        return replay(world, ops, expectedTerrain, rollback, null);
    }

    boolean replay(World world, List<int[]> ops, int[] expectedTerrain, boolean rollback, ChunkTileUsage live) {
        int initialKey = nextHistoryKey, initialWeight = weight;
        try {
            Batch batch = new Batch();
            batch.replay = true;
            batch.verifyWrites = rollback;
            batch.rollingBack = rollback;
            if (live != null) batch.live = live;
            int[][] before = prepare(world, ops, batch);
            return before != null
                    && (expectedTerrain == null || before.length == 1 && matchesTerrain(expectedTerrain, before[0]))
                    && ServerEditQueue.applyImmediately(world, this, ops, before, batch);
        } finally {
            while (nextHistoryKey < initialKey) saved.remove(++nextHistoryKey);
            weight = initialWeight;
        }
    }

    void restore(World world, int[] op, Batch batch) {
        if (forceReplace(op)) return;
        State state;
        if (op.length == 7 && op[6] == TileMaterial.EMPTY_FIXTURE) {
            var tile = world.getTileEntity(op[0], op[1], op[2]);
            String expected = TileMaterial.defaultTile(
                    Block.getBlockById(op[3]).getClass().getName());
            if (tile == null || !tile.getClass().getName().equals(expected))
                throw new IllegalStateException("Wrong default tile");
            if (LampFixture.directional(expected)) {
                var defaults = new NBTTagCompound();
                tile.writeToNBT(defaults);
                if (op[5] != 0) {
                    var transform = new TileTransform(op[5]);
                    if (LampFixture.ARC.equals(expected)) LampFixture.rotateArc(defaults, op[4], transform);
                    else LampFixture.rotateDirection(expected, defaults, transform);
                    tile.readFromNBT(defaults);
                }
                if (LampFixture.ELECTRIC.equals(expected)) placedLamps.put(tile, LampFixture.electric(defaults, false));
                else if (!LampFixture.ARC.equals(expected)) placedLamps.put(tile, fixture(defaults, false));
            }
            tile.markDirty();
            world.markBlockForUpdate(op[0], op[1], op[2]);
            return;
        }
        if (op.length > 6 && TileMaterial.generated(op[6])) {
            boolean rgb = op[6] == TileMaterial.RGB;
            state = new State(
                    Block.getBlockById(op[3]),
                    op[4],
                    rgb ? LITTLE : ARCH,
                    rgb ? TileMaterial.colorTag(op[5]) : TileMaterial.shapeTag(op[5], op[6]),
                    Vec3DInt.from(op[0], op[1], op[2]));
        } else state = saved.get(op[5]);
        NBTTagCompound tag =
                (NBTTagCompound) batch.transformed.getOrDefault(op, state.data).copy();
        tag.setInteger("x", op[0]);
        tag.setInteger("y", op[1]);
        tag.setInteger("z", op[2]);
        if (FLOWER_POT.equals(state.type)) {
            var plant = tag.hasKey("Plant")
                    ? (net.minecraft.item.Item) net.minecraft.item.Item.itemRegistry.getObject(tag.getString("Plant"))
                    : null;
            if (plant == null && tag.hasKey("Plant")) throw new IllegalStateException("Missing flower pot plant");
            tag.setInteger("Item", plant == null ? 0 : net.minecraft.item.Item.getIdFromItem(plant));
        }
        if (MultipartTiles.TYPE.equals(state.type)) {
            MultipartTiles.restore(world, tag);
            world.markBlockForUpdate(op[0], op[1], op[2]);
            return;
        }
        TileEntity tile = world.getTileEntity(op[0], op[1], op[2]);
        if (state.type.startsWith(ERASED)) {
            if (tile == null
                    || !state.type.equals(ERASED + world.provider.dimensionId
                            + "/"
                            + tile.getClass().getName())
                    || !state.pos.equals(Vec3DInt.from(op[0], op[1], op[2])))
                throw new IllegalStateException("Unexpected erase history target");
            tile.readFromNBT((NBTTagCompound) tag.copy());
            var restored = new NBTTagCompound();
            tile.writeToNBT(restored);
            if (!TrustedTile.restored(tag, restored))
                throw new IllegalStateException("Erase backup failed verification");
            tile.markDirty();
            world.markBlockForUpdate(op[0], op[1], op[2]);
            return;
        }
        String actual = tile == null ? "" : GridSnapshot.tileClass(tile.getClass());
        boolean machine = state.type.startsWith(MachineSnapshot.PREFIX);
        String descriptor = machine ? state.type.substring(MachineSnapshot.PREFIX.length()) : "";
        boolean raw = state.type.startsWith(TrustedTile.PREFIX);
        if (tile == null
                || !(machine
                        ? MachineSnapshot.matches(descriptor, actual)
                        : raw
                                ? state.type.equals(TrustedTile.PREFIX + actual) && TrustedTile.eligible(tile)
                                : state.type.equals(actual))) {
            throw new IllegalStateException("Expected " + state.type + " at " + op[0] + "," + op[1] + "," + op[2]);
        }
        if (machine) {
            if (GregTechParts.kind(descriptor) == GregTechParts.Kind.SLAVE)
                MachineLinks.restore(tag, Vec3DInt.from(op[0], op[1], op[2]));
            if (GregTechParts.kind(descriptor) == GregTechParts.Kind.TELEPORTER)
                MachineLinks.absoluteTarget(tag, Vec3DInt.from(op[0], op[1], op[2]), world.provider.dimensionId);
            if (GridLinks.radio(descriptor))
                GridLinks.absolute(tag, Vec3DInt.from(op[0], op[1], op[2]), world.provider.dimensionId);
            GridSnapshot.identity(descriptor, tag, tile);
            if (GridSnapshot.supported(descriptor) || tag.hasKey("proxy")) {
                if (batch.gridIds == null) throw new IllegalStateException("Missing AE2 grid allocator");
                GridSnapshot.nodes(descriptor, tag, batch.gridIds);
            }
        }
        boolean opaque = raw || machine && !GregTechParts.gt(descriptor) && !GridSnapshot.supported(descriptor);
        if (SecurityDevices.supported(state.type) && !tag.hasKey("oc:node")) {
            // Overlay portable values onto a fresh device so its own node and defaults survive.
            var fresh = new NBTTagCompound();
            tile.writeToNBT(fresh);
            for (Object key : tag.func_150296_c())
                fresh.setTag(key.toString(), tag.getTag(key.toString()).copy());
            tag = fresh;
        }
        if (!DATA.equals(state.type) || tag.hasKey("oc:node"))
            tile.readFromNBT(opaque ? (NBTTagCompound) tag.copy() : tag);
        if (!machine && !raw && !nativeAdapter(state.type)) {
            NBTTagCompound actualFields = new NBTTagCompound();
            tile.writeToNBT(actualFields);
            if (!TrustedTile.restored(tag, actualFields))
                throw new IllegalStateException("Decorative tile lost fields");
        }
        if (opaque || machine) {
            var actualData = new NBTTagCompound();
            tile.writeToNBT(actualData);
            if (opaque && !TrustedTile.restored(tag, actualData))
                throw new IllegalStateException(
                        "Tile did not retain the supplied NBT at " + op[0] + "," + op[1] + "," + op[2]);
            if (machine) {
                String restored = MachineSnapshot.describe(tile, actualData);
                boolean legacy = descriptor.equals(MachineSnapshot.GT)
                        && restored != null
                        && GregTechParts.kind(restored) == GregTechParts.Kind.BASIC;
                if ((!legacy && !descriptor.equals(restored))
                        || !MachineSnapshot.retained(state.data, actualData)
                        || !MachineSnapshot.sameOrientation(descriptor, tag, actualData))
                    throw new IllegalStateException("Machine did not restore its saved state");
                batch.neighbors.machine(Vec3DInt.from(op[0], op[1], op[2]));
            }
        }
        if (FLOOD.equals(state.type) || SMALL_FLOOD.equals(state.type)) placedLamps.put(tile, fixture(tag, false));
        if (LampFixture.ELECTRIC.equals(state.type)) placedLamps.put(tile, LampFixture.electric(tag, false));
        if (LITTLE.equals(state.type) && !LittleTileLinks.matchesTileCount(tile, tag.getInteger("tilesCount"))) {
            throw new IllegalStateException("LittleTiles could not restore all microblocks");
        }
        if (SecurityDevices.supported(state.type)) {
            var savedDevice = new NBTTagCompound();
            tile.writeToNBT(savedDevice);
            if (!SecurityDevices.matches(state.type, tag, savedDevice))
                throw new IllegalStateException("OpenSecurity did not restore device settings");
        }
        if (PIPE.equals(state.type)) {
            var savedPipe = new NBTTagCompound();
            tile.writeToNBT(savedPipe);
            if (!supported(tile) || !GregTechParts.retainedPipe(tag, savedPipe))
                throw new IllegalStateException("GregTech did not restore the pipe settings");
            batch.neighbors.machine(Vec3DInt.from(op[0], op[1], op[2]));
        }
        tile.markDirty();
        world.markBlockForUpdate(op[0], op[1], op[2]);
    }
}

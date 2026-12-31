/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.Locale;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;

/**
 * The block registry name is shared by many unrelated GregTech machines. Bind each
 * snapshot to its MetaTileEntity as well as its ID before accepting server-side NBT.
 */
final class GregTechParts {

    static final String PIPE = "gregtech.api.metatileentity.BaseMetaPipeEntity";
    private static final String IMPL = "gregtech.api.metatileentity.implementations.";
    private static final String ME = "gregtech.common.tileentities.machines.";

    private GregTechParts() {}

    enum Kind {
        BASIC,
        POWER,
        MULTI,
        HATCH,
        WIRELESS,
        LINKED_BUS,
        TELEPORTER,
        ME_HATCH,
        MASTER,
        SLAVE,
        STRUCTURAL_PIPE,
        FLUID_PIPE,
        ITEM_PIPE,
        CABLE,
        OTHER
    }

    // These meta pipes store connections and transient activity, with no portable inventory of their own.
    // Match exact classes so that a subclass adding storage does not inherit the adapter.
    static boolean structuralPipe(String type) {
        return switch (type) {
            case "tectech.thing.metaTileEntity.pipe.MTEPipeData",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeLaser",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeBlockLaser",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeLaserMirror",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeBlockData",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeBECBlock",
                    "tectech.thing.metaTileEntity.pipe.MTEPipeBEC",
                    "gtnhlanth.common.beamline.MTEBeamlinePipe",
                    "gregtech.common.tileentities.machines.multi.nanochip.MTEVacuumConveyorPipe" -> true;
            default -> false;
        };
    }

    static final String DEBUG_POWER = "tectech.thing.metaTileEntity.single.MTEDebugPowerGenerator";

    static Kind classify(Class<?> type) {
        // This generator extends MTETieredMachineBlock directly. Do not opt all tiered machines in.
        if (DEBUG_POWER.equals(type.getName())) return Kind.POWER;
        if (structuralPipe(type.getName())) return Kind.STRUCTURAL_PIPE;
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            var kind = known(c.getName());
            if (kind != Kind.OTHER) return kind;
        }
        return Kind.OTHER;
    }

    static Kind known(String name) {
        return switch (name) {
            case "ggfab.mte.MTELinkedInputBus" -> Kind.LINKED_BUS;
            case ME + "basic.MTETeleporter" -> Kind.TELEPORTER;
            case IMPL + "MTEBasicMachine" -> Kind.BASIC;
            case IMPL + "MTEBasicGenerator", IMPL + "MTEBasicBatteryBuffer", IMPL + "MTETransformer" -> Kind.POWER;
            case IMPL + "MTEMultiBlockBase" -> Kind.MULTI;
            case IMPL + "MTEHatch" -> Kind.HATCH;
            case IMPL + "MTEWirelessEnergy",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessDynamoMulti",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessMulti",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessComputationInput",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessComputationOutput",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessDataItemsInput",
                    "tectech.thing.metaTileEntity.hatch.MTEHatchWirelessDataItemsOutput" -> Kind.WIRELESS;
            case ME + "MTEHatchInputBusME",
                    ME + "MTEHatchInputME",
                    ME + "outputme.MTEHatchOutputBusME",
                    ME + "outputme.MTEHatchOutputME" -> Kind.ME_HATCH;
            case ME + "MTEHatchCraftingInputME" -> Kind.MASTER;
            case ME + "MTEHatchCraftingInputSlave" -> Kind.SLAVE;
            case IMPL + "MTEFluidPipe" -> Kind.FLUID_PIPE;
            case IMPL + "MTEItemPipe" -> Kind.ITEM_PIPE;
            case IMPL + "MTECable" -> Kind.CABLE;
            default -> Kind.OTHER;
        };
    }

    static Kind kind(String descriptor) {
        if (descriptor.equals(MachineSnapshot.GT)) return Kind.BASIC;
        int split = descriptor.indexOf('#');
        if (split < 0) return Kind.OTHER;
        return Kind.valueOf(descriptor.substring(split + 1, descriptor.indexOf(':', split + 1)));
    }

    private static String descriptor(String tile, Class<?> machine) {
        var kind = classify(machine);
        if (kind == Kind.STRUCTURAL_PIPE && !PIPE.equals(tile)) return null;
        if (kind == Kind.OTHER) return null;
        String name = machine.getName().toLowerCase(Locale.ROOT);
        if ((name.contains("wireless") && kind != Kind.WIRELESS)
                || name.contains("tesseract")
                || (name.contains("linkedinputbus") && kind != Kind.LINKED_BUS)
                || (name.contains("teleport") && kind != Kind.TELEPORTER)
                || name.contains("quantumbridge")) return null;
        return tile + "#" + kind + ":" + machine.getName();
    }

    static String describe(TileEntity tile, int id) {
        try {
            var type = tile.getClass();
            if (((Number) type.getMethod("getMetaTileID").invoke(tile)).intValue() != id) return null;
            var machine = type.getMethod("getMetaTileEntity").invoke(tile);
            return machine == null ? null : descriptor(type.getName(), machine.getClass());
        } catch (ReflectiveOperationException | LinkageError failure) {
            return null;
        }
    }

    static Kind pipeKind(int id) {
        try {
            var registry = (Object[]) Class.forName("gregtech.api.GregTechAPI")
                    .getField("METATILEENTITIES")
                    .get(null);
            if (id > 0 && id < registry.length && registry[id] != null) return classify(registry[id].getClass());
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return Kind.OTHER;
        }
        return Kind.OTHER;
    }

    static boolean retainedPipe(NBTTagCompound expected, NBTTagCompound actual) {
        for (String key : new String[] {
            "mID",
            "mColor",
            "mWorks",
            "mConnections",
            "mDisableInput",
            "mStrongRedstone",
            "mRedstoneSided",
            "mLastReceivedFrom",
            "mInventory"
        }) {
            if (expected.hasKey(key) && !expected.getTag(key).equals(actual.getTag(key))) return false;
        }
        for (Object key : expected.func_150296_c()) {
            String field = key.toString();
            if ((field.startsWith("mFluid") || field.equals("mCoverSides") || field.equals("mCoverData"))
                    && !expected.getTag(field).equals(actual.getTag(field))) return false;
        }
        if (!expected.hasKey("gt.covers")) return true;
        return sameCovers(expected, actual);
    }

    // GT serializes covers in side order, which changes after a rotation or mirror.
    private static boolean sameCovers(NBTTagCompound expected, NBTTagCompound actual) {
        if (!expected.hasKey("gt.covers", 9) || !actual.hasKey("gt.covers", 9)) return false;
        var left = (NBTTagList) expected.getTag("gt.covers");
        var right = (NBTTagList) actual.getTag("gt.covers");
        if (left.tagCount() != right.tagCount() || left.tagCount() > 6) return false;
        if (left.tagCount() == 0) return true;
        if (left.func_150303_d() != 10 || right.func_150303_d() != 10) return false;
        int seen = 0;
        for (int i = 0; i < left.tagCount(); i++) {
            var cover = left.getCompoundTagAt(i);
            if (!cover.hasKey("s", 1)) return false;
            int side = cover.getByte("s");
            if (side < 0 || side >= 6 || (seen & (1 << side)) != 0) return false;
            seen |= 1 << side;
            boolean found = false;
            for (int j = 0; j < right.tagCount(); j++) if (cover.equals(right.getCompoundTagAt(j))) found = true;
            if (!found) return false;
        }
        return true;
    }

    static boolean registered(String name, int id) {
        try {
            var entries = (Object[]) Class.forName("gregtech.api.GregTechAPI")
                    .getField("METATILEENTITIES")
                    .get(null);
            if (id <= 0 || id >= entries.length || entries[id] == null) return false;
            if (name.equals(MachineSnapshot.GT)) return classify(entries[id].getClass()) == Kind.BASIC;
            int split = name.indexOf('#');
            return split >= 0 && name.equals(descriptor(name.substring(0, split), entries[id].getClass()));
        } catch (ReflectiveOperationException | LinkageError error) {
            return false;
        }
    }

    static boolean gt(String name) {
        return name.equals(MachineSnapshot.GT)
                || name.startsWith(MachineSnapshot.GT + "#")
                || name.startsWith(PIPE + "#");
    }

    static void turn(NBTTagCompound tag, TileTransform transform, Kind kind) {
        if (tag.hasKey("eRotation") || tag.hasKey("eFlip")) ControllerFacing.turn(tag, transform);
        MachineSnapshot.turn(tag, transform);
        for (String key : new String[] {"mConnections", "mDisableInput", "mStrongRedstone"}) {
            if (tag.hasKey(key, 1)) tag.setByte(key, (byte) transform.sides(tag.getByte(key) & 255));
        }
        if (tag.hasKey("mLastReceivedFrom", 1)) {
            int from = tag.getByte("mLastReceivedFrom") & 255;
            if (kind == Kind.FLUID_PIPE) tag.setByte("mLastReceivedFrom", (byte) transform.sides(from));
            if (kind == Kind.ITEM_PIPE && from < 6) tag.setByte("mLastReceivedFrom", (byte) transform.facing(from));
        }
        if (tag.hasKey("mRedstoneSided", 7)) {
            byte[] old = tag.getByteArray("mRedstoneSided"), sides = old.clone();
            if (sides.length < 6) throw new IllegalArgumentException("Invalid GT side data");
            for (int i = 0; i < 6; i++) sides[transform.facing(i)] = old[i];
            tag.setByteArray("mRedstoneSided", sides);
        }
        for (String key : new String[] {"mCoverSides", "mCoverData"}) {
            if (!tag.hasKey(key, 11)) continue;
            int[] original = tag.getIntArray(key);
            if (original.length != 6) throw new IllegalArgumentException("Invalid GT cover array");
            int[] rotated = new int[6];
            for (int i = 0; i < 6; i++) rotated[transform.facing(i)] = original[i];
            tag.setIntArray(key, rotated);
        }
        if (tag.hasKey("gt.covers") && !sameCovers(tag, tag)) throw new IllegalArgumentException("Invalid GT covers");
        var covers = tag.getTagList("gt.covers", 10);
        for (int i = 0; i < covers.tagCount(); i++) {
            var cover = covers.getCompoundTagAt(i);
            if (!cover.hasKey("s", 1)) throw new IllegalArgumentException("Unknown GT cover side");
            cover.setByte("s", (byte) transform.facing(cover.getByte("s")));
        }
    }
}

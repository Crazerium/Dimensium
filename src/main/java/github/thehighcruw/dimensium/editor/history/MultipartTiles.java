/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Compatibility with ForgeMultipart's generated tile classes and their serialized part slots. */
final class MultipartTiles {

    static final String TYPE = "codechicken.multipart.TileMultipart";
    private static final String[] CORNERS = {"---", "-+-", "--+", "-++", "+--", "++-", "+-+", "+++"};
    private static final String[] EDGES = {
        "-Y-", "-Y+", "+Y-", "+Y+", "--Z", "+-Z", "-+Z", "++Z", "X--", "X+-", "X-+", "X++"
    };
    // Tangent directions for the four local rotations of a gate on each support face.
    private static final int[][] TANGENT = {
        {3, 4, 2, 5}, {3, 5, 2, 4}, {1, 5, 0, 4}, {1, 4, 0, 5}, {1, 2, 0, 3}, {1, 3, 0, 2}
    };

    private MultipartTiles() {}

    static boolean isMultipart(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) if (TYPE.equals(c.getName())) return true;
        return false;
    }

    private static int slot(int slot, String[] slots, TileTransform transform) {
        if (slot >= slots.length) throw new IllegalArgumentException("Invalid multipart slot");
        String source = slots[slot];
        char[] result = new char[3];
        for (int i = 0; i < 3; i++) {
            int target = transform.axis(i);
            char sign = source.charAt(i);
            result[target] = sign == '-' || sign == '+'
                    ? ((sign == '+') != transform.negative(target) ? '+' : '-')
                    : "XYZ".charAt(target);
        }
        int index = Arrays.asList(slots).indexOf(new String(result));
        if (index < 0) throw new IllegalArgumentException("Invalid transformed slot");
        return index;
    }

    static boolean remap(NBTTagCompound root, TileTransform transform) {
        NBTTagList parts = root.getTagList("parts", 10);
        if (parts.tagCount() < 1 || parts.tagCount() > 64) return false;
        for (int i = 0; i < parts.tagCount(); ++i) {
            var part = parts.getCompoundTagAt(i);
            String id = part.getString("id");
            switch (id) {
                case "mcr_face", "mcr_hllw", "mcr_cnr", "mcr_edge", "mcr_post" -> {
                    int shape = part.getByte("shape") & 255;
                    if ((shape >> 4) == 0 || !part.hasKey("material", 8)) return false;
                    int side = shape & 15;
                    int mapped =
                            switch (id) {
                                case "mcr_cnr" -> slot(side, CORNERS, transform);
                                case "mcr_edge" -> slot(side, EDGES, transform);
                                case "mcr_post" -> transform.facing(side * 2) / 2;
                                default -> transform.facing(side);
                            };
                    part.setByte("shape", (byte) ((shape & 240) | mapped));
                }
                case "pr_redwire", "pr_insulated", "pr_bundled", "pr_pwrlow" -> {
                    if (!part.hasKey("side", 1)) return false;
                    part.setByte("side", (byte) transform.facing(part.getByte("side")));
                }
                case "pr_fredwire", "pr_finsulated", "pr_fbundled", "pr_fpwrlow" -> {
                    /* centred */
                }
                case "pr_sgate", "pr_igate", "pr_bgate", "pr_agate", "pr_tgate" -> {
                    int orientation = part.getByte("orient") & 255;
                    if (!part.hasKey("orient", 1) || orientation >= 24) return false;
                    int face = transform.facing(orientation >> 2);
                    int tangent = transform.facing(TANGENT[orientation >> 2][orientation & 3]);
                    for (int rot = 0; rot < 4; rot++)
                        if (TANGENT[face][rot] == tangent) part.setByte("orient", (byte) (4 * face + rot));
                }
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    static void restore(World world, NBTTagCompound tag) {
        try {
            Class<?> type = Class.forName(TYPE);
            TileEntity tile = (TileEntity)
                    type.getMethod("createFromNBT", NBTTagCompound.class).invoke(null, tag);
            if (tile == null
                    || ((List<?>) type.getMethod("jPartList").invoke(tile)).size()
                            != tag.getTagList("parts", 10).tagCount())
                throw new IllegalStateException("Incomplete multipart restore");
            var sync = Class.forName("codechicken.multipart.MultipartHelper")
                    .getMethod("sendDescPacket", World.class, TileEntity.class);
            world.removeTileEntity(tile.xCoord, tile.yCoord, tile.zCoord);
            world.setTileEntity(tile.xCoord, tile.yCoord, tile.zCoord, tile);
            type.getMethod("onChunkLoad").invoke(tile);
            tile.markDirty();
            sync.invoke(null, world, tile);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot restore multipart", e);
        }
    }
}

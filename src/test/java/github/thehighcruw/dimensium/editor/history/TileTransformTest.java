/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class TileTransformTest {

    private static final int TURN = TileTransform.encode(Mat3DFloat.fromEulerDeg(0, 90, 0), Vec3DFloat.ONE);

    @Test
    public void quarterTurnsAndMirrorsRemapCableAndLightSides() {
        TileTransform turn = new TileTransform(TURN);
        assertEquals(2, turn.facing(5));
        assertEquals(5, turn.facing(3));
        assertEquals(0x84, turn.sides(0xa0));
        assertEquals(4, new TileTransform(1).facing(5));
        assertEquals(1, new TileTransform(2).facing(0));
        assertEquals(48, TileTransform.encode(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE));
        assertEquals(48, TileTransform.encode(Mat3DFloat.IDENTITY, Vec3DFloat.from(1, 2, 1)));
        assertEquals(4, TileTransform.encode(Mat3DFloat.IDENTITY, Vec3DFloat.from(1, 1, -1)));
    }

    @Test
    public void everyShapeOrientationSurvivesFullTurnsAndDoubleReflections() {
        for (int i = 0; i < 24; i++) {
            NBTTagCompound shape = new NBTTagCompound();
            shape.setByte("side", (byte) (i / 4));
            shape.setByte("turn", (byte) (i % 4));
            shape.setByte("offsetX", (byte) 3);
            shape.setInteger("Disconnected", 37);
            NBTTagCompound original = (NBTTagCompound) shape.copy();
            for (int j = 0; j < 4; j++) new TileTransform(TURN).architecture(shape);
            assertEquals(original, shape);
            for (int j = 0; j < 3; j++) {
                new TileTransform(1 << j).architecture(shape);
                new TileTransform(1 << j).architecture(shape);
                assertEquals(original, shape);
            }
        }
    }

    private static NBTTagCompound part(boolean main, int x) {
        NBTTagCompound tile = new NBTTagCompound(), p = new NBTTagCompound();
        tile.setInteger("tilesCount", 1);
        tile.setTag("t0", p);
        p.setString("tID", "BlockTileBlock");
        p.setBoolean("isStructure", true);
        p.setBoolean("main", main);
        p.setInteger("bSize", 1);
        for (String a : new String[] {"X", "Y", "Z"}) {
            p.setInteger("bBox0min" + a, a.equals("X") ? x : 0);
            p.setInteger("bBox0max" + a, a.equals("X") ? x + 3 : 16);
            p.setInteger((main ? "i0" : "") + "coord" + a, a.equals("X") ? (main ? 1 : -1) : 0);
            p.setInteger((main ? "i0" : "") + "pos" + a.toLowerCase(java.util.Locale.ROOT), a.equals("X") ? 8 - x : 0);
        }
        if (main) {
            p.setString("id", "door");
            p.setInteger("count", 1);
            p.setInteger("axis", 1);
            p.setInteger("ndirection", 3);
            p.setInteger("avx", 0);
            p.setInteger("avy", 0);
            p.setInteger("avz", 0);
        }
        return tile;
    }

    @Test
    public void fullDoorRelinksUsingMirroredMinimumCorners() {
        NBTTagCompound left = part(true, 2), right = part(false, 6);
        NBTTagCompound root = (NBTTagCompound) left.copy(), child = (NBTTagCompound) right.copy();
        LittleTileLinks links = new LittleTileLinks();
        links.add(Vec3DInt.ZERO, left, root, TURN);
        links.add(Vec3DInt.from(0, 0, -1), right, child, TURN);
        assertTrue(links.complete());
        assertEquals(-1, root.getCompoundTag("t0").getInteger("i0coordZ"));
        assertEquals(7, root.getCompoundTag("t0").getInteger("i0posz"));
        assertEquals(11, child.getCompoundTag("t0").getInteger("posz"));
        assertEquals(5, root.getCompoundTag("t0").getInteger("ndirection"));
        assertEquals(3, left.getCompoundTag("t0").getInteger("ndirection"));
    }

    @Test
    public void structureListMayIncludeTheRootItself() {
        for (String kind : new String[] {"fixed", "chair", "bed", "door", "ladder"}) {
            NBTTagCompound left = part(true, 2), right = part(false, 6);
            NBTTagCompound main = left.getCompoundTag("t0");
            main.setString("id", kind);
            main.setInteger("count", 2);
            for (String axis : new String[] {"X", "Y", "Z"}) {
                main.setInteger("i1coord" + axis, 0);
                main.setInteger("i1pos" + axis.toLowerCase(java.util.Locale.ROOT), axis.equals("X") ? 2 : 0);
            }
            assertTrue(LittleTileLinks.supported(left));
            LittleTileLinks links = new LittleTileLinks();
            NBTTagCompound copy = (NBTTagCompound) left.copy();
            links.add(Vec3DInt.ZERO, left, copy, 1);
            links.add(Vec3DInt.from(-1, 0, 0), right, (NBTTagCompound) right.copy(), 1);
            assertTrue(links.complete());
            assertEquals(11, copy.getCompoundTag("t0").getInteger("i1posx"));
            assertEquals(7, copy.getCompoundTag("t0").getInteger("i0posx"));
        }
    }

    @Test
    public void neitherHalfOfADoorMayBeCopiedAlone() {
        for (boolean main : new boolean[] {true, false}) {
            NBTTagCompound half = part(main, main ? 2 : 6);
            LittleTileLinks links = new LittleTileLinks();
            links.add(Vec3DInt.ZERO, half, half, 0);
            assertFalse(links.complete());
        }
    }

    @Test
    public void batchKeepsDoorTogetherWithMatchingUndoRows() {
        TileSnapshots.Batch batch = new TileSnapshots.Batch();
        NBTTagCompound left = part(true, 2), right = part(false, 6);
        batch.sources.add(Vec3DInt.ZERO, left, left, 0);
        batch.sources.add(Vec3DInt.from(1, 0, 0), right, right, 0);
        assertTrue(batch.sources.complete());
        java.util.List<int[]> ops = new java.util.ArrayList<>();
        int[][] before = new int[3000][];
        for (int i = 0; i < before.length; i++) {
            int x = i == 17 ? 0 : i == 2999 ? 1 : i + 2;
            ops.add(new int[] {x, 0, 0, 0, 0});
            before[i] = new int[] {x, 0, 0, 1, 0};
        }
        assertEquals(2, batch.groupLinked(ops, before));
        assertEquals(0, ops.get(0)[0]);
        assertEquals(1, ops.get(1)[0]);
        for (int i = 0; i < before.length; i++) assertEquals(ops.get(i)[0], before[i][0]);
        assertEquals(3000, ops.stream().map(row -> row[0]).distinct().count());
    }

    @Test
    public void archiveIsCheckedBeforeReadingBlockData() throws Exception {
        byte[] key = new byte[32];
        NBTTagCompound original = part(true, 2);
        byte[] payload = TileArchive.seal(original, key);
        assertEquals(original, TileArchive.open(payload, key));
        payload[0] ^= 1;
        try {
            TileArchive.open(payload, key);
            fail("Damaged archive accepted");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("damaged"));
        }
    }

    @Test
    public void diagonalDoorRebuildsSplitPartsAndBothDirections() {
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE);
        for (boolean includeSelf : new boolean[] {false, true}) {
            var root = part(true, 2);
            var child = part(false, 6);
            var original = root.getCompoundTag("t0");
            if (includeSelf) {
                original.setInteger("count", 2);
                for (String a : new String[] {"X", "Y", "Z"}) {
                    original.setInteger("i1coord" + a, 0);
                    original.setInteger("i1pos" + a.toLowerCase(java.util.Locale.ROOT), a.equals("X") ? 2 : 0);
                }
            }
            var batch = new TileSnapshots.Batch();
            int[] a = {8, 40, 9, 1, 0, 1, code}, b = {9, 40, 8, 1, 0, 2, code};
            assertTrue(batch.add(
                    b, new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, child, Vec3DInt.from(1, 0, 0)), false));
            assertTrue(
                    batch.add(a, new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, root, Vec3DInt.ZERO), false));
            assertTrue(batch.complete());
            var main = batch.transformed.get(a);
            var other = batch.transformed.get(b);
            assertTrue(main.getInteger("tilesCount") > 1);
            assertEquals(
                    main.getInteger("tilesCount") + other.getInteger("tilesCount") - (includeSelf ? 0 : 1),
                    main.getCompoundTag("t0").getInteger("count"));
            assertEquals(-1, other.getCompoundTag("t0").getInteger("coordX"));
            assertEquals(1, other.getCompoundTag("t0").getInteger("coordZ"));
            assertEquals(
                    TileVisuals.decode("little", TileSnapshots.LITTLE, root)
                            .transform(code)
                            .parts(),
                    TileVisuals.decode("little", TileSnapshots.LITTLE, main).parts());
            assertEquals(includeSelf ? 2 : 1, original.getInteger("count"));
            var verify = new LittleTileLinks();
            verify.add(Vec3DInt.from(8, 40, 9), main, main, 0);
            verify.add(Vec3DInt.from(9, 40, 8), other, other, 0);
            assertTrue(verify.complete());
        }
    }

    @Test
    public void partialDiagonalStructureFailsBeforePlacement() {
        var batch = new TileSnapshots.Batch();
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE);
        assertTrue(batch.add(
                new int[] {10, 20, 30, 1, 0, 1, code},
                new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, part(true, 2), Vec3DInt.ZERO),
                false));
        assertFalse(batch.complete());
    }

    @Test
    public void angledHostsUseUniqueCellsWithoutPushingIntoOtherLayers() {
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE);
        var plan = new TilePlacement(code, Vec3DFloat.ONE);
        assertTrue(plan.unique(52));
        var center = Vec3DFloat.from(10, 64.5f, 10);
        var positions = new java.util.HashSet<Vec3DInt>();
        for (int i = 1; i <= 4; i++) {
            var p = plan.place(i, center);
            assertNotNull(p);
            assertEquals(64, p.y());
            assertTrue(positions.add(p));
        }
        assertNull(plan.place(5, center));
        assertNull(plan.place(1, Vec3DFloat.from(0, 63, 0)));
        assertNull(plan.place(6, Vec3DFloat.from(10, 256, 10)));
    }
}

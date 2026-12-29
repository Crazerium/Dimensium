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
    public void arbitraryCutTurnsTheSurfaceBeforeSamplingAndKeepsOtherMaterials() {
        var wedge = new java.util.ArrayList<LittleMesh.Triangle>();
        // Unit triangular prism occupying x + y <= 1.
        var points = new LittleMesh.Vertex[6];
        for (int z = 0; z < 2; z++) {
            points[3 * z] = new LittleMesh.Vertex(0, 0, z);
            points[3 * z + 1] = new LittleMesh.Vertex(1, 0, z);
            points[3 * z + 2] = new LittleMesh.Vertex(0, 1, z);
        }
        for (var face :
                new int[][] {{0, 1, 2}, {3, 5, 4}, {0, 1, 3}, {1, 4, 3}, {1, 4, 2}, {2, 4, 5}, {2, 5, 0}, {0, 5, 3}})
            wedge.add(LittleMesh.Triangle.of(points[face[0]], points[face[1]], points[face[2]]));
        int[] first = new int[4096], second = new int[4096];
        first[8 + 16 * 3 + 256 * 7] = 9;
        assertTrue(LittleMesh.rasterize(wedge, Mat3DFloat.fromEulerDeg(0, 0, 45), Vec3DFloat.ONE, first, 1));
        assertEquals(9, first[8 + 16 * 3 + 256 * 7]);
        assertTrue(LittleMesh.rasterize(wedge, Mat3DFloat.fromEulerDeg(0, 0, 22), Vec3DFloat.ONE, second, 1));
        assertTrue(java.util.stream.IntStream.range(0, 4096)
                        .filter(i -> first[i] != second[i])
                        .count()
                > 100);
        assertEquals(1, first[8 + 16 * 4 + 256 * 7]);
        assertEquals(0, first[8 + 16 * 12 + 256 * 7]);
        assertTrue(MicroRotation.merge(second).size() > 1);
    }

    @Test
    public void mergedFragmentsDoNotRetainClippingInstructions() {
        var cut = part(false, 3).getCompoundTag("t0");
        cutout(cut, 1);
        cut.setInteger("color", 42);
        cut.setTag("cutoutFurtherShapes", new net.minecraft.nbt.NBTTagList());
        MicroRotation.writeBox(cut, new int[] {1, 2, 3, 7, 9, 13});
        assertFalse(cut.hasKey("cutoutType"));
        assertFalse(cut.hasKey("cutoutFurtherShapes"));
        assertEquals(42, cut.getInteger("color"));
        assertTrue(cut.getBoolean("isStructure"));
        assertEquals(2, cut.getInteger("cVecy"));
    }

    private static void cutout(NBTTagCompound tag, int type) {
        tag.setByte("cutoutType", (byte) type);
        tag.setByte("cutoutOrientation", (byte) 0);
        for (String axis : new String[] {"X", "Y", "Z"}) {
            tag.setInteger("cutoutPos" + axis, axis.equals("X") ? -2 : 0);
            tag.setInteger("cutoutSize" + axis, axis.equals("X") ? 8 : 16);
            tag.setBoolean("cutoutNeg" + axis, false);
        }
    }

    @Test
    public void mirrorsMeshRelativeToClipAndRotatesPillarConditions() {
        var tag = part(true, 2).getCompoundTag("t0");
        cutout(tag, 1);
        var extra = new net.minecraft.nbt.NBTTagList();
        var pillar = new NBTTagCompound();
        cutout(pillar, 2);
        pillar.setByte("cutoutFaceStart", (byte) 4);
        pillar.setByte("cutoutFaceEnd", (byte) 2);
        extra.appendTag(pillar);
        tag.setTag("cutoutFurtherShapes", extra);
        var result = (NBTTagCompound) tag.copy();
        new LittleTileLinks.Part(Vec3DInt.ZERO, tag, result, new TileTransform(1), 1);
        assertEquals(11, result.getInteger("bBox0minX"));
        assertEquals(-3, result.getInteger("cutoutPosX"));
        assertEquals(24, result.getByte("cutoutOrientation"));
        var condition = result.getTagList("cutoutFurtherShapes", 10).getCompoundTagAt(0);
        assertTrue(condition.getBoolean("cutoutNegX"));
        assertEquals(5, condition.getByte("cutoutFaceStart"));
        assertEquals(2, condition.getByte("cutoutFaceEnd"));
        assertEquals(0, tag.getByte("cutoutOrientation"));
    }

    @Test
    public void everyCutoutOrientationIsAPermutationUnderMirrorsAndTurns() {
        for (int code = 0; code < 48; code++) {
            var ids = new java.util.HashSet<Integer>();
            for (int id = 0; id < 48; id++) {
                int next = LittleCutout.compose(new TileTransform(code), id);
                assertTrue(ids.add(next));
                for (int i = 0; i < 4; i++) next = LittleCutout.compose(new TileTransform(TURN), next);
                assertEquals(LittleCutout.compose(new TileTransform(code), id), next);
            }
        }
    }

    @Test
    public void diagonalDoorWithCutoutKeepsBothEndsOfLink() {
        var root = part(true, 2);
        cutout(root.getCompoundTag("t0"), 1);
        var child = part(false, 6);
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 62, 0), Vec3DFloat.ONE);
        var batch = new TileSnapshots.Batch();
        int[] a = {4, 10, 5, 1, 0, 1, code}, b = {4, 10, 4, 1, 0, 2, code};
        assertTrue(batch.add(a, new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, root, Vec3DInt.ZERO), false));
        assertTrue(batch.add(
                b, new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, child, Vec3DInt.from(1, 0, 0)), false));
        assertTrue(batch.complete());
        var main = batch.transformed.get(a).getCompoundTag("t0");
        assertNotEquals(0, main.getByte("cutoutOrientation"));
        assertEquals(-1, main.getInteger("i0coordZ"));
        assertEquals(1, batch.transformed.get(b).getCompoundTag("t0").getInteger("coordZ"));
    }

    @Test
    public void diagonalRotationKeepsThinCornerStripInPlacementAndPreview() {
        var host = part(false, 0);
        var strip = host.getCompoundTag("t0");
        strip.setBoolean("isStructure", false);
        strip.setInteger("color", 0x332211);
        strip.setInteger("bBox0maxX", 1);
        strip.setInteger("bBox0maxZ", 1);
        var out = (NBTTagCompound) host.copy();
        int code = TileTransform.placement(Mat3DFloat.fromEulerDeg(0, 45, 0), Vec3DFloat.ONE);
        assertTrue(MicroRotation.apply(host, out, code));
        var preview = TileVisuals.decode("little", TileSnapshots.LITTLE, host).transform(code);
        assertEquals(
                preview.parts(),
                TileVisuals.decode("little", TileSnapshots.LITTLE, out).parts());
        assertEquals(1, preview.parts().size());
        var box = preview.parts().get(0);
        assertEquals(0x332211, box.rgb());
        assertEquals(16, box.maxY() - box.y());
        assertTrue(box.x() != 0 || box.z() != 0);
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
        assertEquals(Vec3DInt.from(10, 20, 30), batch.failure);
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

    @Test
    public void independentStampsRelinkDoorsWithDifferentAngles() {
        var batch = new TileSnapshots.Batch();
        for (int i = 1; i <= 2; i++) {
            int code = TileTransform.stamp(Mat3DFloat.fromEulerDeg(0, i * 27, 0), Vec3DFloat.ONE);
            for (int a = 0; a < 2; a++) {
                int[] op = {10 * i + a, 20, 30, 1, 0, a + 1, code, i};
                assertTrue(TileTransform.requiresApproval(op));
                assertTrue(batch.add(
                        op,
                        new TileSnapshots.State(
                                null, 0, TileSnapshots.LITTLE, part(a == 0, a == 0 ? 2 : 6), Vec3DInt.from(a, 0, 0)),
                        false));
            }
        }
        assertTrue(batch.complete());
        assertNull(batch.failure);
        assertEquals(TURN, TileTransform.stamp(Mat3DFloat.fromEulerDeg(0, 90, 0), Vec3DFloat.ONE));
    }

    @Test
    public void pipelineCompositionPreservesOrientationAndReflections() {
        var turn = Mat3DFloat.fromEulerDeg(0, 90, 0);
        for (int original = 0; original < 48; original++) {
            int code = original;
            for (int step = 0; step < 4; step++) code = TileTransform.compose(code, turn, 0);
            assertEquals(original, code);
            assertEquals(original, TileTransform.compose(TileTransform.compose(code, null, 2), null, 2));
        }
        var diagonal = TileTransform.compose(0, Mat3DFloat.fromEulerDeg(0, 45, 0), 0);
        assertTrue(TileTransform.detailed(diagonal));
        assertEquals(TURN, TileTransform.compose(diagonal, Mat3DFloat.fromEulerDeg(0, 45, 0), 0));
    }

    @Test
    public void containedSolidKeepsNativeFacesAndCanBeRotatedAgain() {
        var tag = TileMaterial.colorTag(0x305070);
        var part = tag.getCompoundTag("t0");
        for (String axis : new String[] {"X", "Y", "Z"}) {
            part.setInteger("bBox0min" + axis, 5);
            part.setInteger("bBox0max" + axis, 11);
        }
        for (var scale : new Vec3DFloat[] {Vec3DFloat.ONE, Vec3DFloat.from(-1, 1, 1)}) {
            int code = TileTransform.precise(Mat3DFloat.fromEulerDeg(22, 33, 44), scale);
            var source = (NBTTagCompound) tag.copy();
            for (int i = 0; i < 2; i++) {
                var out = (NBTTagCompound) source.copy();
                assertTrue(MicroRotation.apply(source, out, code));
                assertEquals(1, out.getInteger("tilesCount"));
                assertEquals(12, out.getCompoundTag("t0").getByte("cutoutType"));
                assertEquals(
                        TileVisuals.decode("little", TileSnapshots.LITTLE, source)
                                .transform(code)
                                .parts(),
                        TileVisuals.decode("little", TileSnapshots.LITTLE, out).parts());
                source = out;
            }
        }
        assertFalse(part.hasKey("cutoutType"));
    }

    @Test
    public void projectedThinCutRetainsItsSpanAndNeverOverwritesAnotherMaterial() {
        var a = new LittleMesh.Vertex(0, 0, 0);
        var b = new LittleMesh.Vertex(.04, 0, 0);
        var c = new LittleMesh.Vertex(0, 1, 0);
        var d = new LittleMesh.Vertex(.04, 1, 0);
        var grid = new int[4096];
        java.util.Arrays.fill(grid, 128, 144, 2);
        assertTrue(LittleMesh.rasterize(
                java.util.Arrays.asList(LittleMesh.Triangle.of(a, b, c), LittleMesh.Triangle.of(c, b, d)),
                Mat3DFloat.fromEulerDeg(0, 45, 0),
                Vec3DFloat.ONE,
                grid,
                1));
        assertEquals(16, java.util.Arrays.stream(grid).filter(i -> i == 2).count());
        assertTrue(java.util.Arrays.stream(grid).filter(i -> i == 1).count() >= 15);
    }

    @Test
    public void separatedPartsKeepTheirOwnNativeBoundsAndColors() {
        var host = TileMaterial.colorTag(0x102030);
        host.setInteger("tilesCount", 2);
        host.setTag("t1", TileMaterial.colorTag(0x405060).getCompoundTag("t0"));
        for (int i = 0; i < 2; i++) {
            var p = host.getCompoundTag("t" + i);
            p.setInteger("bBox0minY", 2 + 8 * i);
            p.setInteger("bBox0maxY", 5 + 8 * i);
            for (String a : new String[] {"X", "Z"}) {
                p.setInteger("bBox0min" + a, 5);
                p.setInteger("bBox0max" + a, 11);
            }
        }
        var out = (NBTTagCompound) host.copy();
        int code = TileTransform.precise(Mat3DFloat.fromEulerDeg(0, 37, 0), Vec3DFloat.ONE);
        assertTrue(MicroRotation.apply(host, out, code));
        assertEquals(2, out.getInteger("tilesCount"));
        var placed = TileVisuals.decode("little", TileSnapshots.LITTLE, out);
        assertEquals(
                placed.parts(),
                TileVisuals.decode("little", TileSnapshots.LITTLE, host)
                        .transform(code)
                        .parts());
        for (int i = 0; i < 2; i++) {
            assertEquals(12, out.getCompoundTag("t" + i).getByte("cutoutType"));
            assertEquals(i == 0 ? 0x102030 : 0x405060, placed.parts().get(i).rgb());
        }
    }

    @Test
    public void scaleWithQuarterTurnPreservesNativeShapeParameters() {
        var tag = TileMaterial.colorTag(0x123456);
        int code = TileTransform.precise(Mat3DFloat.fromEulerDeg(0, 90, 0), Vec3DFloat.from(2, 2, 2));
        var op = new int[] {0, 0, 0, 10, 0, 12, code};
        var batch = new TileSnapshots.Batch();
        assertTrue(batch.add(op, new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, tag, Vec3DInt.ZERO), false));
        assertFalse(batch.transformed.get(op).getCompoundTag("t0").hasKey("cutoutType"));
    }

    @Test
    public void shrinkingAndRotatingHostsReassignsFlexibleNeighborsOnly() {
        var plan = new TilePlacement(0, Vec3DFloat.from(.75f, 1, 1));
        assertTrue(plan.unique(12));
        var centers = java.util.Arrays.asList(
                Vec3DFloat.from(1.75f, 64.5f, .5f),
                Vec3DFloat.from(2.75f, 64.5f, .5f),
                Vec3DFloat.from(1.5f, 64.5f, .5f));
        var output = plan.assign(centers, p -> false);
        assertEquals(Vec3DInt.from(2, 64, 0), output[0]);
        assertEquals(Vec3DInt.from(3, 64, 0), output[1]);
        assertEquals(Vec3DInt.from(1, 64, 0), output[2]);
        var blocked = new TilePlacement(0, Vec3DFloat.ONE).assign(centers, p -> p.x() == 3);
        assertNull(blocked[2]);
        assertEquals(Vec3DInt.from(1, 64, 0), blocked[0]);
    }

    @Test
    public void generatedShapeKeepsAllOrientationAndMaterialBits() {
        var tag = new NBTTagCompound();
        int base = 116 << 20 | 13 << 16 | 418;
        for (int index = 0; index < 24; index++) {
            tag.setByte("side", (byte) (index / 4));
            tag.setByte("turn", (byte) (index % 4));
            int encoded = TileMaterial.oriented(base, tag);
            assertEquals(index, TileMaterial.orientation(encoded));
            assertEquals(116, TileMaterial.shapeId(encoded));
            assertEquals(base & 0xfffff, encoded & 0xfffff);
        }
    }

    @Test
    public void highArchitectureIdsAndOrientationNeverOverlap() {
        var tag = new NBTTagCompound();
        for (int index = 0; index < 24; index++) {
            tag.setByte("side", (byte) (index / 4));
            tag.setByte("turn", (byte) (index % 4));
            for (int id : new int[] {0, 127, 128, 145, 1151, 1152, 4095}) {
                int raw = (id << 20) | 0xfdaba;
                int[] data = TileMaterial.shapeData(3, raw, tag);
                assertTrue(TileMaterial.generated(data[3]));
                assertTrue(data[3] < 124);
                assertEquals(id, TileMaterial.shapeId(data[2], data[3]));
                assertEquals(index, TileMaterial.orientation(data[2], data[3]));
                assertEquals(0xfdaba, data[2] & 0xfffff);
            }
        }
        assertFalse(TileMaterial.generated(88));
        assertFalse(TileMaterial.generated(124));
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.LittleMesh.Triangle;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex;
import java.io.StringWriter;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import javax.imageio.ImageIO;
import org.junit.Test;

public class ModelCoverageTest {

    @Test
    public void wallAndCeilingLampsKeepSubPixelThicknessAndFaceWinding() {
        for (int face = 0; face < 6; face++) {
            var mesh = ExportFixtures.electricLight(face);
            int[] sides = new int[6];
            int axis = face < 2 ? 1 : face < 4 ? 2 : 0;
            for (var tri : mesh.triangles()) {
                sides[tri.side()]++;
                for (int j = 0; j < 3; j++) {
                    var p = tri.vertex(j);
                    double[] xyz = {p.x(), p.y(), p.z()};
                    for (int i = 0; i < 3; i++) {
                        if (i == axis) assertEquals(.025, Math.abs(xyz[i] - ((face & 1) == 0 ? .025 : .975)), 1e-6);
                        else assertEquals(.15, Math.abs(xyz[i] - .5), 1e-6);
                    }
                }
            }
            assertArrayEquals(new int[] {2, 2, 2, 2, 2, 2}, sides);
        }
    }

    @Test
    public void removesOverlappingSubTrianglesBeyondOldLimitAndKeepsUvs() {
        var f = Triangle.of(new Vertex(0, 0, 0, 0, 1), new Vertex(1, 0, 0, 1, 1), new Vertex(0, 1, 0, 0, 0));
        var cuts = new java.util.ArrayList<Triangle>();
        for (int i = 0; i < 128; i++) {
            double x = i / 256d, b = x + 1 / 256d;
            var a = new Vertex(x, 0, 0);
            var c = new Vertex(b, 1, 0);
            cuts.add(Triangle.of(a, new Vertex(x, 1, 0), c));
            cuts.add(Triangle.of(a, c, new Vertex(b, 0, 0)));
        }
        var masks = new ObjMeshCoverage();
        masks.add(LittleMesh.surface(cuts));
        var result = ObjMeshCoverage.clip(f, masks.occluder(f, null, 0), null);
        assertNotNull(result);
        double area = 0;
        for (var t : result) {
            assertEquals(f.side(), Triangle.of(t.a(), t.b(), t.c()).side());
            area += ((t.b().x() - t.a().x()) * (t.c().y() - t.a().y())
                            - (t.b().y() - t.a().y()) * (t.c().x() - t.a().x()))
                    * .5;
            for (int i = 0; i < 3; i++) {
                var p = t.vertex(i);
                assertTrue(p.x() >= .5);
                assertEquals(p.x(), p.textureU(), 1e-9);
                assertEquals(1 - p.y(), p.textureV(), 1e-9);
            }
        }
        assertEquals(.125, area, 1e-9);
    }

    @Test
    public void trimsNativeQuadsWithoutLosingAtlasCoordinates() {
        var batch = new ObjBatch();
        var near = new ObjSubfaces[6];
        near[5] = ObjSubfaces.occupancy(
                Collections.singletonList(new TileVisuals.Box(0, 0, 0, 4, 8, 16, "x", 0, 0)), b -> true);
        batch.polygons.add(new ObjBatch.Polygon(
                "blocks", 3, new float[] {1, 0, 0, 0, 0, 1, 1, 0, 1, 0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1}));
        ObjSubfaces.cutNative(batch, 0, new github.thehighcruw.dimensium.shared.math.Vec3DInt(0, 0, 0), near);
        assertFalse(batch.polygons.isEmpty());
        for (var p : batch.polygons) {
            assertEquals(3, p.texture);
            for (int i = 0; i < p.data.length; i += 5) {
                assertTrue(p.data[i + 1] >= .5f);
                assertEquals(p.data[i + 1], p.data[i + 3], 0);
                assertEquals(p.data[i + 2], p.data[i + 4], 0);
            }
        }
    }

    @Test
    public void opposingDiagonalAndUvDoNotMatterButAHoleOrTheSameSheetDoes() {
        var a = new Vertex(0, 0, 0);
        var b = new Vertex(1, 0, 0);
        var c = new Vertex(1, 1, 1);
        var d = new Vertex(0, 1, 1);
        var surface = Triangle.of(a, b, c);
        var opposite = Triangle.of(new Vertex(0, 0, 0, 0, 1), d, b);
        var partial = new ObjMeshCoverage();
        partial.add(LittleMesh.surface(Collections.singletonList(opposite)));
        assertFalse(partial.covers(surface, null));
        var full = new ObjMeshCoverage();
        var mesh = LittleMesh.surface(Arrays.asList(opposite, Triangle.of(d, c, b)));
        full.add(mesh);
        assertTrue(full.covers(surface, null));
        assertFalse(full.covers(surface, mesh));
        assertFalse(full.covers(Triangle.of(a, c, b), null));
        assertFalse(full.covers(Triangle.of(a, b, new Vertex(1, 1, .99)), null));
    }

    @Test
    public void clipOccludedAreaButKeepAdjacentGlassAndWinding() {
        for (int side = 0; side < 6; side++) {
            var full = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "a", 0, 0);
            var half = new TileVisuals.Box(0, 0, 0, side < 4 ? 8 : 16, side < 4 ? 16 : 8, 16, "b", 0, 0);
            var batch = new ObjBatch();
            batch.boxes.add(full);
            var neighbours = new ObjSubfaces[6];
            neighbours[side] = ObjSubfaces.occupancy(Collections.singletonList(half), p -> false);
            ObjSubfaces.cull(batch, 0, batch.boxes, p -> true, 0, neighbours);
            assertTrue(batch.trimmed.isEmpty());
            neighbours[side] = ObjSubfaces.occupancy(Collections.singletonList(half), p -> true);
            ObjSubfaces.cull(batch, 0, batch.boxes, p -> true, 0, neighbours);
            var faces = batch.trimmed.get(full).triangles();
            assertEquals(12, faces.size());
            for (var f : faces) {
                assertEquals(f.side(), Triangle.of(f.a(), f.b(), f.c()).side());
                if (f.side() == side)
                    for (int i = 0; i < 3; i++)
                        assertTrue((side < 4 ? f.vertex(i).x() : f.vertex(i).y()) >= .5);
            }
        }
    }

    @Test
    public void trapdoorRetainsRealThicknessPoseDirectionAndLocalUv() {
        assertEquals(.25, TrapdoorGeometry.openness("OPENING", 100, 8), 0);
        assertEquals(.75, TrapdoorGeometry.openness("CLOSING", 100, 8), 0);
        assertEquals(1, TrapdoorGeometry.openness("OPENED", 0, 8), 0);
        assertEquals(0, TrapdoorGeometry.openness("CLOSED", 0, 8), 0);
        for (int side = 0; side < 4; side++) {
            for (boolean top : new boolean[] {true, false}) {
                var sliding = TrapdoorGeometry.panel(true, top, side, 1);
                var open = TrapdoorGeometry.panel(false, top, side, 1);
                assertEquals(12, sliding.triangles().size());
                double y0 = top ? 13.0 / 16 : 0;
                for (var f : sliding.triangles())
                    for (int i = 0; i < 3; i++) {
                        var p = f.vertex(i);
                        assertTrue(p.y() == y0 || p.y() == y0 + 3.0 / 32);
                        assertTrue(p.u(f.side()) >= 0 && p.u(f.side()) <= 1);
                        assertTrue(p.v(f.side()) >= 0 && p.v(f.side()) <= 1);
                        double u = side < 2 ? p.z() : p.x();
                        assertTrue((side & 1) == 0 ? u >= .8125 : u <= .1875);
                    }
                for (var f : open.triangles())
                    for (int i = 0; i < 3; i++) {
                        var p = f.vertex(i);
                        double u = side < 2 ? p.z() : p.x();
                        assertTrue((side & 1) == 0 ? u >= .8125 - 1e-8 : u <= .1875 + 1e-8);
                        assertTrue(p.y() >= -1e-8 && p.y() <= 1 + 1e-8);
                    }
            }
        }
    }

    @Test
    public void smartCableChannelLightAndEmbeddedControllerAlpha() throws Exception {
        assertEquals(15, ObjLayers.emission("appliedenergistics2:parts/cable/MECableSmart12", 0xf000f0, 0));
        assertEquals(15, ObjLayers.emission("appliedenergistics2:MECableSmart12", 0xf000f0, 0));
        assertEquals(14, ObjLayers.emission("appliedenergistics2:BlockControllerLights", 0xe000e0, 0));
        assertEquals(0, ObjLayers.emission("appliedenergistics2:BlockController", 0xf000f0, 0));
        var root = Files.createTempDirectory("dimensium-mask");
        var image = new java.awt.image.BufferedImage(3, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffffffff);
        image.setRGB(1, 0, 0x60003040);
        var textures = new ObjTextures();
        int id = textures.add(image);
        var out = new StringWriter();
        textures.write(root, out);
        var path = "textures/t" + id + "_opacity.png";
        assertTrue(!out.toString().contains("map_d"));
        assertTrue(!Files.exists(root.resolve(path)));
        var data = ImageIO.read(root.resolve("textures/t" + id + ".png").toFile());
        assertEquals(255, data.getRGB(0, 0) >>> 24);
        assertEquals(96, data.getRGB(1, 0) >>> 24);
        assertEquals(0, data.getRGB(2, 0) >>> 24);
    }

    @Test
    public void nativeBoundaryCullingLeavesInteriorAndUnselectedFacesIntact() {
        var batch = new ObjBatch();
        for (float z : new float[] {0, .25f, 1}) {
            float[] vertices = {0, 0, z, 0, 0, 0, 1, z, 0, 1, 1, 0, z, 1, 0};
            batch.polygons.add(new ObjBatch.Polygon("blocks", 1, vertices));
        }
        ObjSubfaces.cutNative(
                batch, 0, github.thehighcruw.dimensium.shared.math.Vec3DInt.ZERO, 1 << 2, new ObjSubfaces[6]);
        assertEquals(2, batch.polygons.size());
        assertEquals(.25f, batch.polygons.get(0).data[2], 0);
        assertEquals(1, batch.polygons.get(1).data[2], 0);
    }

    @Test
    public void resolvesAtlasSubregionsAndPreservesIndependentFaces() {
        org.junit.Assert.assertArrayEquals(
                new int[] {128, 64, 16, 32},
                AtlasPixels.region(1024, 512, 128.01f / 1024, 64.01f / 512, 143.99f / 1024, 95.99f / 512));
        assertTrue(AtlasPixels.region(64, 64, 0, 0, 1.1f, 1) == null);
        assertTrue(AtlasPixels.region(64, 64, 0, 0, Float.NaN, 1) == null);
        int[] ids = {1, 0, 2, 3, 0, 0};
        ObjTextures.completeSides(ids, 4);
        org.junit.Assert.assertArrayEquals(new int[] {1, 1, 2, 3, 4, 4}, ids);
    }

    @Test
    public void miexPngKeepsAnimatedPixelsAndRepeatedFrames() throws Exception {
        var root = Files.createTempDirectory("dimensium-animated");
        var file = root.resolve("t1.png");
        try (var textures = new ObjTextures()) {
            var a = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var b = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            a.setRGB(0, 0, 0x81fedcba);
            b.setRGB(1, 1, 0xff112233);
            int one = textures.add(a), two = textures.add(b);
            int first = textures.animate(new int[] {one, two, one}, null);
            textures.writeSprite(first, file);
            var png = ImageIO.read(file.toFile());
            assertEquals(4, png.getHeight());
            assertEquals(0x81fedcba, png.getRGB(0, 0));
            assertEquals(0xff112233, png.getRGB(1, 3));
            try (var reader = Files.newBufferedReader(root.resolve("t1.png.mcmeta"))) {
                var frames = new com.google.gson.Gson()
                        .fromJson(reader, com.google.gson.JsonObject.class)
                        .getAsJsonObject("animation")
                        .getAsJsonArray("frames");
                assertEquals(3, frames.size());
                assertEquals(0, frames.get(2).getAsJsonObject().get("index").getAsInt());
            }
        }
    }

    @Test
    public void signInkUsesTransparentFrontOnly() {
        var textures = new ObjTextures();
        assertEquals(0, textures.signText(new String[] {"", ""}));
        int id = textures.signText(new String[] {"Привет", "123"});
        assertEquals(id, textures.signText(new String[] {"Привет", "123"}));
        var image = ObjTextures.signTexture(null, new String[] {"Привет"});
        assertEquals(0, image.getRGB(0, 0));
        var sign = new net.minecraft.client.model.ModelSign();
        var e = new ObjEntities.Description(github.thehighcruw.dimensium.shared.math.Vec3DInt.ZERO, 90);
        var out = textures.batch.polygons;
        ObjEntities.emit(
                Collections.singletonList(sign.signBoard),
                e,
                Collections.singletonMap(sign.signBoard, 9),
                90,
                textures);
        assertEquals(6, out.size());
        var original = out.get(4).data.clone();
        ObjEntities.overlaySign(out, 0, 90, id);
        assertEquals(7, out.size());
        assertEquals(.0005, Math.abs(out.get(6).data[0] - original[0]), .00001);
        assertArrayEquals(original, out.get(4).data, 0);
        assertEquals(id, out.get(6).texture);
    }

    @Test
    public void connectedGlassChecksTheActualCutAndMultipleNeighbours() {
        var v0 = new LittleMesh.Vertex(1, 0, 0);
        var v1 = new LittleMesh.Vertex(1, 1, 0);
        var v2 = new LittleMesh.Vertex(1, 0, 1);
        var tri = new LittleMesh.Triangle(v0, v1, v2, 5);
        var cut = new TileVisuals.Box(
                0, 0, 0, 16, 16, 16, "glass", 1, -1, LittleMesh.surface(java.util.Collections.singletonList(tri)));
        var bottom = new TileVisuals.Box(0, 0, 0, 16, 8, 16, "glass", 1, -1);
        var top = new TileVisuals.Box(0, 8, 0, 16, 16, 16, "glass", 1, -1);
        assertTrue(!PartAccess.connects(cut, bottom, 1, 0, 0));
        assertTrue(PartAccess.connects(cut, java.util.Arrays.asList(bottom, top), 1, 0, 0));
        assertTrue(!PartAccess.connects(cut, java.util.Arrays.asList(bottom, top), -1, 0, 0));
    }

    @Test
    public void reusesIdenticalHdSpritesIncludingTheirAlpha() {
        var textures = new ObjTextures();
        var a = new java.awt.image.BufferedImage(513, 513, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var b = new java.awt.image.BufferedImage(513, 513, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        int id = textures.staticSprite(a);
        assertEquals(id, textures.staticSprite(b));
        b.setRGB(512, 512, 0x01000000);
        assertTrue(id != textures.staticSprite(b));
    }
}

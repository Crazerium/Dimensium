/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.awt.image.BufferedImage;
import java.io.StringWriter;
import java.nio.file.Files;
import net.minecraft.client.resources.data.AnimationFrame;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.client.model.obj.Face;
import net.minecraftforge.client.model.obj.TextureCoordinate;
import net.minecraftforge.client.model.obj.Vertex;
import org.junit.Test;

public class SelectionExportTest {

    @Test
    public void meshProjectionFillsOnlyTheSpaceBetweenClippedFaces() {
        var faces = new java.util.ArrayList<LittleMesh.Triangle>();
        for (double x : new double[] {.25, .75}) {
            var a = new LittleMesh.Vertex(x, 0, 0);
            var b = new LittleMesh.Vertex(x, 1, 0);
            var c = new LittleMesh.Vertex(x, 1, 1);
            var d = new LittleMesh.Vertex(x, 0, 1);
            faces.add(LittleMesh.Triangle.of(a, b, c));
            faces.add(LittleMesh.Triangle.of(c, d, a));
        }
        var result = LittleMesh.voxelize(faces);
        assertEquals(1, result.size());
        assertArrayEquals(new int[] {4, 0, 0, 12, 16, 16, 0}, result.get(0));
    }

    @Test
    public void preservesSubblocksAndReusesMaterials() throws Exception {
        var box = new TileVisuals.Box(0, 0, 0, 16, 8, 2, "", 0, 0xff0000);
        var obj = new StringWriter();
        var mtl = new StringWriter();
        SelectionExport.write(java.util.Arrays.asList(box, box), obj, mtl);
        assertEquals("newmtl c16711680\nKd 1.0 0.0 0.0\n", mtl.toString());
        assertTrue(obj.toString().contains("v 1.0 0.5 0.125\n"));
        assertTrue(obj.toString().contains("f 9 13 15 11\n"));
        assertEquals(12, obj.toString().split("\nf ").length - 1);
    }

    @Test
    public void clipsWorldBoundsToTheExportedHostAtNegativeCoordinates() {
        var at = Vec3DInt.from(-111, 94, -10);
        var part = AxisAlignedBB.getBoundingBox(-110.75, 94.25, -10.25, -110.25, 94.75, -9);
        var other = AxisAlignedBB.getBoundingBox(-112, 94, -10, -111, 95, -9);
        var invalid = AxisAlignedBB.getBoundingBox(Double.NaN, 94, -10, -110, 95, -9);
        var boxes = new java.util.ArrayList<TileVisuals.Box>();
        SelectionExport.collisionBoxes(
                java.util.Arrays.asList(part, part, other, invalid), at, 16, 32, 48, 0x444444, boxes);
        assertEquals(1, boxes.size());
        assertEquals(new TileVisuals.Box(20, 36, 48, 28, 44, 64, "", 0, 0x444444), boxes.get(0));
        assertEquals(-10.25, part.minZ, 0);
    }

    @Test
    public void separateAndCombinedExportsKeepAllReferencedFiles() throws Exception {
        var root = new org.junit.rules.TemporaryFolder();
        root.create();
        try {
            for (int mode = 0; mode < 3; mode++) {
                boolean miex = mode != 0;
                boolean obj = mode != 1;
                var textures = new ObjTextures();
                var stream = new ObjStream(root.getRoot().toPath(), textures, obj);
                var region = miex ? new MiExExport(textures) : null;
                var image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, 0xffff00ff);
                int id = textures.staticSprite(image);
                var box = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "", 0, 0xffffff);
                textures.batch.boxes.add(box);
                textures.assign(box, new int[] {id, id, id, id, id, id}, false);
                if (miex)
                    region.add(
                            textures.batch,
                            0,
                            32,
                            0,
                            404,
                            0,
                            "example:glass",
                            textures.batch.boxes,
                            0,
                            0,
                            0,
                            0,
                            "Ocean");
                var folder = stream.finish(java.util.Collections.emptyMap(), region, new ObjEntities())
                        .get();
                assertEquals(obj, Files.isRegularFile(folder.resolve("selection.obj")));
                assertEquals(obj, Files.isRegularFile(folder.resolve("selection.mtl")));
                assertEquals(obj, Files.exists(folder.resolve("textures")));
                assertEquals(obj, Files.isRegularFile(folder.resolve("textures/t1.png")));
                assertEquals(obj, Files.isRegularFile(folder.resolve("import_selection.py")));
                assertEquals(miex, Files.isRegularFile(folder.resolve("world/level.dat")));
                assertFalse(Files.exists(folder.resolve("Dimensium-MiEx")));
                if (miex) {
                    var zip = folder.resolve(
                            "Dimensium-MiEx" + folder.getFileName().toString().substring(4) + ".zip");
                    assertTrue(Files.isRegularFile(zip));
                }
            }
        } finally {
            root.delete();
        }
    }

    @Test
    public void portableRegionRemapsExtendedIdsAndOmitsTileNbt() throws Exception {
        var temp = java.nio.file.Files.createTempDirectory("portable");
        try (var textures = new ObjTextures()) {
            var export = new MiExExport(textures);
            var batch = new ObjBatch();
            var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(1, 0, 0x80432112);
            assertEquals(1, textures.staticSprite(image));
            var box = new TileVisuals.Box(0, 0, 0, 16, 8, 2, "", 0, 0xff0000);
            batch.faces.put(box, new int[] {0, 1, 0, 1, 0, 1});
            for (int i = 0; i < 2; i++)
                export.add(
                        batch,
                        i,
                        32,
                        0,
                        42123,
                        1337 + i,
                        "example:block",
                        java.util.Collections.singletonList(box),
                        0,
                        0,
                        0,
                        854,
                        "Test");
            export.write(temp, "miex-warm-moon");
            assertFalse(Files.exists(temp.resolve("textures")));
            try (var zip = new java.util.zip.ZipFile(
                    temp.resolve("Dimensium-MiEx-warm-moon.zip").toFile())) {
                assertTrue(zip.getEntry("pack.mcmeta") != null);
                assertTrue(zip.getEntry("data/dimensium/worldgen/biome/biome_854.json") != null);
                assertTrue(zip.getEntry("assets/dimensium/models/block/part_1.json") != null);
                try (var in = zip.getInputStream(zip.getEntry("assets/dimensium/textures/block/t1.png"))) {
                    var packed = javax.imageio.ImageIO.read(in);
                    assertEquals(0x80432112, packed.getRGB(1, 0));
                    assertEquals(0, packed.getRGB(0, 0));
                }
                try (var in = zip.getInputStream(zip.getEntry("translation/minecraft/java/biome_ids.json"))) {
                    assertTrue(new String(
                                    com.google.common.io.ByteStreams.toByteArray(in),
                                    java.nio.charset.StandardCharsets.UTF_8)
                            .contains("dimensium:biome_854"));
                }
                assertTrue(zip.getEntry("translation/minecraft/java/block_ids.json") != null);
            }
            var region = new net.minecraft.world.chunk.storage.RegionFile(
                    temp.resolve("world/region/r.0.0.mca").toFile());
            try (var in = region.getChunkDataInputStream(0, 0)) {
                var level = net.minecraft.nbt.CompressedStreamTools.read(in).getCompoundTag("Level");
                var layer = level.getTagList("Sections", 10).getCompoundTagAt(0);
                assertEquals(2, layer.getByte("Y"));
                assertEquals(0x11, layer.getByteArray("Add")[0]);
                assertEquals(0x10, layer.getByteArray("Data")[0]);
                assertEquals(0, level.getTagList("TileEntities", 10).tagCount());
                assertEquals(255, level.getByteArray("Biomes")[0] & 255);
                assertEquals(255, level.getByteArray("Biomes")[34] & 255);
            } finally {
                region.close();
            }
            assertTrue(java.nio.file.Files.exists(temp.resolve("world/level.dat")));
            assertTrue(!Files.exists(temp.resolve("Dimensium-MiEx")));
            assertEquals(
                    "[[0,0,854],[1,0,854]]",
                    new String(
                            java.nio.file.Files.readAllBytes(temp.resolve("extended-biomes.json")),
                            java.nio.charset.StandardCharsets.UTF_8));

            assertTrue(new String(
                            java.nio.file.Files.readAllBytes(temp.resolve("variants.json")),
                            java.nio.charset.StandardCharsets.UTF_8)
                    .contains("42123"));
        } finally {
            try (var paths = java.nio.file.Files.walk(temp)) {
                for (var path :
                        paths.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.deleteIfExists(path);
            }
        }
    }

    @Test
    public void finerGridAndDisconnectedThinCutsRetainBothSurfaces() {
        var faces = new java.util.ArrayList<LittleMesh.Triangle>();
        for (double x : new double[] {0, .25, .53125, .54}) {
            var a = new LittleMesh.Vertex(x, 0, 0);
            var b = new LittleMesh.Vertex(x, 1, 0);
            var c = new LittleMesh.Vertex(x, 1, 1);
            var d = new LittleMesh.Vertex(x, 0, 1);
            faces.add(LittleMesh.Triangle.of(a, b, c));
            faces.add(LittleMesh.Triangle.of(c, d, a));
        }
        var pieces = LittleMesh.voxelize(faces, 32);
        assertEquals(2, pieces.size());
        assertArrayEquals(new int[] {17, 0, 0, 18, 32, 32, 0}, pieces.get(1));
        assertEquals(2, LittleMesh.voxelize(faces).size());
        var mesh = LittleMesh.surface(faces);
        assertEquals(8, mesh.triangles().size());
        assertEquals(mesh, LittleMesh.surface(faces));
    }

    @Test
    public void crossedPlantsExportUvCoordinatesAndAlphaMasks() throws Exception {
        var textures = new ObjTextures();
        var box = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "", 0, 0xffff00);
        var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xff123456);
        int id = textures.add(image);
        textures.assign(box, new int[] {id, id, id, id, id, id}, true);
        var temp = java.nio.file.Files.createTempDirectory("obj");
        try {
            var obj = new StringWriter();
            var mtl = new StringWriter();
            var cursor = new SelectionExport.Cursor();
            textures.batch.begin(new ObjBatch.Host("block_0", "Decorative_metal", true));
            SelectionExport.writeBatch(java.util.Collections.singletonList(box), obj, mtl, textures.batch, cursor);
            textures.write(temp, mtl, cursor);
            assertTrue(obj.toString().contains("usemtl Decorative_metal\n"));
            assertFalse(mtl.toString().contains("newmtl t1\n"));
            assertTrue(mtl.toString()
                    .contains("newmtl Decorative_metal\nKd 1 1 1\nmap_Kd textures/t1.png\nPm 1\nPr 0.5\n"));
            assertTrue(Files.isRegularFile(temp.resolve("import_selection.py")));
            assertTrue(Files.isRegularFile(temp.resolve("save_selection.py")));
            assertTrue(Files.isRegularFile(temp.resolve("textures/t1_normal.png")));
            assertTrue(mtl.toString().contains("norm textures/t1_normal.png"));
            assertTrue(mtl.toString().contains("map_Kd textures/t1.png"));
            assertTrue(!mtl.toString().contains("map_d"));
            assertTrue(!Files.exists(temp.resolve("textures/t1_alpha.png")));
            assertEquals(
                    0xff123456,
                    javax.imageio.ImageIO.read(temp.resolve("textures/t1.png").toFile())
                            .getRGB(0, 0));
            assertEquals(2, obj.toString().split("\nf ").length - 1);
            assertTrue(obj.toString().contains("f 1/1 6/2 8/3 3/4"));
            assertTrue(obj.toString().contains("f 5/5 2/6 4/7 7/8"));
        } finally {
            try (var paths = java.nio.file.Files.walk(temp)) {
                for (var path :
                        paths.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.deleteIfExists(path);
            }
        }
    }

    @Test
    public void dishSupportDoesNotRotateAndTheReflectorTurnsAboutItsHinge() {
        var offset = github.thehighcruw.dimensium.shared.math.Vec3DDouble.from(1, 0, 0);
        assertEquals(3, ObjModels.dishPoint(offset, 0, 360).x(), 1e-5);
        assertEquals(3, ObjModels.dishPoint(offset, 1, 360).z(), 1e-5);
        var hinge = github.thehighcruw.dimensium.shared.math.Vec3DDouble.from(0, 2.3, 0);
        assertEquals(5.6, ObjModels.dishPoint(hinge, 2, 530).y(), 1e-5);
        assertEquals(1, ObjModels.dishPoint(hinge, 2, 530).z(), 1e-5);
    }

    @Test
    public void joinsNativeCornersButKeepsBlocksAndUvsIndependent() throws Exception {
        var batch = new ObjBatch();
        var cursor = new SelectionExport.Cursor();
        var obj = new StringWriter();
        for (int block = 0; block < 2; block++) {
            batch.begin(new ObjBatch.Host("block_" + block, "Stone", false));
            batch.polygons.add(
                    new ObjBatch.Polygon("blocks", 1, new float[] {0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1}));
            batch.polygons.add(
                    new ObjBatch.Polygon("blocks", 2, new float[] {1, 1, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 1}));
        }
        batch.polygons(obj, cursor);
        assertEquals(9, cursor.base);
        assertEquals(13, cursor.vt);
        assertTrue(obj.toString().contains("o block_1\n"));
        assertTrue(obj.toString().contains("f 3/4 4/5 1/6"));
        assertTrue(obj.toString().contains("f 7/10 8/11 5/12"));
        assertTrue(obj.toString().contains("usemtl Stone-2\n"));
    }

    @Test
    public void streamPreservesIndicesAcrossNativeFacesAndBoxes() throws Exception {
        var cursor = new SelectionExport.Cursor();
        var first = new ObjBatch();
        var obj = new StringWriter();
        var mtl = new StringWriter();
        first.polygons.add(new ObjBatch.Polygon("blocks", 1, new float[20]));
        SelectionExport.writeBatch(first.boxes, obj, mtl, first, cursor);
        first.polygons(obj, cursor);
        var second = new ObjBatch();
        var box = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "", 0, 1);
        second.boxes.add(box);
        second.faces.put(box, new int[] {1, 1, 1, 1, 1, 1});
        SelectionExport.writeBatch(second.boxes, obj, mtl, second, cursor);
        assertTrue(obj.toString().contains("f 1/1 2/2 3/3 4/4"));
        assertTrue(obj.toString().contains("f 5/5 9/6 11/7 7/8"));
        assertEquals(13, cursor.base);
        assertEquals(29, cursor.vt);
        assertEquals(1, obj.toString().split("mtllib").length - 1);
    }

    @Test
    public void spriteOrderDurationTintAndBlenderScriptAreExported() throws Exception {
        var temp = Files.createTempDirectory("animation");
        try {
            var textures = new ObjTextures();
            var image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 0x80ffffff);
            var opaque = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            opaque.setRGB(0, 0, 0xffffffff);
            assertEquals(0, textures.animate(new int[0], null));
            int[] ids = {textures.add(opaque), textures.add(image)};
            var meta = new AnimationMetadataSection(
                    java.util.Arrays.asList(new AnimationFrame(1, 3), new AnimationFrame(0, 2)), 1, 1, 1);
            int first = textures.animate(ids, meta);
            assertEquals(2, first);
            int tinted = textures.tint(first, 0x204080);
            textures.write(temp, new StringWriter());
            String data = new String(
                    Files.readAllBytes(temp.resolve("animations.json")), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(data.contains("\"t2\":[[2,3],[1,2]]"));
            assertTrue(Files.isRegularFile(temp.resolve("animate.py")));
            assertTrue(Files.isRegularFile(temp.resolve("import_selection.py")));
            assertTrue(!Files.exists(temp.resolve("textures/t1_alpha.png")));
            assertEquals(
                    0x80204080,
                    javax.imageio.ImageIO.read(
                                    temp.resolve("textures/t" + tinted + ".png").toFile())
                            .getRGB(0, 0));
        } finally {
            try (var paths = Files.walk(temp)) {
                for (var file :
                        paths.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    Files.deleteIfExists(file);
            }
        }
    }

    @Test
    public void entityPartUsesModelRotationOrder() {
        var p = ObjEntities.turn(Vec3DDouble.from(0, 1, 0), Math.PI / 2, Math.PI / 2, 0);
        assertEquals(1, p.x(), 1e-7);
        assertEquals(0, p.y(), 1e-7);
        assertEquals(0, p.z(), 1e-7);
    }

    @Test
    public void interiorFacesAreOmittedWithoutLeavingGapsInObjIndices() throws Exception {
        var batch = new ObjBatch();
        for (int x = 0; x <= 2; x++) {
            var box = new TileVisuals.Box(x * 16, 0, 0, x * 16 + 16, 16, 16, "", 0, 0);
            batch.boxes.add(box);
            batch.hidden.put(box, x == 1 ? 63 : 1 << (x == 0 ? 5 : 4));
        }
        var out = new StringWriter();
        var cursor = new SelectionExport.Cursor();
        SelectionExport.writeBatch(batch.boxes, out, new StringWriter(), batch, cursor);
        assertEquals(17, cursor.base);
        assertEquals(10, out.toString().split("\nf ").length - 1);
    }

    @Test
    public void spilledAnimatedTexturesRemainTintableAndAddressable() throws Exception {
        var root = java.nio.file.Files.createTempDirectory("obj-test");
        try (var textures = new ObjTextures(4)) {
            int[] ids = new int[3];
            for (int i = 0; i < 3; i++) {
                var image = new java.awt.image.BufferedImage(
                        i == 0 ? 2 : 4101, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                image.setRGB(image.getWidth() - 1, 1, 0xff00f0fe + i);
                ids[i] = textures.add(image);
            }
            int first = textures.animate(ids, null);
            int tinted = textures.tint(first, 0x00ff00);
            assertEquals(4, tinted);
            var mtl = new StringWriter();
            textures.write(root, mtl);
            assertTrue(mtl.toString().contains("textures/t6.png"));
            assertEquals(
                    0xff00f0ff,
                    javax.imageio.ImageIO.read(root.resolve("textures/t2.png").toFile())
                            .getRGB(4100, 1));
            assertEquals(
                    0xff00f100,
                    javax.imageio.ImageIO.read(root.resolve("textures/t6.png").toFile())
                            .getRGB(4100, 1));
            assertTrue(java.nio.file.Files.exists(root.resolve("animations.json")));
        } finally {
            try (var files = java.nio.file.Files.walk(root)) {
                for (var path :
                        files.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.delete(path);
            }
        }
    }

    @Test
    public void forgeWavefrontTrianglesKeepTheirUvAndPosition() {
        var face = new Face();
        face.vertices = new Vertex[] {new Vertex(-.5f, 0, -.5f), new Vertex(.5f, 0, -.5f), new Vertex(.5f, 1, -.5f)};
        face.textureCoordinates = new TextureCoordinate[] {
            new TextureCoordinate(0, 1), new TextureCoordinate(1, 1), new TextureCoordinate(1, 0)
        };
        var description = new ObjEntities.Description(Vec3DInt.from(4, 7, 9), 0);
        var triangle = ObjModels.polygon(face, description, 15);
        assertEquals(15, triangle.texture);
        assertArrayEquals(new float[] {4, 7, 9, 0, 0, 5, 7, 9, 1, 0, 5, 8, 9, 1, 1}, triangle.data, .0001f);
        face.textureCoordinates = null;
        assertEquals(0, ObjModels.polygon(face, description, 15).texture);
        face.vertices[0].x = Float.NaN;
        assertTrue(ObjModels.polygon(face, description, 15) == null);
    }

    @Test
    public void signTextOnlyChangesFrontOfACopy() {
        var original = new java.awt.image.BufferedImage(64, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var written = ObjTextures.signTexture(original, new String[] {"Тест", "Hello", "", "123"});
        int ink = 0;
        for (int y = 0; y < written.getHeight(); y++)
            for (int x = 0; x < written.getWidth(); x++)
                if (written.getRGB(x, y) != 0) {
                    assertTrue(x >= 16 && x < 208 && y >= 16 && y < 112);
                    ink++;
                }
        assertTrue(ink > 0);
        assertEquals(0, original.getRGB(12, 6));
    }

    @Test
    public void cullOnlyFacesWhollyOnTheCoveredBoundary() {
        int face = ObjBatch.boundary(0, 0, 1)
                & ObjBatch.boundary(0, 1, 1)
                & ObjBatch.boundary(1, 1, 1)
                & ObjBatch.boundary(1, 0, 1);
        assertEquals(8, face);
        assertEquals(0, face & ObjBatch.boundary(0, 1, .998f));
        assertEquals(0, face & 4);
        assertEquals(1 | 16 | 4, ObjBatch.boundary(0, 0, 0));
    }

    @Test
    public void arcLampKeepsItsMountAndAim() {
        for (int mount = 0; mount < 6; mount++) {
            var up = net.minecraftforge.common.util.ForgeDirection.getOrientation(mount ^ 1);
            for (int facing = 0; facing < 4; facing++) {
                var aim = net.minecraftforge.common.util.ForgeDirection.getOrientation(LampFixture.aim(mount, facing));
                var tip = ObjModels.arcPoint(Vec3DDouble.from(0, 1.175, -1), mount, facing, false);
                assertEquals(up.offsetX + aim.offsetX, tip.x(), .00001);
                assertEquals(up.offsetY + aim.offsetY, tip.y(), .00001);
                assertEquals(up.offsetZ + aim.offsetZ, tip.z(), .00001);
            }
        }
    }

    @Test
    public void openDoorStacksPanelsUnderTheCeilingAndSignalKeepsItsAspect() {
        for (int i = 0; i < 4; i++) {
            var top = ExportFixtures.door("block", 8, 0, i, true, 2);
            var bottom = ExportFixtures.door("block", 0, 2, i, true, 0);
            assertEquals(top.y(), bottom.y() - 32);
            assertEquals(3, bottom.maxY() - bottom.y());
            assertEquals(32, Math.abs(top.x() - bottom.x()) + Math.abs(top.z() - bottom.z()));
            assertEquals(0, ExportFixtures.door("block", 0, 2, i, false, 0).y());
            var lit = ExportFixtures.signal("signal", i + 2, "RED", true, false);
            assertEquals(0xff251a, lit.parts().get(3).rgb());
        }
    }

    @Test
    public void tintedGlassReusesMatchingPixelsButKeepsAnimationsAndLightingSeparate() throws Exception {
        try (var textures = new ObjTextures()) {
            var source = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            source.setRGB(0, 0, 0xffffffff);
            var glass = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            glass.setRGB(0, 0, 0x80aa1122);
            int plain = textures.staticSprite(source);
            int expected = textures.staticSprite(glass);
            assertEquals(expected, textures.alpha(textures.tint(plain, 0xaa1122), 128));
            assertEquals(expected, textures.tint(textures.alpha(plain, 128), 0xaa1122));
            assertNotEquals(expected, textures.material(expected, 15));
            int animated = textures.animate(new int[] {textures.add(source), textures.add(glass)}, null);
            assertNotEquals(expected, textures.alpha(textures.tint(animated, 0xaa1122), 128));
            assertEquals(expected, textures.staticSprite(glass));
        }
    }

    @Test
    public void duplicateSpritesShareAMaterialAndWaterKeepsSourceAlpha() throws Exception {
        var folder = java.nio.file.Files.createTempDirectory("water-export");
        try (var textures = new ObjTextures()) {
            var image = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 0x80001122);
            int base = textures.staticSprite(image);
            assertEquals(base, textures.staticSprite(image));
            int water = textures.water(base);
            assertEquals(water, textures.water(base));
            textures.write(folder, new StringWriter());
            assertEquals(0x80001122, image.getRGB(0, 0));
            assertEquals(
                    0x53001122,
                    javax.imageio.ImageIO.read(folder.resolve("textures/t" + water + ".png")
                                    .toFile())
                            .getRGB(0, 0));
        } finally {
            try (var files = java.nio.file.Files.walk(folder)) {
                for (var p : files.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.delete(p);
            }
        }
    }

    @Test
    public void onlyCompletelyCoveredOpaqueMicroFacesAreCulled() {
        var left = new TileVisuals.Box(0, 0, 0, 8, 16, 16, "a", 0, 0);
        var lower = new TileVisuals.Box(8, 0, 0, 16, 8, 16, "b", 0, 0);
        var upper = new TileVisuals.Box(8, 8, 0, 16, 16, 16, "c", 0, 0);
        var batch = new ObjBatch();
        batch.boxes.addAll(java.util.Arrays.asList(left, lower, upper));
        ObjSubfaces.cull(batch, 0, batch.boxes, b -> b != upper, 0);
        assertEquals(1, batch.hidden.size());
        assertEquals(16, batch.hidden.get(lower).intValue());
        batch.hidden.clear();
        ObjSubfaces.cull(batch, 0, batch.boxes, b -> true, 4);
        assertEquals(32 | 4, batch.hidden.get(left).intValue());
        assertEquals(16 | 2 | 4, batch.hidden.get(lower).intValue());
        assertEquals(16 | 1 | 4, batch.hidden.get(upper).intValue());
    }

    @Test
    public void meshCullingKeepsSlopedAndPartiallyBackedFaces() throws Exception {
        var a = new LittleMesh.Vertex(1, 0, 0);
        var b = new LittleMesh.Vertex(1, 1, 0);
        var c = new LittleMesh.Vertex(1, 1, 1);
        var flat = LittleMesh.Triangle.of(a, b, c);
        var slope = LittleMesh.Triangle.of(a, b, new LittleMesh.Vertex(.9, 1, 1));
        var part = new TileVisuals.Box(
                0, 0, 0, 16, 16, 16, "stone", 0, 0, LittleMesh.surface(java.util.Arrays.asList(flat, slope)));
        var batch = new ObjBatch();
        batch.boxes.add(part);
        var neighbours = new ObjSubfaces[6];
        var half = new TileVisuals.Box(0, 0, 0, 8, 8, 16, "stone", 0, 0);
        neighbours[5] = ObjSubfaces.occupancy(java.util.Collections.singletonList(half), p -> true);
        ObjSubfaces.cull(batch, 0, batch.boxes, p -> true, 0, neighbours);
        assertTrue(batch.hiddenTriangles.isEmpty());
        ObjSubfaces.cull(batch, 0, batch.boxes, p -> false, 32, neighbours);
        assertTrue(batch.hiddenTriangles.isEmpty());
        ObjSubfaces.cull(batch, 0, batch.boxes, p -> true, 32, neighbours);
        var hidden = batch.hiddenTriangles.get(part);
        assertEquals(1, hidden.cardinality());
        assertEquals(flat, part.mesh().triangles().get(hidden.nextSetBit(0)));
        var obj = new StringWriter();
        SelectionExport.writeBatch(batch.boxes, obj, new StringWriter(), batch, new SelectionExport.Cursor());
        assertTrue(obj.toString().contains("f 1 2 3"));
        assertFalse(obj.toString().contains("f 4 5 6"));
    }

    @Test
    public void onlyOppositeFacesOfMatchingCutoutsDisappear() {
        var a = new LittleMesh.Vertex(0, 0, 0);
        var b = new LittleMesh.Vertex(.5, 1, 0);
        var c = new LittleMesh.Vertex(.5, 1, 1);
        var batch = new ObjBatch();
        for (var face : java.util.Arrays.asList(LittleMesh.Triangle.of(a, b, c), LittleMesh.Triangle.of(c, b, a)))
            batch.boxes.add(new TileVisuals.Box(
                    0, 0, 0, 16, 16, 16, "stone", 0, 0, LittleMesh.surface(java.util.Collections.singletonList(face))));
        ObjSubfaces.cull(batch, 0, batch.boxes, p -> true, 0);
        assertEquals(2, batch.hiddenTriangles.size());
    }

    @Test
    public void multipartLightAndRenderedFacesStayOnTheRightPart() {
        try (var textures = new ObjTextures()) {
            int plain = textures.staticSprite(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB));
            var batch = textures.batch;
            var left = new TileVisuals.Box(0, 0, 0, 8, 16, 16, "stone", 0, 0);
            var right = new TileVisuals.Box(8, 0, 0, 16, 16, 16, "lamp", 0, 0);
            for (int i = 0; i < 2; i++) {
                float x = -1 + i * .5f;
                batch.polygons.add(new ObjBatch.Polygon("blocks", plain, new float[] {
                    x, 0, 1, 0, 0, x + .5f, 0, 1, 0, 0, x + .5f, 1, 1, 0, 0, x, 1, 1, 0, 0
                }));
            }
            batch.lightParts(textures, 0, java.util.Arrays.asList(left, right), new int[] {0, 13}, 13, -16, 0, 0);
            assertEquals(plain, batch.polygons.get(0).texture);
            assertTrue(plain != batch.polygons.get(1).texture);
            var local = new TileVisuals.Box(-16, 0, 0, -8, 16, 16, "stone", 0, 0);
            batch.useRenderedFaces(local, 0, true);
            assertEquals(plain, batch.face(local, 3));
        }
    }

    @Test
    public void wireJacketHonoursOmittedSidesAndKeepsMaterial() {
        var box = new TileVisuals.Box(1, 1, 1, 15, 15, 15, "test:blue", 3, -1);
        var jacket = WirePreview.shell(box, 1 | 32);
        assertEquals("test:blue", jacket.material());
        assertEquals(3, jacket.meta());
        assertEquals(8, jacket.mesh().triangles().size());
        for (var f : jacket.mesh().triangles()) assertTrue(f.side() != 0 && f.side() != 5);
    }

    @Test
    public void connectedGlassRequiresMatchingTouchingMicroParts() {
        var right = new TileVisuals.Box(4, 4, 2, 16, 12, 6, "glass", 1, -1);
        var left = new TileVisuals.Box(0, 4, 2, 8, 12, 6, "glass", 1, -1);
        assertTrue(PartAccess.connects(right, left, 1, 0, 0));
        assertTrue(PartAccess.connects(right, new TileVisuals.Box(0, 4, 2, 8, 12, 6, "glass", 1, 0xffffff), 1, 0, 0));
        assertFalse(PartAccess.connects(right, new TileVisuals.Box(0, 4, 2, 8, 12, 6, "glass", 1, 0xff0000), 1, 0, 0));
        assertFalse(PartAccess.connects(right, left, -1, 0, 0));
        assertFalse(PartAccess.connects(right, new TileVisuals.Box(1, 4, 2, 8, 12, 6, "glass", 1, -1), 1, 0, 0));
        assertFalse(PartAccess.connects(right, new TileVisuals.Box(0, 4, 2, 8, 12, 6, "glass", 2, -1), 1, 0, 0));
        assertFalse(PartAccess.connects(right, new TileVisuals.Box(0, 4, 3, 8, 12, 6, "glass", 1, -1), 1, 0, 0));
    }

    @Test
    public void portableMaterialsUseRenderedFacesAndPreserveMissingSides() {
        var batch = new ObjBatch();
        var box = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "", 0, 0);
        batch.faces.put(box, new int[] {1, 2, 0, 0, 0, 0});
        float[] vertices = {0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1};
        batch.polygons.add(new ObjBatch.Polygon("blocks", 5, vertices));
        batch.polygons.add(new ObjBatch.Polygon("blocks", 7, vertices));
        var small = vertices.clone();
        small[5] = .1f;
        batch.polygons.add(new ObjBatch.Polygon("blocks", 8, small));
        batch.useRenderedFaces(box, 1);
        assertEquals(7, batch.face(box, 3));
        assertEquals(2, batch.face(box, 1));
        assertEquals(0, batch.face(box, 2));
        var sides = new java.util.ArrayList<Integer>();
        MiExExport.appendFaces(batch, box, sides);
        assertEquals(java.util.Arrays.asList(1, 2, 7, 7, 0, 0), sides);
        batch.faces.put(box, new int[] {0, 0, 0, 6, 0, 0});
        sides.clear();
        MiExExport.appendFaces(batch, box, sides);
        assertEquals(java.util.Collections.nCopies(6, 6), sides);
        assertEquals(3, WirePreview.connections(1 | 2 << 6 | 4 << 12));
    }

    @Test
    public void adjoiningHostsRequireFullOpaqueCoverageOnTheOppositePlane() {
        var full = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "a", 0, 0);
        var upper = new TileVisuals.Box(0, 8, 0, 1, 16, 16, "b", 0, 0);
        var lower = new TileVisuals.Box(0, 0, 0, 1, 8, 16, "c", 0, 0);
        var parts = java.util.Arrays.asList(lower, upper);
        var partial = ObjSubfaces.occupancy(parts, b -> b == lower);
        var half = new TileVisuals.Box(12, 0, 0, 16, 8, 16, "a", 0, 0);
        assertFalse(partial.covers(5, full));
        assertTrue(partial.covers(5, half));
        assertFalse(partial.covers(4, full));
        var batch = new ObjBatch();
        batch.boxes.add(half);
        var neighbours = new ObjSubfaces[6];
        neighbours[5] = partial;
        ObjSubfaces.cull(batch, 0, batch.boxes, b -> true, 0, neighbours);
        assertEquals(32, batch.hidden.get(half).intValue());
        var covered = ObjSubfaces.occupancy(parts, b -> true);
        assertTrue(covered.covers(5, full));
        assertFalse(covered.covers(4, full));
    }

    @Test
    public void sharedZFacesUseLocalBoundsAndTranslatedBatchIdentity() {
        var front = new TileVisuals.Box(0, 0, 0, 16, 16, 2, "a", 0, 0);
        var back = new TileVisuals.Box(0, 0, 2, 16, 16, 16, "a", 0, 0);
        var batch = new ObjBatch();
        batch.boxes.add(front);
        batch.boxes.add(new TileVisuals.Box(-16, 0, 0, 0, 16, 2, "", 0, 0));
        batch.boxes.add(new TileVisuals.Box(-16, 0, 2, 0, 16, 16, "", 0, 0));
        ObjSubfaces.cull(batch, 1, java.util.Arrays.asList(front, back), b -> true, 0);
        assertEquals(8, batch.hidden.get(batch.boxes.get(1)).intValue());
        assertEquals(4, batch.hidden.get(batch.boxes.get(2)).intValue());
        assertEquals(2, batch.hidden.size());
    }

    @Test
    public void lampPreviewRetainsAimThroughMirrorsAndUsesModelFaces() {
        var lamp = PartGeometry.arc("lamp", 3, 2);
        for (int code = 0; code < 48; code++) {
            var transform = new TileTransform(code);
            int pose = lamp.transform(code).lampPose();
            assertEquals(transform.facing(3), pose / 4);
            assertEquals(transform.facing(LampFixture.aim(3, 2)), LampFixture.aim(pose / 4, pose % 4));
        }
        var quad = new Face();
        quad.vertices =
                new Vertex[] {new Vertex(0, 0, 0), new Vertex(0, 1, 0), new Vertex(1, 1, 0), new Vertex(1, 0, 0)};
        var faces = new java.util.ArrayList<LittleMesh.Triangle>();
        ObjModels.arcTriangles(faces, quad, 0, 0, false);
        assertEquals(2, faces.size());
        assertEquals(.325, faces.get(0).a().y(), .0001);
    }

    @Test
    public void customMaterialThumbnailsIgnoreTransparentBackground() {
        assertEquals(0x7f007f, MicroMaterialIcons.average(new int[] {0xffff0000, 0xff0000ff, 0x00ffffff}));
        assertEquals(-1, MicroMaterialIcons.average(new int[] {0x00ffffff}));
    }

    @Test
    public void signalLensPlanesFaceOutwardWithUprightUv() {
        for (int side = 2; side <= 5; side++) {
            var normal = net.minecraftforge.common.util.ForgeDirection.getOrientation(side);
            var data = ExportFixtures.signalFace(Vec3DInt.from(-3, 10, 9), side);
            int axis = side < 4 ? 2 : 0;
            float center = axis == 2 ? 9.5f : -2.5f;
            for (int i = 0; i < 4; i++) {
                assertEquals(center + ((side & 1) == 0 ? -.375f : .375f), data[5 * i + axis], .0001f);
                assertEquals(10 + data[5 * i + 4], data[5 * i + 1], .0001f);
            }
            assertEquals(normal.offsetZ, data[5] - data[0], .0001f);
            assertEquals(-normal.offsetX, data[7] - data[2], .0001f);
        }
    }

    @Test
    public void raisedDoorTextureUsesTheOriginalLocalFaceAndUvOrientation() {
        for (int i = 0; i < 4; i++) {
            var closed = new ExportFixtures.Panel(i, false);
            var raised = new ExportFixtures.Panel(i, true);
            int front = new int[] {5, 3, 4, 2}[i];
            assertEquals(5, closed.sourceSide(front));
            assertEquals(5, raised.sourceSide(0));
            assertEquals(1, raised.sourceSide(front));
            for (var pose : new ExportFixtures.Panel[] {closed, raised}) {
                var seen = new java.util.HashSet<Integer>();
                for (int side = 0; side < 6; side++) {
                    int local = pose.sourceSide(side);
                    assertTrue(seen.add(local));
                    var direction = net.minecraftforge.common.util.ForgeDirection.getOrientation(side);
                    var p = pose.local(new LittleMesh.Vertex(
                            .5 + direction.offsetX * .5, .5 + direction.offsetY * .5, .5 + direction.offsetZ * .5));
                    assertEquals(.5, p.u(local), 0);
                    assertEquals(.5, p.v(local), 0);
                }
            }
        }
    }

    @Test
    public void slidingPanelKeepsThePartBeyondItsHost() {
        var box = ExportFixtures.trapdoorBox(
                "test:trapdoor", 0, net.minecraft.util.AxisAlignedBB.getBoundingBox(0, 0, -.8125, 1, .09375, .1875));
        assertEquals(-13, box.z());
        assertEquals(3, box.maxZ());
    }

    @Test
    public void rendererOpacityMultipliesAtlasAlphaWithoutChangingBase() throws Exception {
        var textures = new ObjTextures();
        var image = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0x8080ffff);
        int base = textures.add(image);
        int transparent = textures.alpha(base, 128);
        assertEquals(transparent, textures.alpha(base, 128));
        assertEquals(0x4080ffff, ObjTextures.multiplyAlpha(0x8080ffff, 128));
        assertEquals(0x8080ffff, image.getRGB(0, 0));
    }
}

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
    public void smartCableChannelLightAndControllerMask() throws Exception {
        assertEquals(15, ObjLayers.emission("appliedenergistics2:MECableSmart12", 0xf000f0, 0));
        assertEquals(14, ObjLayers.emission("appliedenergistics2:BlockControllerLights", 0xe000e0, 0));
        assertEquals(0, ObjLayers.emission("appliedenergistics2:BlockController", 0xf000f0, 0));
        var root = Files.createTempDirectory("dimensium-mask");
        var image = new java.awt.image.BufferedImage(3, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffffffff);
        image.setRGB(1, 0, 0x60003040);
        var textures = new ObjTextures();
        int id = textures.add(image);
        textures.requestMask(id);
        var out = new StringWriter();
        textures.write(root, out);
        var path = "textures/t" + id + "_opacity.png";
        assertTrue(out.toString().contains("map_d " + path));
        var data = ImageIO.read(root.resolve(path).toFile()).getRaster();
        assertEquals(255, data.getSample(0, 0, 0));
        assertEquals(96, data.getSample(1, 0, 0));
        assertEquals(0, data.getSample(2, 0, 0));
    }
}

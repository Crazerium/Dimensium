/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.freecam;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.asm.EntityRendererTransformer;
import net.minecraft.util.Vec3;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public class CameraMediumTest {

    @Test
    public void separatePassesCannotSwitchMediaWithinTheSameFrame() {
        var camera = new FreecamEntity(null);
        camera.prevPosX = -.25;
        camera.posX = .25;
        camera.beginFrame(.49f);
        var first = (Vec3) FreecamEntity.mediumSample(null, camera, 0);
        first.xCoord = 10;
        assertTrue(((Vec3) FreecamEntity.mediumSample(null, camera, 1)).xCoord < 0);
        for (float pass : new float[] {0, .49f, .5f, 1}) {
            var eye = (Vec3) FreecamEntity.mediumSample(null, camera, pass);
            assertTrue(eye.xCoord < 0);
        }
        camera.endFrame();
        camera.beginFrame(.51f);
        assertTrue(((Vec3) FreecamEntity.mediumSample(null, camera, 0)).xCoord > 0);
        camera.endFrame();
        assertTrue(((Vec3) FreecamEntity.mediumSample(null, camera, 0)).xCoord < 0);
    }

    @Test
    public void eyeCrossesWaterGlassBoundaryOnceEvenWhenNearPlaneChangesSides() {
        var camera = new FreecamEntity(null);
        camera.prevPosX = -.5;
        camera.posX = .5;
        camera.prevPosY = camera.posY = 64.5;
        camera.prevPosZ = camera.posZ = -2.25;
        for (float partial : new float[] {.49f, .5f, .51f, 1f}) {
            for (double offset : new double[] {-.05, .05}) {
                double projectedX = partial - .5 + offset;
                var projected = Vec3.createVectorHelper(projectedX, 64.53, -2.21);
                var eye = (Vec3) FreecamEntity.mediumSample(projected, camera, partial);
                assertEquals(partial - .5, eye.xCoord, 0);
                assertEquals(64.5, eye.yCoord, 0);
                assertEquals(-2.25, eye.zCoord, 0);
                assertEquals(projectedX, projected.xCoord, 0);
                assertSame(projected, FreecamEntity.mediumSample(projected, new Object(), partial));
            }
        }
    }

    @Test
    public void hooksOnlyTheBlockLookupAndPreservesLiquidHeightChecks() throws Exception {
        String type = "net.minecraft.client.renderer.ActiveRenderInfo";
        var transformer = new EntityRendererTransformer();
        try (var in = getClass().getResourceAsStream("/" + type.replace('.', '/') + ".class")) {
            assertNotNull(in);
            var original = org.apache.commons.io.IOUtils.toByteArray(in);
            var patched = transformer.transform(type, type, original);
            assertSame(patched, transformer.transform(type, type, patched));
            var node = new ClassNode();
            new ClassReader(patched).accept(node, 0);
            int hooks = 0;
            boolean projection = false, liquid = false;
            for (var method : node.methods) {
                for (var instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode call)) continue;
                    if (call.name.equals("mediumSample")) {
                        assertEquals("getBlockAtEntityViewpoint", method.name);
                        assertTrue(projection);
                        hooks++;
                    }
                    if (!method.name.equals("getBlockAtEntityViewpoint")) continue;
                    if (call.name.equals("projectViewFromEntity")) projection = true;
                    if (call.name.equals("getLiquidHeightPercent")) {
                        assertEquals(1, hooks);
                        liquid = true;
                    }
                }
            }
            assertEquals(1, hooks);
            assertTrue(liquid);
        }
    }
}

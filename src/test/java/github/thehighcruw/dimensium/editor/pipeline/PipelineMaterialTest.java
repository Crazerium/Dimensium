/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.pipeline;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class PipelineMaterialTest {

    @Test
    public void graphMaterialRetainsTheCompleteTagInsteadOfASessionHandle() throws Exception {
        var tag = new NBTTagCompound();
        tag.setByteArray("DimensiumTile", new byte[] {-1, -12, 0, 45, 20});
        tag.setString("BaseName", "minecraft:stone");
        var compressed = CompressedStreamTools.compress(tag);
        var saved = PipelineMaterial.pack(3, 5, compressed);
        var loaded = PipelineMaterial.load(
                3, 5, java.util.Base64.getEncoder().encodeToString(PipelineMaterial.bytes(saved)));
        assertArrayEquals(saved, loaded);
        assertArrayEquals(compressed, PipelineMaterial.bytes(loaded));
    }

    @Test
    public void allWorldCoordinatesRoundTrip() {
        for (int x : new int[] {-29999999, 0, 29999999})
            for (int y : new int[] {-512, 0, 255, 1705})
                for (int z : new int[] {-29999999, -4096, -1, 4096, 29999999})
                    assertEquals(Vec3DInt.from(x, y, z), BlockMap.unpackKey(BlockMap.packKey(x, y, z)));
    }

    @Test
    public void transformationsPreserveGroupsAndMaterials() {
        var graph = new PipelineContext(Vec3DInt.ZERO, 7, 5);
        var first = graph.copyMaterials(null, 2);
        var op = first.apply(new int[] {10, 1, 6});
        assertArrayEquals(new int[] {10, 1, 6, 2, 6}, op);
        assertEquals(6, first.apply(new int[] {10, 1, 7})[4]);
        var second = graph.copyMaterials(null, 2);
        assertArrayEquals(new int[] {10, 1, 6, 0, 7}, second.apply(op));
        var generated = new int[] {10, 1, 0x123456, TileMaterial.RGB};
        assertSame(generated, second.apply(generated));
        var map = new BlockMap();
        map.put(Vec3DInt.ONE, op);
        assertArrayEquals(op, map.entries().get(BlockMap.packKey(Vec3DInt.ONE)));
    }
}

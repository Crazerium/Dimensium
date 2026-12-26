/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.Test;

public class ModelImportTest {

    @Test
    public void svgUsesTransparencyAndVectorBounds() throws Exception {
        var file = Files.createTempFile("dimensium", ".svg");
        try {
            Files.write(
                    file,
                    ("<svg xmlns='http://www.w3.org/2000/svg' width='40' height='20'>"
                                    + "<path d='M 0 0 L 20 0 L 20 20 L 0 20 Z' fill='#ff6600'/></svg>")
                            .getBytes(StandardCharsets.UTF_8));
            var image = ImageMosaic.load(file.toFile());
            assertEquals(2 * image.getHeight(), image.getWidth());
            assertEquals(0xffff6600, image.getRGB(100, 100));
            assertEquals(0, image.getRGB(900, 100));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static byte[] example() {
        var json = ("{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"byteLength\":42}],"
                + "\"bufferViews\":[{\"byteLength\":36},{\"byteOffset\":36,\"byteLength\":6}],"
                + "\"accessors\":[{\"bufferView\":0,\"type\":\"VEC3\",\"componentType\":5126,\"count\":3},"
                + "{\"bufferView\":1,\"type\":\"SCALAR\",\"componentType\":5123,\"count\":3}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"indices\":1,\"material\":0}]}],"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorFactor\":[1,0,0,1]}}],"
                + "\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0,\"scale\":[1,2,1]}]}");
        while (json.length() % 4 != 0) json += " ";
        int length = 28 + json.length() + 44;
        ByteBuffer b = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(length).putInt(json.length()).putInt(0x4e4f534a);
        b.put(json.getBytes(StandardCharsets.UTF_8)).putInt(44).putInt(0x004e4942);
        for (float f : new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0}) b.putFloat(f);
        b.putShort((short) 0).putShort((short) 1).putShort((short) 2);
        return b.array();
    }

    @Test
    public void indexedTriangleFollowsNodeScaleAndMaterial() throws Exception {
        var model = new GlbModel(example());
        assertEquals(Vec3DInt.from(4, 8, 1), model.size(8));
        var cells = model.voxelize(8, Collections.emptyList(), true);
        assertTrue(cells.size() > 10 && cells.size() < 32);
        for (var block : cells) assertEquals(0xff0000, block.snapshot() & 0xffffff);
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsOutOfRangeIndex() throws Exception {
        var bytes = example();
        bytes[bytes.length - 4] = 8;
        new GlbModel(bytes);
    }
}

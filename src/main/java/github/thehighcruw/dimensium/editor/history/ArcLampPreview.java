/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.Loader;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/** Keep previews in the existing block-atlas tessellation pass. Never rebind textures mid-buffer. */
public final class ArcLampPreview extends TextureAtlasSprite {

    private static final Map<Integer, double[]> vertices = new HashMap<>();
    private static ArcLampPreview body, lens;
    private final ResourceLocation source;
    private boolean ready;

    private ArcLampPreview(String name) {
        super("dimensium:arc_" + name);
        source = resource(name);
    }

    static ResourceLocation resource(String name) {
        return new ResourceLocation("galacticraftcore", "textures/misc/" + name + ".png");
    }

    public static void stitch(TextureMap map) {
        if (map.getTextureType() != 0 || !Loader.isModLoaded("GalacticraftCore")) return;
        vertices.clear();
        body = new ArcLampPreview("underoil");
        lens = new ArcLampPreview("light");
        map.setTextureEntry(body.getIconName(), body);
        map.setTextureEntry(lens.getIconName(), lens);
    }

    @Override
    public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
        return true;
    }

    @Override
    public boolean load(IResourceManager manager, ResourceLocation location) {
        ready = false;
        try (var in = manager.getResource(source).getInputStream()) {
            var image = ImageIO.read(in);
            if (image == null
                    || image.getWidth() != image.getHeight()
                    || image.getWidth() < 16
                    || image.getWidth() > 2048
                    || Integer.bitCount(image.getWidth()) != 1) return true;
            var levels = new BufferedImage[1 + Math.max(4, Minecraft.getMinecraft().gameSettings.mipmapLevels)];
            levels[0] = image;
            loadSprite(levels, null, false);
            ready = true;
            return false;
        } catch (IOException | RuntimeException unavailable) {
            return true;
        }
    }

    private static double[] build(int pose) {
        var output = new ArrayList<double[]>();
        try {
            var models = ObjModels.lampMeshes();
            for (String name : new String[] {"lampbase", "lampmetal", "lamplight"}) {
                var model = models.get(name);
                if (model == null) return new double[0];
                var icon = name.equals("lamplight") ? lens : body;
                for (var group : model.groupObjects)
                    for (var face : group.faces) {
                        if (face.vertices == null
                                || face.textureCoordinates == null
                                || face.vertices.length != face.textureCoordinates.length
                                || face.vertices.length < 3
                                || face.vertices.length > 4
                                || output.size() >= 65536) return new double[0];
                        for (int i = 0; i < 4; i++) {
                            int index = Math.min(i, face.vertices.length - 1);
                            var v = face.vertices[index];
                            var uv = face.textureCoordinates[index];
                            var p = ObjModels.arcPoint(
                                    Vec3DDouble.from(v.x, v.y, v.z), pose / 4, pose % 4, !name.equals("lampbase"));
                            output.add(new double[] {
                                p.x() + .5,
                                p.y() + .5,
                                p.z() + .5,
                                icon.getInterpolatedU(16 * Math.max(0, Math.min(1, uv.u))),
                                icon.getInterpolatedV(16 * Math.max(0, Math.min(1, uv.v)))
                            });
                        }
                    }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return new double[0];
        }
        double[] data = new double[output.size() * 5];
        for (int i = 0; i < output.size(); i++) System.arraycopy(output.get(i), 0, data, i * 5, 5);
        return data;
    }

    public static boolean render(int x, int y, int z, int pose) {
        if (pose < 0 || pose >= 24 || body == null || !body.ready || !lens.ready) return false;
        var data = vertices.computeIfAbsent(pose, ArcLampPreview::build);
        if (data.length == 0) return false;
        var t = Tessellator.instance;
        t.setBrightness(0xf000f0);
        t.setColorOpaque_I(0xffffff);
        for (int i = 0; i < data.length; i += 5)
            t.addVertexWithUV(x + data[i], y + data[i + 1], z + data[i + 2], data[i + 3], data[i + 4]);
        return true;
    }
}

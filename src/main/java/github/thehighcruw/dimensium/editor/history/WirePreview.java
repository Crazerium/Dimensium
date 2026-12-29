/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IIcon;

/** Detached surface wire. Resolve the optional ProjectRed renderer only on the render thread. */
@Desugar
public record WirePreview(String id, int side, int mask, int color, boolean powered, int boxes) {

    private static final String PACKAGE = "mrtjp.projectred.transmission.";
    private static final Map<WirePreview, Model> CACHE = new HashMap<>();

    @Desugar
    private record Model(IIcon icon, double[] vertices, LittleMesh mesh) {}

    static void clear() {
        CACHE.clear();
    }

    WirePreview transform(TileTransform transform) {
        var part = new NBTTagCompound();
        if (side >= 0) part.setByte("side", (byte) side);
        part.setInteger("connMap", mask);
        if (!ProjectRedParts.remap(id, part, transform)) return null;
        return new WirePreview(
                id, side < 0 ? -1 : part.getByte("side"), part.getInteger("connMap"), color, powered, boxes);
    }

    private String definition() {
        return switch (id) {
            case "pr_redwire", "pr_fredwire" -> "RED_ALLOY";
            case "pr_insulated", "pr_finsulated" -> "INSULATED_" + (color & 15);
            case "pr_bundled", "pr_fbundled" -> color < 0 ? "BUNDLED_N" : "BUNDLED_" + (color & 15);
            case "pr_pwrlow", "pr_fpwrlow" -> "POWER_LOWLOAD";
            default -> throw new IllegalArgumentException("Unknown wire");
        };
    }

    private Model model() {
        if (CACHE.containsKey(this)) return CACHE.get(this);
        Model result = null;
        try {
            var registry = Class.forName(PACKAGE + "WireDef$");
            var def = registry.getMethod(definition())
                    .invoke(registry.getField("MODULE$").get(null));
            int thickness = ((Number) def.getClass().getMethod("thickness").invoke(def)).intValue();
            var icons = (IIcon[]) def.getClass().getMethod("wireSprites").invoke(def);
            if (icons == null || icons.length == 0) return null;
            IIcon icon = icons[powered && icons.length > 1 ? 1 : 0];
            if (icon == null) return null;
            if (side < 0) result = framed(icon, thickness);
            else {
                var type = Class.forName(PACKAGE + "RenderWire$");
                var renderer = type.getField("MODULE$").get(null);
                int key = (int) type.getMethod("modelKey", int.class, int.class, int.class)
                        .invoke(renderer, side, thickness, mask);
                result = read(
                        icon,
                        vertices(type.getMethod("getOrGenerateModel", int.class).invoke(renderer, key)));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Keep the connection boxes when the installed renderer has a different API.
        }
        if (CACHE.size() >= 512) CACHE.clear();
        CACHE.put(this, result);
        return result;
    }

    static int connections(int mask) {
        return (mask | (mask >>> 6)) & 63;
    }

    private static Object[] vertices(Object model) throws ReflectiveOperationException {
        if (model.getClass().getField("vp").getInt(model) != 4) throw new IllegalArgumentException("Expected quads");
        return (Object[]) model.getClass().getField("verts").get(model);
    }

    private Model framed(IIcon icon, int thickness) throws ReflectiveOperationException {
        var type = Class.forName(PACKAGE + "RenderFramedWire$");
        var renderer = type.getField("MODULE$").get(null);
        var key = type.getDeclaredMethod("modelKey", int.class, int.class);
        var wire = type.getDeclaredMethod("getOrGenerateWireModel", int.class);
        key.setAccessible(true);
        wire.setAccessible(true);
        int connections = connections(mask);
        var model = wire.invoke(renderer, key.invoke(renderer, thickness, connections));
        var frames = (Object[]) type.getMethod("mrtjp$projectred$transmission$RenderFramedWire$$frameModels")
                .invoke(renderer);
        if (frames.length < 7) return null;
        var all = new ArrayList<Object>();
        java.util.Collections.addAll(all, vertices(model));
        for (int i = 0; i <= 6; i++) {
            if (i == 6 || (connections & (1 << i)) != 0) java.util.Collections.addAll(all, vertices(frames[i]));
        }
        return read(icon, all.toArray());
    }

    int sprite(ObjTextures textures) {
        var model = model();
        return model == null ? 0 : textures.sprite(model.icon, tint());
    }

    private int tint() {
        return id.endsWith("redwire") ? powered ? 0xff2020 : 0x980909 : 0xffffff;
    }

    private static Model read(IIcon icon, Object[] data) throws ReflectiveOperationException {
        if (data.length == 0 || data.length > 2048 || data.length % 4 != 0) return null;
        var position = data[0].getClass().getField("vec");
        var tex = data[0].getClass().getField("uv");
        var x = position.getType().getField("x");
        var y = position.getType().getField("y");
        var z = position.getType().getField("z");
        var u = tex.getType().getField("u");
        var v = tex.getType().getField("v");
        double[] values = new double[data.length * 5];
        int i = 0;
        for (var vertex : data) {
            var vector = position.get(vertex);
            var uv = tex.get(vertex);
            values[i++] = x.getDouble(vector);
            values[i++] = y.getDouble(vector);
            values[i++] = z.getDouble(vector);
            values[i++] = u.getDouble(uv);
            values[i++] = v.getDouble(uv);
        }
        return new Model(icon, values, surface(values));
    }

    static LittleMesh surface(double[] values) {
        var faces = new ArrayList<LittleMesh.Triangle>();
        for (int i = 0; i < values.length; i += 20) {
            var a = vertex(values, i);
            var c = vertex(values, i + 10);
            var first = LittleMesh.Triangle.of(a, vertex(values, i + 5), c);
            var second = LittleMesh.Triangle.of(a, c, vertex(values, i + 15));
            if (first != null) faces.add(first);
            if (second != null) faces.add(second);
        }
        return LittleMesh.surface(faces);
    }

    private static LittleMesh.Vertex vertex(double[] values, int i) {
        return new LittleMesh.Vertex(values[i], values[i + 1], values[i + 2]);
    }

    public boolean render(int x, int y, int z) {
        var model = model();
        if (model == null) return false;
        var t = Tessellator.instance;
        t.setBrightness(0xf000f0);
        t.setColorOpaque_I(tint());
        var vertices = model.vertices;
        for (int i = 0; i < vertices.length; i += 5) {
            t.addVertexWithUV(
                    x + vertices[i],
                    y + vertices[i + 1],
                    z + vertices[i + 2],
                    model.icon.getInterpolatedU(vertices[i + 3] * 16),
                    model.icon.getInterpolatedV(vertices[i + 4] * 16));
        }
        return true;
    }

    public static List<TileVisuals.Box> thumbnail(List<TileVisuals.Box> parts) {
        List<TileVisuals.Box> output = null;
        for (int i = 0; i < parts.size(); i++) {
            var b = parts.get(i);
            var model = b.wire() == null ? null : b.wire().model();
            if (model == null) {
                if (output != null) output.add(b);
                continue;
            }
            if (output == null) output = new ArrayList<>(parts.subList(0, i));
            output.add(new TileVisuals.Box(0, 0, 0, 16, 16, 16, b.material(), b.meta(), b.rgb(), model.mesh, b.wire()));
            i += b.wire().boxes - 1;
        }
        return output == null ? parts : output;
    }
}

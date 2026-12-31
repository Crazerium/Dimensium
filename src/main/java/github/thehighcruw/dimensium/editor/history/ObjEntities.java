/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.google.gson.Gson;
import cpw.mods.fml.relauncher.ReflectionHelper;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.entity.item.EntityPainting;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

/** Render data only. Never serialize entity NBT, inventories or players. */
final class ObjEntities {

    private final List<Description> descriptions = new ArrayList<>();

    static final class Description {

        final String type;
        final String object;
        final double[] position;
        final float yaw, pitch;
        String geometry = "marker";

        double height = 1.5, scale = 1, center;

        Description(Vec3DInt p, float rotation) {
            type = object = "blocks";
            position = new double[] {p.x() + .5, p.y(), p.z() + .5};
            yaw = rotation;
            pitch = 0;
            height = 1;
        }

        Description(Entity e, Vec3DInt origin, int index) {
            String id = EntityList.getEntityString(e);
            type = id == null ? e.getClass().getSimpleName() : id;
            object = "entity_" + index + "_" + type.replaceAll("[^A-Za-z0-9_.-]", "_");
            position = new double[] {e.posX - origin.x(), e.posY - origin.y(), e.posZ - origin.z()};
            yaw = e.rotationYaw;
            pitch = e.rotationPitch;
        }
    }

    void capture(World world, SelectionState selection, Vec3DInt origin, ObjTextures textures) {
        for (Object value : world.loadedEntityList.toArray()) {
            if (!(value instanceof Entity e)
                    || e.isDead
                    || e instanceof EntityPlayer
                    || e == Minecraft.getMinecraft().renderViewEntity) continue;
            var cell = Vec3DInt.from((int) Math.floor(e.posX), (int) Math.floor(e.posY), (int) Math.floor(e.posZ));
            if (!selection.contains(cell)
                    && !(e instanceof EntityHanging h
                            && selection.contains(Vec3DInt.from(h.field_146063_b, h.field_146064_c, h.field_146062_d))))
                continue;
            var description = new Description(e, origin, descriptions.size());
            descriptions.add(description);
            var polygons = textures.batch.polygons;
            int mark = polygons.size();
            try {
                if (e instanceof EntityPainting painting) {
                    var art = painting.art;
                    int id = textures.resource(
                            new ResourceLocation("textures/painting/paintings_kristoffer_zetterstrand.png"));
                    panel(
                            description,
                            id,
                            art.sizeX / 16f,
                            art.sizeY / 16f,
                            art.offsetX / 256f,
                            art.offsetY / 256f,
                            art.sizeX / 256f,
                            art.sizeY / 256f,
                            0,
                            polygons);
                    description.geometry = "painting";
                } else if (e instanceof EntityItemFrame || e instanceof EntityItem) {
                    var stack =
                            e instanceof EntityItemFrame f ? f.getDisplayedItem() : ((EntityItem) e).getEntityItem();
                    if (e instanceof EntityItemFrame) {
                        int border = textures.sprite(net.minecraft.init.Blocks.planks.getIcon(3, 0), 0xffffff);
                        panel(description, border, .75f, .75f, 0, 0, 1, 1, 0, polygons);
                    }
                    if (stack != null) {
                        int id = stack.getItemSpriteNumber() == 0
                                ? textures.sprite(stack.getIconIndex(), 0xffffff)
                                : textures.item(stack.getIconIndex());
                        panel(
                                description,
                                id,
                                .5f,
                                .5f,
                                0,
                                0,
                                1,
                                1,
                                e instanceof EntityItemFrame f ? f.getRotation() : 0,
                                polygons);
                    }
                    if (polygons.size() > mark) description.geometry = "item";
                } else {
                    if (e instanceof EntityLivingBase living) model(living, description, textures);
                    if (polygons.size() == mark) {
                        var render = RenderManager.instance.getEntityRenderObject(e);
                        if (render != null) inspectModel(render, description, textures, texture(render, e));
                    }
                    if (polygons.size() > mark) description.geometry = "model";
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
                polygons.subList(mark, polygons.size()).clear();
            }
            if ("marker".equals(description.geometry)) {
                var p = description.position;
                polygons.add(new ObjBatch.Polygon(
                        description.object, 0, new float[] {(float) p[0], (float) p[1], (float) p[2], 0, 0}));
            }
        }
    }

    private static void panel(
            Description e,
            int id,
            float w,
            float h,
            float u,
            float v,
            float du,
            float dv,
            int rotation,
            List<ObjBatch.Polygon> out) {
        float[] face = new float[20];
        double angle = Math.toRadians(e.yaw), sin = Math.sin(angle), cos = Math.cos(angle);
        double distance = w < .6f ? .01 : 0;
        for (int i = 0; i < 4; i++) {
            double x = (i == 0 || i == 3 ? -.5 : .5) * w;
            face[5 * i] = (float) (e.position[0] + x * cos - distance * sin);
            face[5 * i + 1] = (float) (e.position[1] + (i < 2 ? -.5 : .5) * h);
            face[5 * i + 2] = (float) (e.position[2] + x * sin + distance * cos);
            int j = (i + rotation) & 3;
            face[5 * i + 3] = u + ((j == 0 || j == 3) ? 0 : du);
            face[5 * i + 4] = 1 - v - (j < 2 ? dv : 0);
        }
        out.add(new ObjBatch.Polygon(e.object, id, face));
    }

    private static ResourceLocation texture(Render renderer, Entity e) throws ReflectiveOperationException {
        for (var method : Render.class.getDeclaredMethods()) {
            if (method.getReturnType() == ResourceLocation.class
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0] == Entity.class) {
                method.setAccessible(true);
                return (ResourceLocation) method.invoke(renderer, e);
            }
        }
        return null;
    }

    private static void model(EntityLivingBase living, Description e, ObjTextures textures)
            throws ReflectiveOperationException {
        var render = RenderManager.instance.getEntityRenderObject(living);
        if (!(render instanceof RendererLivingEntity renderer)) return;
        ModelBase model =
                ReflectionHelper.getPrivateValue(RendererLivingEntity.class, renderer, "mainModel", "field_77045_g");
        if (model == null) return;
        int id = textures.resource(texture(renderer, living));
        // Posing a shared model would modify Minecraft's next draw. Pose a fresh vanilla model when possible.
        if (model.getClass().getName().startsWith("net.minecraft.client.model.")) {
            try {
                var fresh = model.getClass().getConstructor().newInstance();
                fresh.isChild = living.isChild();
                fresh.setLivingAnimations(living, living.limbSwing, living.limbSwingAmount, 0);
                fresh.setRotationAngles(
                        living.limbSwing,
                        living.limbSwingAmount,
                        living.ticksExisted,
                        living.rotationYawHead - living.renderYawOffset,
                        living.rotationPitch,
                        .0625f,
                        living);
                model = fresh;
            } catch (ReflectiveOperationException ignored) {
                /* keep current pose */
            }
        }
        emit(model.boxList, e, id, living.renderYawOffset, textures);
    }

    static boolean tile(TileEntity tile, Vec3DInt relative, int meta, ObjTextures textures) {
        var polygons = textures.batch.polygons;
        int start = polygons.size();
        try {
            var renderer = TileEntityRendererDispatcher.instance.getSpecialRenderer(tile);
            if (renderer == null) return false;
            float yaw =
                    switch (meta) {
                        case 2 -> 180;
                        case 4 -> 90;
                        case 5 -> -90;
                        default -> 0;
                    };
            if (tile.getClass().getName().equals(ObjModels.DISH)) {
                new ObjModels().dish(renderer, tile, relative, textures);
            } else if (tile.getClass().getName().equals(LampFixture.ARC)) {
                new ObjModels().arc(renderer, tile, relative, meta, textures);
            } else if (tile.getClass().getName().equals(TileSnapshots.POTATO)) {
                var e = new Description(relative, meta * 90f - 180f);
                e.height = 1.5;
                var model = (ModelBase) Class.forName("vazkii.botania.client.model.ModelTinyPotato")
                        .getConstructor()
                        .newInstance();
                int id = textures.resource(new ResourceLocation("botania", "textures/model/tinyPotato.png"));
                if (id != 0) emit(model.boxList, e, id, e.yaw, textures);
            } else if (tile.getClass() == net.minecraft.tileentity.TileEntitySign.class) {
                boolean standing = tile.getBlockType() == net.minecraft.init.Blocks.standing_sign;
                var e = new Description(relative, standing ? meta * 22.5f : yaw);
                e.scale = 2.0 / 3;
                e.height = standing ? .75 : .4375;
                if (!standing) {
                    var d = net.minecraftforge.common.util.ForgeDirection.getOrientation(meta);
                    e.position[0] -= d.offsetX * .4375;
                    e.position[2] -= d.offsetZ * .4375;
                }
                var sign = new net.minecraft.client.model.ModelSign();
                sign.signStick.showModel = standing;
                int board = textures.resource(new ResourceLocation("textures/entity/sign.png"));
                emit(sign.boxList, e, board, e.yaw, textures);
                int ink = textures.signText(((net.minecraft.tileentity.TileEntitySign) tile).signText);
                if (ink > 0) overlaySign(textures.batch.polygons, start, e.yaw, ink);
            } else if (tile.getClass() == net.minecraft.tileentity.TileEntityChest.class
                    || tile.getClass() == net.minecraft.tileentity.TileEntityEnderChest.class) {
                String kind = tile.getClass() == net.minecraft.tileentity.TileEntityEnderChest.class
                        ? "ender"
                        : tile.getBlockType() == net.minecraft.init.Blocks.trapped_chest ? "trapped" : "normal";
                var e = new Description(relative, yaw);
                e.center = .5;
                var model = new net.minecraft.client.model.ModelChest();
                emit(
                        model.boxList,
                        e,
                        textures.resource(new ResourceLocation("textures/entity/chest/" + kind + ".png")),
                        yaw,
                        textures);
            } else inspectModel(renderer, new Description(relative, yaw), textures, null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            polygons.subList(start, polygons.size()).clear();
        }
        return polygons.size() > start;
    }

    // Read ordinary model boxes without invoking arbitrary TESR OpenGL code or changing the live pose.
    private static void inspectModel(Object renderer, Description e, ObjTextures textures, ResourceLocation explicit)
            throws ReflectiveOperationException {
        new ObjModels().capture(renderer, e, textures, explicit);
    }

    static void overlaySign(List<ObjBatch.Polygon> out, int start, float yaw, int ink) {
        // ModelSign's first box is the board. Select its front by UVs, then reuse
        // the exact transformed quad so wall and standing signs share the mesh.
        var normal = turn(Vec3DDouble.from(0, 0, .0005), 0, -Math.toRadians(yaw), 0);
        for (int i = start; i < Math.min(start + 6, out.size()); i++) {
            var base = out.get(i);
            if (base.data.length != 20) continue;
            float u = 0, v = 0;
            for (int j = 0; j < 20; j += 5) {
                u += base.data[j + 3];
                v += base.data[j + 4];
            }
            if (Math.abs(u / 4 - 14f / 64) > .001 || Math.abs(v / 4 - .75) > .001) continue;
            var face = base.data.clone();
            for (int j = 0; j < 20; j += 5) {
                face[j] += normal.x();
                face[j + 1] += normal.y();
                face[j + 2] += normal.z();
            }
            out.add(new ObjBatch.Polygon(base.object, ink, face));
            return;
        }
    }

    private static void emit(List<ModelRenderer> roots, Description e, int id, float yaw, ObjTextures textures) {
        emit(roots, e, java.util.Collections.emptyMap(), yaw, textures, id);
    }

    static void emit(
            List<ModelRenderer> roots,
            Description e,
            java.util.Map<ModelRenderer, Integer> ids,
            float yaw,
            ObjTextures textures) {
        emit(roots, e, ids, yaw, textures, 0);
    }

    private static void emit(
            List<ModelRenderer> roots,
            Description e,
            java.util.Map<ModelRenderer, Integer> ids,
            float yaw,
            ObjTextures textures,
            int fallback) {
        Set<ModelRenderer> children = new HashSet<>(), visited = new HashSet<>();
        for (var part : roots) if (part.childModels != null) children.addAll(part.childModels);
        for (var part : roots)
            if (!children.contains(part))
                part(
                        part,
                        e,
                        ids.getOrDefault(part, fallback),
                        yaw,
                        new ArrayList<>(),
                        visited,
                        textures.batch.polygons);
    }

    private static void part(
            ModelRenderer part,
            Description e,
            int id,
            float yaw,
            List<ModelRenderer> chain,
            Set<ModelRenderer> visited,
            List<ObjBatch.Polygon> out) {
        if (!part.showModel || part.isHidden || chain.size() > 64 || !visited.add(part)) return;
        chain.add(part);
        for (ModelBox cube : part.cubeList) {
            TexturedQuad[] quads = ReflectionHelper.getPrivateValue(ModelBox.class, cube, "quadList", "field_78254_i");
            for (var quad : quads) {
                if (quad == null || quad.nVertices != 4) continue;
                float[] face = new float[20];
                for (int i = 0; i < 4; i++) {
                    var vertex = quad.vertexPositions[i];
                    var p = Vec3DDouble.fromVec3(vertex.vector3D).divide(16);
                    for (int j = chain.size() - 1; j >= 0; j--) {
                        var m = chain.get(j);
                        p = turn(p, m.rotateAngleX, m.rotateAngleY, m.rotateAngleZ)
                                .plus(Vec3DDouble.from(
                                        m.offsetX + m.rotationPointX / 16,
                                        m.offsetY + m.rotationPointY / 16,
                                        m.offsetZ + m.rotationPointZ / 16));
                    }
                    double center = e.center;
                    p = turn(
                            Vec3DDouble.from(
                                    (p.x() - center) * e.scale, e.height - e.scale * p.y(), (center - p.z()) * e.scale),
                            0,
                            -Math.toRadians(yaw),
                            0);
                    face[5 * i] = (float) (p.x() + e.position[0]);
                    face[5 * i + 1] = (float) (p.y() + e.position[1]);
                    face[5 * i + 2] = (float) (p.z() + e.position[2]);
                    face[5 * i + 3] = vertex.texturePositionX;
                    face[5 * i + 4] = 1 - vertex.texturePositionY;
                }
                out.add(new ObjBatch.Polygon(e.object, id, face));
            }
        }
        if (part.childModels != null) for (var child : part.childModels) part(child, e, id, yaw, chain, visited, out);
        chain.remove(chain.size() - 1);
    }

    static Vec3DDouble turn(Vec3DDouble p, double a, double b, double c) {
        double y = p.y() * Math.cos(a) - p.z() * Math.sin(a), z = p.z() * Math.cos(a) + p.y() * Math.sin(a);
        double x = p.x() * Math.cos(b) + z * Math.sin(b);
        return Vec3DDouble.from(
                x * Math.cos(c) - y * Math.sin(c),
                x * Math.sin(c) + y * Math.cos(c),
                z * Math.cos(b) - p.x() * Math.sin(b));
    }

    void write(Path folder) throws IOException {
        if (descriptions.isEmpty()) return;
        try (var out = Files.newBufferedWriter(folder.resolve("entities.json"))) {
            new Gson().toJson(descriptions, out);
        }
    }
}

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.awt.Color;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.World;

/** Optional DH 3.5 bridge. Nothing is written to terrain, chunk data or the LOD database. */
@SideOnly(Side.CLIENT)
final class DistantRoutes {

    private static final String API = "com.seibel.distanthorizons.api.";

    private static final class Holder {

        static final Api BRIDGE = find();

        static Api find() {
            try {
                return new Api();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
                return null;
            }
        }
    }

    private static final class Api {

        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName(API + name);
        }

        final Class<?> delayed = type("DhApi$Delayed");
        final Class<?> vec = type("objects.math.DhApiVec3d");
        final Class<?> mat = type("enums.rendering.EDhApiBlockMaterial");
        final Class<?> group = type("interfaces.render.IDhApiRenderableBoxGroup");
        final Class<?> graphics = type("interfaces.config.client.IDhApiGraphicsConfig");
        final Class<?> register = type("interfaces.render.IDhApiCustomRenderRegister");
        final Method active = group.getMethod("setActive", boolean.class);
        final Method origin = group.getMethod("setOriginBlockPos", vec);
        final Method getId = group.getMethod("getId");
        final Method remove = register.getMethod("remove", long.class);
        final Method add = register.getMethod("add", group);
        final Method make = type("interfaces.render.IDhApiCustomRenderObjectFactory")
                .getMethod("createRelativePositionedGroup", String.class, vec, List.class);
        final Method value = type("interfaces.config.IDhApiConfigValue").getMethod("getValue");
        final Method config = type("interfaces.config.IDhApiConfig").getMethod("graphics");
        final Method levels = type("interfaces.world.IDhApiWorldProxy").getMethod("getAllLoadedLevelWrappers");
        final Method wrapped = type("interfaces.IDhApiUnsafeWrapper").getMethod("getWrappedMcObject");
        final Method registry = type("interfaces.world.IDhApiLevelWrapper").getMethod("getRenderRegister");
        final Constructor<?> vector = vec.getConstructor(double.class, double.class, double.class);
        final Constructor<?> box = type("objects.render.DhApiRenderableBox").getConstructor(vec, vec, Color.class, mat);
        final Object solid = mat.getField("UNKNOWN").get(null);

        Api() throws ReflectiveOperationException {}

        Object current(World world) throws ReflectiveOperationException {
            Object proxy = delayed.getField("worldProxy").get(null);
            if (proxy != null)
                for (Object level : (Iterable<?>) levels.invoke(proxy))
                    if (wrapped.invoke(level) == world) return registry.invoke(level);
            return null;
        }

        double range() throws ReflectiveOperationException {
            var cfg = delayed.getField("configs").get(null);
            if (cfg == null) return 0;
            var options = config.invoke(cfg);
            if (!Boolean.TRUE.equals(
                    value.invoke(graphics.getMethod("renderingEnabled").invoke(options)))) return 0;
            return 16d
                    * ((Number) value.invoke(
                                    graphics.getMethod("chunkRenderDistance").invoke(options)))
                            .intValue();
        }
    }

    private static final class View {

        Reel.Frame frame;
        int direction;
        Object group;
        long id;
    }

    private final Map<Integer, View> visible = new HashMap<>();
    private Object registry, factory;
    private double range;
    private long checked;
    private boolean disabled;
    private final String name = "blockreel:route_" + java.util.UUID.randomUUID();

    void update(World world) {
        var api = Holder.BRIDGE;
        if (api == null || disabled) return;
        long now = System.nanoTime();
        if (checked != 0 && now - checked < 1000000000L) return;
        checked = now;
        try {
            range = api.range();
            factory = api.delayed.getField("customRenderObjectFactory").get(null);
            var current = range > 0 && factory != null ? api.current(world) : null;
            if (current != registry) {
                clear();
                registry = current;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            clear();
            // The API can exist before a level is ready. Retry on the next poll.
        }
    }

    void clear() {
        for (var entry : visible.values()) remove(entry);
        visible.clear();
        registry = null;
        checked = 0;
    }

    private void remove(View view) {
        try {
            Holder.BRIDGE.active.invoke(view.group, false);
            Holder.BRIDGE.remove.invoke(registry, view.id);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // The DH level can already have been disposed by the time Minecraft unloads it.
        }
    }

    void hide(int index) {
        var old = visible.remove(index);
        if (old != null) remove(old);
    }

    void show(int index, double distanceSq, ReelFiles file, long elapsed, double[] p, double[] tangent) {
        if (registry == null || distanceSq > range * range) {
            hide(index);
            return;
        }
        var api = Holder.BRIDGE;
        try {
            var frame = file.reel.frames.get(file.reel.frame(elapsed, false));
            int turn = (int) Math.round(Math.atan2(tangent[0] - p[0], tangent[2] - p[2]) * 2 / Math.PI) & 3;
            var pos = api.vector.newInstance(p[0], p[1], p[2]);
            var current = visible.get(index);
            if (current != null && current.frame == frame && current.direction == turn) {
                api.origin.invoke(current.group, pos);
                return;
            }
            hide(index);
            List<Object> boxes = new ArrayList<>();
            for (int[] cell : coarse(file.reel, frame)) {
                int i = cell[6];
                var map = file.blocks[i].getMapColor(file.metadata[i] & 15);
                Color color = new Color(map == null ? 0x888888 : map.colorValue);
                double x = cell[0] - .5 * file.reel.w, z = cell[2] - .5 * file.reel.d;
                double u = cell[3] - .5 * file.reel.w, w = cell[5] - .5 * file.reel.d;
                for (int j = 0; j < turn; j++) {
                    double a = x, b = u;
                    x = z;
                    u = w;
                    z = -b;
                    w = -a;
                }
                boxes.add(api.box.newInstance(
                        api.vector.newInstance(x, (double) cell[1], z),
                        api.vector.newInstance(u, (double) cell[4], w),
                        color,
                        api.solid));
            }
            if (boxes.isEmpty()) return;
            var view = new View();
            view.frame = frame;
            view.direction = turn;
            view.group = api.make.invoke(factory, name + "_" + index, pos, boxes);
            view.id = (long) api.getId.invoke(view.group);
            api.active.invoke(view.group, true);
            api.add.invoke(registry, view.group);
            visible.put(index, view);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            disabled = true;
            clear();
            org.apache.logging.log4j.LogManager.getLogger("Block Reel").warn("Distant route unavailable", error);
        }
    }

    // At most 4x4x4 boxes per instance. Shrink every occupied bin to its actual block bounds.
    static List<int[]> coarse(Reel a, Reel.Frame frame) {
        var bins = new int[64][];
        List<int[]> result = new ArrayList<>();
        for (int i = 0; i < frame.cells.length; i++) {
            if (frame.cells[i] == 0) continue;
            int x = i % a.w, y = i / (a.w * a.d), z = i / a.w % a.d;
            int index = 4 * x / a.w + 4 * (4 * y / a.h) + 16 * (4 * z / a.d);
            int[] b = bins[index];
            if (b == null) {
                b = new int[] {x, y, z, x + 1, y + 1, z + 1, frame.cells[i]};
                bins[index] = b;
                result.add(b);
            } else {
                b[0] = Math.min(b[0], x);
                b[1] = Math.min(b[1], y);
                b[2] = Math.min(b[2], z);
                b[3] = Math.max(b[3], x + 1);
                b[4] = Math.max(b[4], y + 1);
                b[5] = Math.max(b[5], z + 1);
            }
        }
        return result;
    }
}

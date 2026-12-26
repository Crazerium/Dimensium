/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

public final class ReelWorld extends WorldSavedData {

    private static final String KEY = "blockreel";
    final Map<String, Long> routes = new LinkedHashMap<>();
    byte[] bundle;
    final Map<String, Playback> active = new LinkedHashMap<>();

    public ReelWorld(String name) {
        super(name);
    }

    static ReelWorld load(World world) {
        var store = world.perWorldStorage;
        var state = (ReelWorld) store.loadData(ReelWorld.class, KEY);
        if (state == null) {
            state = new ReelWorld(KEY);
            store.setData(KEY, state);
        }
        return state;
    }

    @Override
    public void readFromNBT(NBTTagCompound n) {
        active.clear();
        routes.clear();
        var paths = n.getTagList("routes", 10);
        if (!n.hasKey("routes", 9)) readRoute(n);
        for (int i = 0; i < Math.min(paths.tagCount(), ReelBundle.MAX_ROUTES); i++)
            readRoute(paths.getCompoundTagAt(i));
        bundle = null;
        var list = n.getTagList("instances", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            var item = list.getCompoundTagAt(i);
            active.put(item.getString("id"), new Playback(item));
        }
    }

    private void readRoute(NBTTagCompound entry) {
        String name = entry.getString("route");
        long tick = entry.getLong("routeStart");
        if (name.matches("[a-zA-Z0-9_-]{1,48}") && tick >= 0) routes.put(name, tick);
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        var paths = new NBTTagList();
        routes.forEach((name, tick) -> {
            var entry = new NBTTagCompound();
            entry.setString("route", name);
            entry.setLong("routeStart", tick);
            paths.appendTag(entry);
        });
        n.removeTag("route");
        n.removeTag("routeStart");
        n.setTag("routes", paths);
        var list = new NBTTagList();
        active.forEach((id, instance) -> {
            var item = new NBTTagCompound();
            item.setString("id", id);
            instance.write(item);
            list.appendTag(item);
        });
        n.setTag("instances", list);
    }
}

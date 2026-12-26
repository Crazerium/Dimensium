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
    String route = "";
    long start;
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
        route = n.getString("route");
        start = n.getLong("routeStart");
        bundle = null;
        var list = n.getTagList("instances", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            var item = list.getCompoundTagAt(i);
            active.put(item.getString("id"), new Playback(item));
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        n.setString("route", route);
        n.setLong("routeStart", start);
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

/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.IOException;
import net.minecraft.server.MinecraftServer;
import org.apache.logging.log4j.LogManager;

@Mod(
        modid = "blockreel",
        name = "Block Reel",
        version = github.thehighcruw.dimensium.Tags.VERSION,
        acceptableRemoteVersions = "*")
public final class BlockReel {

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(this);
        FMLCommonHandler.instance().bus().register(new ReelSync());
        if (event.getSide().isClient()) ReelStudio.register();
    }

    @Mod.EventHandler
    public void start(FMLServerStartingEvent event) {
        event.registerServerCommand(new ReelCommand());
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppedEvent event) {
        ReelFiles.clear();
        ReelSync.reset();
    }

    @SubscribeEvent
    public void onTick(TickEvent.WorldTickEvent event) {
        var w = event.world;
        if (event.phase != TickEvent.Phase.END || w.isRemote || w.playerEntities.isEmpty()) return;
        ReelWorld state = ReelWorld.load(w);
        ReelSync.tick(w, state);
        if (state.active.isEmpty()) return;
        int distance =
                16 * MinecraftServer.getServer().getConfigurationManager().getViewDistance();
        for (var entry : state.active.entrySet()) {
            Playback p = entry.getValue();
            try {
                if (p.tick(w, distance)) state.markDirty();
            } catch (IOException | RuntimeException error) {
                p.stopped = true;
                state.markDirty();
                LogManager.getLogger("Block Reel").warn("Stopped animation {}", entry.getKey(), error);
            }
        }
    }
}

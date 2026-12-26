/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import org.apache.logging.log4j.LogManager;

/** Optional, server-to-client only. Each connection receives at most one slice per world tick. */
public final class ReelSync {

    private static final String CHANNEL = "BlockReel1";
    private static final int SLICE = 24000;
    private static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel(CHANNEL);
    private static final Map<NetworkManager, Transfer> connections = Collections.synchronizedMap(new WeakHashMap<>());
    private static final byte[] EMPTY = new byte[0];
    private static final Receiver receiver = new Receiver();

    ReelSync() {
        NETWORK.registerMessage(new Handler(), Chunk.class, 0, Side.CLIENT);
    }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (event.side != Side.SERVER || !event.registrations.contains(CHANNEL)) return;
        if ("REGISTER".equals(event.operation)) connections.put(event.manager, new Transfer());
        else connections.remove(event.manager);
    }

    @SubscribeEvent
    public void disconnect(FMLNetworkEvent.ServerDisconnectionFromClientEvent event) {
        connections.remove(event.manager);
    }

    @SubscribeEvent
    public void leave(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        receiver.clear();
    }

    @SubscribeEvent
    public void onRespawn(cpw.mods.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP player && player.playerNetServerHandler != null) {
            connections.computeIfPresent(
                    player.playerNetServerHandler.netManager, (manager, previous) -> new Transfer());
        }
    }

    static void reset() {
        connections.clear();
    }

    static byte[] load(String name, long start) throws IOException {
        var dir = MinecraftServer.getServer().getFile("blockreels").toPath();
        var route = ReelRoute.load(dir, name);
        var models = new ArrayList<Reel>();
        for (String file : route.recordings.split(",")) models.add(ReelFiles.get(file).reel);
        return new ReelBundle(route, start, models).encode();
    }

    static byte[] pack(Map<String, Long> routes, boolean loading) throws IOException {
        if (routes.size() > ReelBundle.MAX_ROUTES) throw new IOException("At most eight routes per dimension");
        var entries = new ArrayList<byte[]>();
        int available = ReelBundle.LIMIT - (routes.size() > 1 ? 9 + 4 * routes.size() : 0);
        for (var entry : routes.entrySet()) {
            try {
                byte[] item = load(entry.getKey(), entry.getValue());
                if (item.length > available) throw new IOException("Combined routes exceed 8 MiB");
                entries.add(item);
                available -= item.length;
            } catch (IOException | RuntimeException error) {
                if (!loading) throw error;
                LogManager.getLogger("Block Reel").warn("Cannot load shared route {}", entry.getKey(), error);
            }
        }
        return ReelBundle.pack(entries);
    }

    private static final class Transfer {

        byte[] sent;
        int offset;
        int dimension;
    }

    static void tick(World world, ReelWorld state) {
        int dimension = world.provider.dimensionId;
        if (state.bundle == null) {
            state.bundle = EMPTY;
            try {
                state.bundle = pack(state.routes, true);
            } catch (IOException invalid) {
                LogManager.getLogger("Block Reel").warn("Cannot package shared routes", invalid);
            }
        }
        byte[] current = state.bundle;
        for (Object obj : world.playerEntities) {
            if (!(obj instanceof EntityPlayerMP player) || player.playerNetServerHandler == null) continue;
            var manager = player.playerNetServerHandler.netManager;
            Transfer client = connections.get(manager);
            if (client == null && manager.isLocalChannel()) {
                client = new Transfer();
                connections.put(manager, client);
            }
            if (client == null) continue;
            if (client.sent != current || dimension != client.dimension) {
                boolean stop = client.sent != null && client.sent.length > 0 && current.length == 0;
                client.sent = current;
                client.offset = 0;
                client.dimension = dimension;
                if (stop) NETWORK.sendTo(new Chunk(dimension, current, 0), player);
            }
            if (client.offset >= current.length) continue;
            var chunk = new Chunk(dimension, current, client.offset);
            NETWORK.sendTo(chunk, player);
            client.offset += chunk.bytes.length;
        }
    }

    public static final class Chunk implements IMessage {

        private int dimension, total, offset;
        private byte[] bytes;

        public Chunk() {}

        Chunk(int dimension, byte[] all, int offset) {
            this.dimension = dimension;
            this.offset = offset;
            total = all.length;
            bytes = java.util.Arrays.copyOfRange(all, offset, Math.min(total, offset + SLICE));
        }

        @Override
        public void toBytes(ByteBuf out) {
            out.writeInt(dimension).writeInt(total).writeInt(offset).writeBytes(bytes);
        }

        @Override
        public void fromBytes(ByteBuf in) {
            if (in.readableBytes() < 12) return;
            dimension = in.readInt();
            total = in.readInt();
            offset = in.readInt();
            if (total < 0
                    || total > ReelBundle.LIMIT
                    || offset < 0
                    || offset > total
                    || (offset == total && total > 0)
                    || in.readableBytes() != Math.min(SLICE, total - offset)) return;
            bytes = new byte[in.readableBytes()];
            in.readBytes(bytes);
        }
    }

    static final class Receiver {

        private Object connection;
        private int dimension, next;
        private byte[] buffer;

        synchronized void clear() {
            buffer = null;
            connection = null;
            next = 0;
        }

        synchronized void accept(Object sender, Chunk part) {
            if (part.bytes == null) {
                clear();
                return;
            }
            if (part.offset == 0) {
                connection = sender;
                dimension = part.dimension;
                buffer = new byte[part.total];
                next = 0;
            }
            if (connection != sender
                    || dimension != part.dimension
                    || buffer == null
                    || buffer.length != part.total
                    || part.offset != next) {
                clear();
                return;
            }
            System.arraycopy(part.bytes, 0, buffer, next, part.bytes.length);
            next += part.bytes.length;
        }

        synchronized byte[] take(Object sender, int dim) {
            if (connection != sender || dim != dimension || buffer == null || next != buffer.length) return null;
            byte[] data = buffer;
            clear();
            return data;
        }
    }

    static byte[] take(Object sender, int dim) {
        return receiver.take(sender, dim);
    }

    public static final class Handler implements IMessageHandler<Chunk, IMessage> {

        @Override
        public IMessage onMessage(Chunk chunk, MessageContext ctx) {
            receiver.accept(ctx.netHandler, chunk);
            return null;
        }
    }
}

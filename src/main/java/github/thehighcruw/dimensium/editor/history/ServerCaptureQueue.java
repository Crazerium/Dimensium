/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import github.thehighcruw.dimensium.network.PacketCaptureResponse;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.PerfTrace;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

/**
 * Reads a bounding-box region of the world across multiple server ticks and
 * sends the result back to the requesting client as a PacketCaptureResponse.
 * Prevents a single-tick freeze when capturing large selections.
 */
public class ServerCaptureQueue {

    public static final ServerCaptureQueue INSTANCE = new ServerCaptureQueue();

    private static final int READS_PER_TICK = 1000;

    private static final Queue<CaptureJob> queue = new LinkedList<>();

    private static final class CaptureJob {

        final EntityPlayerMP player;
        final int txId;
        final World world;
        final Vec3DInt origin;
        final Vec3DInt dims;
        final List<int[]> results = new ArrayList<>();
        int cursor = 0;
        int chunk;
        boolean failed;

        boolean ensureChunks() {
            if (txId >= 0) return true;
            var server = (net.minecraft.world.WorldServer) world;
            var provider = server.theChunkProviderServer;
            int x0 = origin.x() >> 4, z0 = origin.z() >> 4;
            int w = ((origin.x() + dims.x() - 1) >> 4) - x0 + 1;
            int h = ((origin.z() + dims.z() - 1) >> 4) - z0 + 1;
            while (chunk < w * h) {
                int x = x0 + chunk % w, z = z0 + chunk / w;
                chunk++;
                if (provider.chunkExists(x, z)) continue;
                if (!(provider.currentChunkLoader instanceof net.minecraft.world.chunk.storage.AnvilChunkLoader loader)
                        || !loader.chunkExists(world, x, z)) {
                    failed = true;
                    return true;
                }
                provider.loadChunk(x, z);
                return false;
            }
            return true;
        }

        boolean valid() {
            return !player.isDead
                    && player.worldObj == world
                    && player.capabilities.isCreativeMode
                    && player.playerNetServerHandler.netManager.isChannelOpen();
        }

        void reject() {
            PacketCaptureResponse.sendChunked(player, txId, origin, Vec3DInt.ZERO, java.util.Collections.emptyList());
        }

        CaptureJob(EntityPlayerMP player, int txId, World world, Vec3DInt min, Vec3DInt max) {
            this.player = player;
            this.txId = txId;
            this.world = world;
            this.origin = min;
            this.dims = max.minus(min).plus(1);
        }

        int total() {
            return dims.product();
        }

        Vec3DInt posAt(int idx) {
            return origin.plus(Vec3DInt.fromIndex(idx, dims));
        }
    }

    public static void enqueue(EntityPlayerMP player, int txId, Vec3DInt min, Vec3DInt max) {
        if (txId < 0) queue.removeIf(job -> job.txId < 0 && job.player == player);
        queue.add(new CaptureJob(player, txId, player.worldObj, min, max));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CaptureJob job = queue.peek();
        if (job == null) return;
        if (!job.valid()) {
            queue.poll();
            return;
        }
        if (!job.ensureChunks()) {
            queue.add(queue.remove());
            return;
        }
        if (job.failed) {
            queue.remove();
            job.reject();
            return;
        }

        PerfTrace.begin("[SERVER] captureRead cursor=" + job.cursor + "/" + job.total());
        int read = 0;
        PerfTrace.push("worldReads");
        while (job.cursor < job.total() && read < (job.txId < 0 ? 8192 : READS_PER_TICK)) {
            Vec3DInt pos = job.posAt(job.cursor++);
            if (job.txId < 0 && !job.world.blockExists(pos.x(), pos.y(), pos.z())) {
                job.failed = true;
                break;
            }
            Block blk = WorldUtils.getBlock(job.world, pos);
            if (blk != null && blk != Blocks.air) {
                int meta = WorldUtils.getBlockMetadata(job.world, pos);
                job.results.add(pos.toBlockOp(Block.getIdFromBlock(blk), meta));
            }
            read++;
        }
        PerfTrace.pop();

        if (job.failed) {
            queue.remove();
            job.reject();
        } else if (job.cursor >= job.total()) {
            queue.poll();
            PerfTrace.push("sendCaptureResponse results=" + job.results.size());
            PacketCaptureResponse.sendChunked(job.player, job.txId, job.origin, job.dims, job.results);
            PerfTrace.pop();
        }
        PerfTrace.end(10);
    }
}

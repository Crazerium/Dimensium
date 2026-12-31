/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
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
        Vec3DInt failure;
        final PacketCaptureRequest request;
        int captured;
        boolean borrowed;
        boolean generatorReported;

        void reportGenerator(Block block, Vec3DInt pos) {
            if (generatorReported
                    || !"gregtech.common.blocks.BlockMachines"
                            .equals(block.getClass().getName())
                    || !world.blockExists(pos.x(), pos.y(), pos.z())) return;
            String key = DebugGenerator.rejectedKey(world, pos, block);
            if (key == null) return;
            generatorReported = true;
            boolean trusted = github.thehighcruw.dimensium.DimensiumConfig.trustedTileNbt
                    && player.capabilities.isCreativeMode
                    && player.canCommandSenderUseCommand(2, "dimensium");
            String reason = DebugGenerator.reason(
                    captured >= request.remaining, request.trusted, trusted, DebugGenerator.enabled(key));
            player.addChatMessage(
                    new net.minecraft.util.ChatComponentTranslation("dimensium.capture.generator." + reason, key));
        }

        void release() {
            if (!borrowed) return;
            borrowed = false;
            TerrainQueue.releaseChunk((net.minecraft.world.WorldServer) world, origin.x() >> 4, origin.z() >> 4);
        }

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
                borrowed = request.cells != null;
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
            PacketCaptureResponse.sendChunked(
                    player,
                    txId,
                    failure == null ? origin : failure,
                    failure == null ? Vec3DInt.ZERO : PacketCaptureResponse.FAILED_CELL,
                    java.util.Collections.emptyList());
        }

        CaptureJob(EntityPlayerMP player, PacketCaptureRequest request) {
            this.request = request;
            var min = request.min;
            var max = request.max;
            this.player = player;
            this.txId = request.txId;
            this.world = player.worldObj;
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

    public static void enqueue(EntityPlayerMP player, PacketCaptureRequest request) {
        if (request.txId < 0)
            queue.removeIf(job -> {
                if (job.txId >= 0 || job.player != player) return false;
                job.release();
                return true;
            });
        queue.add(new CaptureJob(player, request));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CaptureJob job = queue.peek();
        if (job == null) return;
        if (!job.valid()) {
            job.release();
            queue.poll();
            return;
        }
        if (!job.ensureChunks()) {
            queue.add(queue.remove());
            return;
        }
        if (job.failed) {
            queue.remove();
            job.release();
            job.reject();
            return;
        }

        PerfTrace.begin("[SERVER] captureRead cursor=" + job.cursor + "/" + job.total());
        int read = 0;
        PerfTrace.push("worldReads");
        while (job.cursor < job.total() && read < (job.txId < 0 ? 8192 : READS_PER_TICK)) {
            if (job.request.cells != null) {
                int selected = job.request.cells.nextSetBit(job.cursor);
                if (selected < 0) {
                    job.cursor = job.total();
                    break;
                }
                job.cursor = selected;
            }
            Vec3DInt pos = job.posAt(job.cursor++);
            if (job.txId < 0 && !job.world.blockExists(pos.x(), pos.y(), pos.z())) {
                job.failure = pos;
                job.failed = true;
                break;
            }
            Block blk = WorldUtils.getBlock(job.world, pos);
            if (job.request.sampling()) {
                if (blk == null) {
                    job.failure = pos;
                    job.failed = true;
                    break;
                }
                int flags = job.world.isAirBlock(pos.x(), pos.y(), pos.z()) ? PacketCaptureRequest.AIR : 0;
                if (blk instanceof net.minecraft.block.BlockLiquid) flags |= PacketCaptureRequest.LIQUID;
                if (job.world.canBlockSeeTheSky(pos.x(), pos.y(), pos.z())) flags |= PacketCaptureRequest.SKY;
                job.results.add(new int[] {
                    pos.x(),
                    pos.y(),
                    pos.z(),
                    Block.getIdFromBlock(blk),
                    WorldUtils.getBlockMetadata(job.world, pos),
                    flags
                });
            } else if (blk != null && blk != Blocks.air) {
                int meta = WorldUtils.getBlockMetadata(job.world, pos);
                int id = Block.getIdFromBlock(blk);
                if (job.request.partial && TileMaterial.auxiliaryLight(Block.blockRegistry.getNameForObject(blk))) {
                    job.results.add(new int[] {pos.x(), pos.y(), pos.z(), id, meta, -1});
                } else if (job.request.cells != null && blk.hasTileEntity(meta)) {
                    int handle = job.request.first + job.captured;
                    if (job.captured >= job.request.remaining
                            || !TileSnapshots.forPlayer(job.player)
                                    .captureRequested(
                                            job.world, handle, pos.x(), pos.y(), pos.z(), job.request.trusted)) {
                        job.reportGenerator(blk, pos);
                        if (job.request.partial) {
                            // A skipped cell does not consume an archive index.
                            job.results.add(new int[] {pos.x(), pos.y(), pos.z(), id, meta, -1});
                            read += 128;
                            continue;
                        }
                        job.failure = pos;
                        job.failed = true;
                        break;
                    }
                    job.results.add(new int[] {pos.x(), pos.y(), pos.z(), id, meta, handle});
                    job.captured++;
                    read += 127;
                } else job.results.add(pos.toBlockOp(id, meta));
            }
            read++;
        }
        PerfTrace.pop();

        if (job.failed) {
            queue.remove();
            job.release();
            job.reject();
        } else if (job.cursor >= job.total()) {
            queue.poll();
            job.release();
            PerfTrace.push("sendCaptureResponse results=" + job.results.size());
            PacketCaptureResponse.sendChunked(job.player, job.txId, job.origin, job.dims, job.results);
            PerfTrace.pop();
        }
        PerfTrace.end(10);
    }
}

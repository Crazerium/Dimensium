/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.opengl.GL11;

/** Client-only timeline and route preview. No server command or block edit is sent. */
@SideOnly(Side.CLIENT)
public final class ReelStudio extends CommandBase {

    private final List<double[]> points = new ArrayList<>();
    private final RenderBlocks renderer = new RenderBlocks();
    private net.minecraft.client.gui.GuiScreen pending;
    private ReelRoute route = new ReelRoute();
    private World bound;
    private final List<ReelStudio> shared = new ArrayList<>();
    private final DistantRoutes distant = new DistantRoutes();
    private ReelCurve curve;
    private ReelFiles[] instances;
    private int period;
    private long start;
    private final java.util.Map<Reel.Frame, int[]> models = new java.util.LinkedHashMap<>(16, .75f, true);

    static void register() {
        var editor = new ReelStudio();
        ClientCommandHandler.instance.registerCommand(editor);
        FMLCommonHandler.instance().bus().register(editor);
        MinecraftForge.EVENT_BUS.register(editor);
    }

    @Override
    public String getCommandName() {
        return "reel";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/reel edit <local name> | point | back | path <name[,name]> <ticks> [copies] [seed] | route [name] | run <name> [startTick] | stop | clear";
    }

    private static ReelFiles load(Path root, String name) throws IOException {
        if (!name.matches("[a-zA-Z0-9_-]{1,48}")) throw new IOException("Invalid recording name");
        return ReelFiles.read(root.resolve(name + ".json"));
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        var mc = Minecraft.getMinecraft();
        Path dir = mc.mcDataDir.toPath().resolve("blockreels");
        if (args.length == 0) throw new CommandException(getCommandUsage(sender));
        if (bound != mc.theWorld) reset(mc.theWorld);
        try {
            switch (args[0]) {
                case "edit" -> pending = new ReelTimeline(dir, args[1], load(dir, args[1]).reel);
                case "point" -> {
                    if (points.size() >= 128) throw new IOException("Path is full");
                    var p = mc.thePlayer;
                    points.add(new double[] {p.posX, p.boundingBox.minY, p.posZ});
                }
                case "back" -> {
                    if (!points.isEmpty()) points.remove(points.size() - 1);
                }
                case "path" -> {
                    var next = new ReelRoute();
                    next.points.addAll(points);
                    next.recordings = args[1];
                    next.ticks = Integer.parseInt(args[2]);
                    next.copies = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                    next.seed = args.length > 4 ? Long.parseLong(args[4]) : 0;
                    play(dir, next, bound.getTotalWorldTime());
                }
                case "route" -> {
                    if (args.length > 1) use(ReelRoute.load(dir, args[1]));
                    pending = new ReelRouteScreen(this, dir, route, args.length > 1 ? args[1] : "");
                }
                case "run" ->
                    play(
                            dir,
                            ReelRoute.load(dir, args[1]),
                            args.length > 2 ? Long.parseLong(args[2]) : bound.getTotalWorldTime());
                case "stop" -> stop();
                case "clear" -> reset(mc.theWorld);
                default -> throw new IOException(getCommandUsage(sender));
            }
            sender.addChatMessage(new ChatComponentText("Block Reel   " + points.size() + " points"));
        } catch (IOException | RuntimeException e) {
            throw new CommandException("Block Reel: %s", String.valueOf(e.getMessage()));
        }
    }

    private void use(ReelRoute data) {
        if (data.points != points) {
            points.clear();
            points.addAll(data.points);
            data.points = points;
        }
        route = data;
    }

    void play(Path dir, ReelRoute data, long startTick) throws IOException {
        if (startTick < 0) throw new IOException("Start tick must be non-negative");
        data.validate();
        var recordings = new ArrayList<ReelFiles>();
        for (String name : data.recordings.split(",")) recordings.add(load(dir, name));
        use(data);
        launch(data, startTick, recordings);
    }

    private void launch(ReelRoute data, long startTick, List<ReelFiles> recordings) {
        var next = new ReelCurve(data.points);
        Random rng = new Random(data.seed);
        stop();
        instances = new ReelFiles[data.copies];
        for (int i = 0; i < instances.length; i++) instances[i] = recordings.get(rng.nextInt(recordings.size()));
        curve = next;
        period = data.ticks;
        start = startTick;
    }

    void stop() {
        distant.clear();
        curve = null;
        instances = null;
        for (int[] ids : models.values()) GL11.glDeleteLists(ids[0], ids.length);
        models.clear();
    }

    private void reset(World world) {
        shared.forEach(ReelStudio::stop);
        shared.clear();
        bound = world;
        stop();
        points.clear();
        route = new ReelRoute();
        route.points = points;
        pending = null;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getMinecraft();
        if (mc.theWorld != bound) reset(mc.theWorld);
        if (bound != null) {
            var bytes = ReelSync.take(mc.getNetHandler(), bound.provider.dimensionId);
            if (bytes != null) receive(bytes);
        }
        if (pending != null) {
            mc.displayGuiScreen(pending);
            pending = null;
        }
    }

    @SubscribeEvent
    public void openLibrary(cpw.mods.fml.common.gameevent.InputEvent.KeyInputEvent event) {
        if (cpw.mods.fml.common.Loader.isModLoaded("dimensium")
                || !org.lwjgl.input.Keyboard.getEventKeyState()
                || org.lwjgl.input.Keyboard.isRepeatEvent()
                || org.lwjgl.input.Keyboard.getEventKey() != org.lwjgl.input.Keyboard.KEY_RSHIFT) return;
        var mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null
                || mc.theWorld == null
                || mc.thePlayer == null
                || !mc.thePlayer.capabilities.isCreativeMode) return;
        if (bound != mc.theWorld) reset(mc.theWorld);
        var hit = mc.objectMouseOver;
        boolean block = hit != null && hit.typeOfHit == net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK;
        pending = new ReelLibrary(
                mc.mcDataDir.toPath().resolve("blockreels"),
                block ? hit.blockX : net.minecraft.util.MathHelper.floor_double(mc.thePlayer.posX),
                block ? hit.blockY : net.minecraft.util.MathHelper.floor_double(mc.thePlayer.posY),
                block ? hit.blockZ : net.minecraft.util.MathHelper.floor_double(mc.thePlayer.posZ));
    }

    private void receive(byte[] bytes) {
        shared.forEach(ReelStudio::stop);
        shared.clear();
        if (bytes.length == 0) return;
        try {
            for (var data : ReelBundle.unpack(bytes)) {
                try {
                    var recordings = new ArrayList<ReelFiles>();
                    for (var model : data.models) recordings.add(new ReelFiles(model));
                    var instance = new ReelStudio();
                    instance.bound = bound;
                    instance.launch(data.route, data.start, recordings);
                    shared.add(instance);
                } catch (IOException | RuntimeException invalid) {
                    org.apache.logging.log4j.LogManager.getLogger("Block Reel")
                            .warn("Skipping unsupported route", invalid);
                }
            }
        } catch (IOException | RuntimeException error) {
            org.apache.logging.log4j.LogManager.getLogger("Block Reel").warn("Invalid server route", error);
        }
    }

    void draw(ReelFiles file, Reel.Frame frame, double time, ReelSession session, ReelMotion motion) {
        var a = file.reel;
        int[] lists = models.get(frame);
        if (lists == null) {
            if (models.size() >= 24) {
                var oldest = models.remove(models.keySet().iterator().next());
                GL11.glDeleteLists(oldest[0], oldest.length);
            }
            lists = new int[a.tracks().size() + 1];
            int first = GL11.glGenLists(lists.length);
            if (first == 0) return;
            int[] owners = ReelPart.owners(a);
            try {
                for (int part = 0; part < lists.length; part++) {
                    lists[part] = first + part;
                    GL11.glNewList(lists[part], GL11.GL_COMPILE);
                    try {
                        for (int i = 0; i < frame.cells.length; i++) {
                            int block = frame.cells[i];
                            if (block == 0 || owners[i] != part) continue;
                            GL11.glPushMatrix();
                            try {
                                GL11.glTranslated(
                                        (i % a.w + .5) - a.w * .5,
                                        i / (a.w * a.d) + .5,
                                        (i / a.w % a.d + .5) - a.d * .5);
                                if (ReelLamp.supported(file.blocks[block]))
                                    renderer.renderBlockAsItem(
                                            net.minecraft.init.Blocks.stained_glass, file.metadata[block] & 15, 1);
                                else renderer.renderBlockAsItem(file.blocks[block], file.metadata[block], 1);
                            } finally {
                                GL11.glPopMatrix();
                            }
                        }
                    } finally {
                        GL11.glEndList();
                    }
                }
                models.put(frame, lists);
            } catch (RuntimeException | Error failure) {
                GL11.glDeleteLists(first, lists.length);
                throw failure;
            }
        }
        GL11.glCallList(lists[0]);
        for (int i = 1; i < lists.length; i++) {
            var part = a.tracks().get(i - 1);
            var p = part.centre(a);
            GL11.glPushMatrix();
            try {
                var transform = motion == null ? part.sample(time, a.duration()) : motion.value(session, i);
                ReelMotion.applyAround(transform, p[0] - a.w * .5, p[1], p[2] - a.d * .5);
                GL11.glCallList(lists[i]);
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        var mc = Minecraft.getMinecraft();
        for (var instance : shared) instance.render(event);
        if (curve == null || bound == null || bound != mc.theWorld) return;
        double elapsed = bound.getTotalWorldTime() - start + event.partialTicks;
        if (elapsed < 0) {
            distant.clear();
            return;
        }
        distant.update(bound);
        double view = mc.gameSettings.renderDistanceChunks * 16.0 + 32;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1, 1, 1, 1);
            for (int i = 0; i < instances.length; i++) {
                double t = elapsed / period + (double) i / instances.length;
                var p = curve.at(t);
                double x = p[0] - RenderManager.renderPosX,
                        y = p[1] - RenderManager.renderPosY,
                        z = p[2] - RenderManager.renderPosZ;
                var file = instances[i];
                var d = curve.at(t + .0001);
                double distanceSq = x * x + y * y + z * z;
                if (distanceSq > view * view) {
                    distant.show(i, distanceSq, file, (long) elapsed, p, d);
                    continue;
                }
                distant.hide(i);
                GL11.glPushMatrix();
                try {
                    GL11.glTranslated(x, y, z);
                    GL11.glRotated(Math.toDegrees(Math.atan2(d[0] - p[0], d[2] - p[2])), 0, 1, 0);
                    GL11.glRotated(
                            -Math.toDegrees(Math.atan2(d[1] - p[1], Math.hypot(d[0] - p[0], d[2] - p[2]))), 1, 0, 0);
                    var pose = ReelPose.sample(file.reel, elapsed);
                    if (pose != null) {
                        GL11.glTranslated(0, file.reel.h * .5, 0);
                        ReelMotion.apply(pose);
                        GL11.glTranslated(0, -file.reel.h * .5, 0);
                    }
                    draw(file, file.reel.frames.get(file.reel.frame((long) elapsed, false)), elapsed, null, null);
                } finally {
                    GL11.glPopMatrix();
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }
}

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
    private ReelTimeline pending;
    private World bound;
    private ReelCurve curve;
    private ReelFiles[] instances;
    private int period;
    private long start;
    private final java.util.Map<Reel.Frame, Integer> models = new java.util.LinkedHashMap<>(16, .75f, true);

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
        return "/reel edit <local name> | point | back | path <name[,name]> <ticks> [copies] [seed] | stop | clear";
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
                    String[] names = args[1].split(",");
                    int duration = Integer.parseInt(args[2]), n = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                    if (names.length == 0
                            || names.length > 8
                            || duration < 2
                            || duration > Reel.MAX_TICKS
                            || n < 1
                            || n > 32) throw new IOException("Use 1-8 files, 2-1728000 ticks and 1-32 copies");
                    var next = new ReelCurve(points);
                    var recordings = new ArrayList<ReelFiles>();
                    for (String name : names) recordings.add(load(dir, name));
                    Random rng = new Random(args.length > 4 ? Long.parseLong(args[4]) : 0);
                    stop();
                    instances = new ReelFiles[n];
                    for (int i = 0; i < n; i++) instances[i] = recordings.get(rng.nextInt(names.length));
                    curve = next;
                    period = duration;
                    start = bound.getTotalWorldTime();
                }
                case "stop" -> stop();
                case "clear" -> reset(mc.theWorld);
                default -> throw new IOException(getCommandUsage(sender));
            }
            sender.addChatMessage(new ChatComponentText("Block Reel   " + points.size() + " points"));
        } catch (IOException | RuntimeException e) {
            throw new CommandException("Block Reel: %s", String.valueOf(e.getMessage()));
        }
    }

    private void stop() {
        curve = null;
        instances = null;
        for (int id : models.values()) GL11.glDeleteLists(id, 1);
        models.clear();
    }

    private void reset(World world) {
        bound = world;
        stop();
        points.clear();
        pending = null;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getMinecraft();
        if (mc.theWorld != bound) reset(mc.theWorld);
        if (pending != null) {
            mc.displayGuiScreen(pending);
            pending = null;
        }
    }

    private void draw(ReelFiles file, Reel.Frame frame) {
        Integer id = models.get(frame);
        if (id == null) {
            if (models.size() >= 24) {
                var oldest = models.keySet().iterator().next();
                GL11.glDeleteLists(models.remove(oldest), 1);
            }
            id = GL11.glGenLists(1);
            if (id == 0) return;
            GL11.glNewList(id, GL11.GL_COMPILE);
            try {
                var a = file.reel;
                for (int i = 0; i < frame.cells.length; i++) {
                    int block = frame.cells[i];
                    if (block == 0) continue;
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslated(
                                (i % a.w + .5) - a.w * .5, i / (a.w * a.d) + .5, (i / a.w % a.d + .5) - a.d * .5);
                        renderer.renderBlockAsItem(file.blocks[block], file.metadata[block], 1);
                    } finally {
                        GL11.glPopMatrix();
                    }
                }
            } finally {
                GL11.glEndList();
            }
            models.put(frame, id);
        }
        GL11.glCallList(id);
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        var mc = Minecraft.getMinecraft();
        if (curve == null || bound == null || bound != mc.theWorld) return;
        double elapsed = bound.getTotalWorldTime() - start + event.partialTicks;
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
                if (x * x + y * y + z * z > view * view) continue;
                var d = curve.at(t + .0001);
                var file = instances[i];
                GL11.glPushMatrix();
                try {
                    GL11.glTranslated(x, y, z);
                    GL11.glRotated(Math.toDegrees(Math.atan2(d[0] - p[0], d[2] - p[2])), 0, 1, 0);
                    GL11.glRotated(
                            -Math.toDegrees(Math.atan2(d[1] - p[1], Math.hypot(d[0] - p[0], d[2] - p[2]))), 1, 0, 0);
                    draw(file, file.reel.frames.get(file.reel.frame((long) elapsed, false)));
                } finally {
                    GL11.glPopMatrix();
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }
}

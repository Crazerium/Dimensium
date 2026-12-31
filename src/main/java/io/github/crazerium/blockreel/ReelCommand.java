/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;

public final class ReelCommand extends CommandBase {

    @Override
    public String getCommandName() {
        return "blockreel";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/blockreel capture <name> <x y z> <width height depth> <ticks> | play <name> <id> <x y z> [offset] [reverse] [pulse] [dx dy dz] | route <name> | unroute [name] | list | stop/remove <id> | timeline <new> <source> <frame:ticks> ...";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) throw new WrongUsageException(getCommandUsage(sender));
        World world = sender.getEntityWorld();
        ReelWorld state = ReelWorld.load(world);
        try {
            switch (args[0]) {
                case "route":
                case "unroute":
                    boolean add = args[0].equals("route");
                    if (args.length > 2 || add && args.length != 2)
                        throw new WrongUsageException(getCommandUsage(sender));
                    var routes = new java.util.LinkedHashMap<>(state.routes);
                    if (add) routes.put(args[1], world.getTotalWorldTime());
                    else if (args.length == 1) routes.clear();
                    else if (routes.remove(args[1]) == null) throw new IOException("Unknown shared route");
                    state.bundle = ReelSync.pack(routes, !add);
                    state.routes.clear();
                    state.routes.putAll(routes);
                    break;
                case "list":
                    for (String name : state.routes.keySet()) say(sender, "Shared route: " + name);
                    for (var item : state.active.entrySet()) {
                        var p = item.getValue();
                        say(
                                sender,
                                item.getKey() + " "
                                        + p.name
                                        + " @ "
                                        + p.x
                                        + " "
                                        + p.y
                                        + " "
                                        + p.z
                                        + (p.stopped ? " (stopped)" : ""));
                    }
                    say(sender, "Instances: " + state.active.size());
                    return;
                case "capture":
                    if (args.length != 9) throw new WrongUsageException(getCommandUsage(sender));
                    ReelFiles.capture(
                            world,
                            args[1],
                            number(args, 2),
                            number(args, 3),
                            number(args, 4),
                            number(args, 5),
                            number(args, 6),
                            number(args, 7),
                            number(args, 8));
                    say(
                            sender,
                            "Saved frame " + ReelFiles.get(args[1]).reel.frames.size());
                    return;
                case "timeline":
                    timeline(args);
                    break;
                case "play":
                    start(world, state, args);
                    break;
                case "stop":
                case "remove":
                    if (args.length != 2 || !state.active.containsKey(args[1]))
                        throw new IOException("Unknown instance");
                    if (args[0].equals("remove")) state.active.get(args[1]).apply(world, -1);
                    state.active.remove(args[1]);
                    break;
                default:
                    throw new WrongUsageException(getCommandUsage(sender));
            }
            state.markDirty();
            say(sender, "Block Reel OK");
        } catch (IOException
                | IllegalArgumentException
                | IndexOutOfBoundsException
                | com.google.gson.JsonParseException error) {
            throw new CommandException("Block Reel: %s", String.valueOf(error.getMessage()));
        }
    }

    private static void timeline(String[] args) throws IOException {
        if (args.length < 4 || args[1].equals(args[2]))
            throw new IOException("Specify a new name, source and frame:duration entries");
        var data = ReelFiles.copy(args[2]);
        var frames = new java.util.ArrayList<>(data.frames);
        data.frames.clear();
        for (int i = 3; i < args.length; i++) {
            String[] part = args[i].split(":");
            var frame = frames.get(number(part, 0) - 1);
            data.frames.add(new Reel.Frame(number(part, 1), frame.cells, frame.blend, frame.pose));
        }
        ReelFiles.create(args[1], data);
    }

    private static int number(String[] args, int i) {
        return Integer.parseInt(args[i]);
    }

    private static void say(ICommandSender to, String text) {
        to.addChatMessage(new ChatComponentText(text));
    }

    private static void start(World world, ReelWorld state, String[] args) throws IOException {
        if (args.length < 6
                || (args.length > 9 && args.length != 12)
                || !args[2].matches("[a-zA-Z0-9_-]{1,48}")
                || state.active.containsKey(args[2])
                || state.active.size() >= 16)
            throw new IOException("Use a new instance id and 3 coordinates. Maximum 16 per world");
        long offset = 0;
        if (args.length > 6) {
            String[] range = args[6].split(":");
            offset = number(range, 0);
            if (range.length == 2)
                offset = java.util.concurrent.ThreadLocalRandom.current().nextLong(offset, (long) number(range, 1) + 1);
        }
        var play = new Playback(
                args[1],
                number(args, 3),
                number(args, 4),
                number(args, 5),
                world.getTotalWorldTime() - offset,
                args.length >= 8 && Boolean.parseBoolean(args[7]),
                args.length >= 9 && Boolean.parseBoolean(args[8]));
        if (args.length == 12) play.trigger(number(args, 9), number(args, 10), number(args, 11));
        for (var active : state.active.values()) if (active.overlaps(play)) throw new IOException("Animations overlap");
        play.apply(world, ReelFiles.get(args[1]).reel.frame(play.pulse ? 0 : offset, play.reverse));
        state.active.put(args[2], play);
    }
}

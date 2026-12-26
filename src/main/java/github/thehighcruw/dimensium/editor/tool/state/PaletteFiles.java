/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.editor.history.TileArchive;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

/** Each palette can be opened in an NBT editor or removed independently. */
final class PaletteFiles {

    private PaletteFiles() {}

    static boolean exists(Path dir) {
        return Files.isRegularFile(dir.resolve("order.txt"));
    }

    private static Path file(Path dir, String id) throws IOException {
        if (!id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) throw new IOException("Invalid palette id");
        return dir.resolve(id + ".dat");
    }

    static void save(Path dir, List<NBTTagCompound> palettes) throws IOException {
        Files.createDirectories(dir);
        var order = new ArrayList<String>();
        for (var tag : palettes) {
            String id = tag.getString("id");
            Path target = file(dir, id);
            Path temp = Files.createTempFile(dir, "save-", ".tmp");
            try {
                try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(temp)))) {
                    CompressedStreamTools.write(tag, out);
                    // Leave room for tag accounting on load. Never replace a readable palette with an oversized file.
                    if (out.size() > TileArchive.READ_BUDGET / 2) throw new IOException("Palette exceeds 96 MiB");
                }
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                order.add(id);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        Path list = Files.createTempFile(dir, "order-", ".tmp");
        try {
            Files.write(list, order, StandardCharsets.UTF_8);
            Files.move(list, dir.resolve("order.txt"), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(list);
        }
    }

    static List<NBTTagCompound> load(Path dir) throws IOException {
        var output = new ArrayList<NBTTagCompound>();
        var ids = new java.util.LinkedHashSet<>(Files.readAllLines(dir.resolve("order.txt"), StandardCharsets.UTF_8));
        for (String id : ids) {
            try {
                var path = file(dir, id);
                if (!Files.isRegularFile(path) || Files.isSymbolicLink(path)) continue;
                try (var in = new DataInputStream(new GZIPInputStream(Files.newInputStream(path)))) {
                    var tag = CompressedStreamTools.func_152456_a(in, new NBTSizeTracker(TileArchive.READ_BUDGET));
                    if (!tag.hasKey("name", 8) || !tag.hasKey("blocks", 9))
                        throw new IOException("Invalid palette structure");
                    tag.setString("id", id);
                    output.add(tag);
                }
            } catch (RuntimeException | IOException e) {
                org.apache.logging.log4j.LogManager.getLogger("Dimensium/Palettes")
                        .warn("Skipped damaged palette {}", id, e);
            }
        }
        return output;
    }
}

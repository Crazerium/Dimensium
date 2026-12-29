/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import com.google.common.io.ByteStreams;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/**
 * Serialises the two DMBP sections in both standalone and PNG files.
 *
 * [4 bytes magic 0x444D4250]
 * [4 bytes: header section byte length]
 * [N bytes: uncompressed NBT — name, version, tags, clipW/H/D]
 * [remaining: gzip-compressed NBT — palette (string list) + offsets int[x,y,z,paletteIdx,meta]]
 *
 * v1 files (numeric block IDs, no palette) are migrated to registry names on read using the
 * current session's block registry. v3 includes a signed tile archive and references.
 * New previews contain DMBP in a private PNG chunk. Legacy thumbnails remain separate.
 */
public class BlueprintIO {

    private static final int MAGIC = 0x444D4250; // "DMBP"
    private static final int FORMAT_VERSION = 3;

    public static File getBlueprintsDir() {
        File dir = new File(Minecraft.getMinecraft().mcDataDir, "dimensium/blueprints");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new RuntimeException("Failed to create blueprints directory: " + dir);
        }
        return dir;
    }

    public static String availableName(File dir, String requested) {
        String candidate = requested;
        for (int suffix = 1; ; suffix++) {
            var legacy = blueprintFile(dir, candidate, false);
            if (!legacy.exists()
                    && !blueprintFile(dir, candidate, true).exists()
                    && !sidecarFor(legacy).exists()) return candidate;
            candidate = requested + "-" + suffix;
        }
    }

    public static void save(Blueprint bp, File dir) throws IOException {
        String name = bp.name().isEmpty() ? "blueprint" : bp.name();
        boolean embedded = BlueprintPng.usable(bp.thumbnailPng());
        File file = blueprintFile(dir, name, embedded);
        Path thumbnail = sidecarFor(blueprintFile(dir, name, false)).toPath();
        File other = blueprintFile(dir, name, !embedded);
        if (other.exists()) throw new FileAlreadyExistsException(other.toString());
        if (Files.exists(thumbnail)) throw new FileAlreadyExistsException(thumbnail.toString());

        // Publish only a complete file. Neither a duplicate name nor a sanitization collision
        // may replace an existing blueprint or its thumbnail.
        Path temp = Files.createTempFile(dir.toPath(), "blueprint-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                write(bp, out);
            }
            if (embedded) BlueprintPng.wrap(temp, bp.thumbnailPng());
            Files.move(temp, file.toPath());
        } finally {
            Files.deleteIfExists(temp);
        }
        if (!embedded && bp.thumbnailPng() != null) {
            Files.write(thumbnail, bp.thumbnailPng(), StandardOpenOption.CREATE_NEW);
        }
    }

    /** Writes the blueprint itself, without the optional thumbnail. */
    public static void write(Blueprint bp, OutputStream stream) throws IOException {
        NBTTagCompound headerTag = new NBTTagCompound();
        headerTag.setString("name", bp.name());
        int tiles = bp.tileCount();
        headerTag.setInteger("version", tiles == 0 ? 2 : FORMAT_VERSION);
        writeTags(headerTag, bp.tags());
        headerTag.setInteger("clipW", bp.clipDim().x());
        headerTag.setInteger("clipH", bp.clipDim().y());
        headerTag.setInteger("clipD", bp.clipDim().z());

        // Build palette: unique registry names in encounter order.
        List<String> palette = new ArrayList<>();
        Map<String, Integer> paletteIndex = new HashMap<>();
        for (ClipboardBlock o : bp.offsets()) {
            if (!paletteIndex.containsKey(o.registryName())) {
                paletteIndex.put(o.registryName(), palette.size());
                palette.add(o.registryName());
            }
        }
        NBTTagList paletteTag = new NBTTagList();
        for (String name : palette) paletteTag.appendTag(new NBTTagString(name));

        NBTTagCompound bodyTag = new NBTTagCompound();
        bodyTag.setTag("palette", paletteTag);
        int n = bp.offsets().size();
        int[] flat = new int[n * 5];
        int[] refs = new int[tiles];
        if (tiles > 0) {
            if (tiles > TileArchive.MAX_TILES
                    || bp.tileArchive() == null
                    || bp.tileArchive().length == 0
                    || bp.tileArchive().length > TileArchive.MAX_BYTES)
                throw new IOException("Missing or invalid server tile archive");
            bodyTag.setByteArray("archive", bp.tileArchive());
        }
        for (int i = 0; i < n; i++) {
            ClipboardBlock o = bp.offsets().get(i);
            if (o.snapshot() != 0) {
                int index = o.snapshot() - 1;
                if (index < 0 || index >= tiles || refs[index] != 0) throw new IOException("Invalid tile reference");
                refs[index] = i + 1;
            }
            flat[i * 5] = o.offset().x();
            flat[i * 5 + 1] = o.offset().y();
            flat[i * 5 + 2] = o.offset().z();
            flat[i * 5 + 3] = paletteIndex.get(o.registryName());
            flat[i * 5 + 4] = o.meta();
        }
        bodyTag.setIntArray("offsets", flat);
        if (tiles > 0) bodyTag.setIntArray("tileRefs", refs);

        DataOutputStream out = new DataOutputStream(stream);
        writeHeader(headerTag, out);
        CompressedStreamTools.writeCompressed(bodyTag, out);
    }

    private static void writeHeader(NBTTagCompound headerTag, DataOutputStream out) throws IOException {
        ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
        CompressedStreamTools.write(headerTag, new DataOutputStream(headerBuf));
        byte[] headerBytes = headerBuf.toByteArray();

        out.writeInt(MAGIC);
        out.writeInt(headerBytes.length);
        out.write(headerBytes);
    }

    private static void writeTags(NBTTagCompound header, List<String> tags) {
        NBTTagList list = new NBTTagList();
        for (String tag : tags) list.appendTag(new NBTTagString(tag));
        header.setTag("tags", list);
    }

    /** Edit metadata without decoding blocks or changing the filename or thumbnail. */
    public static File organize(File file, File root, String folder, List<String> tags) throws IOException {
        Path base = root.toPath().toRealPath();
        if (!file.toPath().toRealPath().startsWith(base)) throw new IOException("Outside blueprint library");
        Path dir = base;
        if (!folder.trim().isEmpty())
            for (String part : folder.trim().replace('\\', '/').split("/", -1)) {
                if (part.trim().isEmpty()
                        || part.endsWith(".")
                        || !part.equals(part.trim())
                        || part.indexOf(':') >= 0
                        || part.indexOf(0) >= 0) throw new IOException("Invalid folder name");
                dir = dir.resolve(part);
                if (Files.isSymbolicLink(dir)) throw new IOException("Invalid folder");
                Files.createDirectories(dir);
                if (!dir.toRealPath().startsWith(base)) throw new IOException("Outside blueprint library");
            }
        File target = dir.resolve(file.getName()).toFile();
        String relative = base.relativize(dir).toString().replace(File.separatorChar, '/');
        updateHeader(file, target, header -> {
            writeTags(header, tags);
            if (relative.isEmpty()) header.removeTag("folder");
            else header.setString("folder", relative);
        });
        return target;
    }

    public static void updateTags(File source, List<String> tags) throws IOException {
        updateHeader(source, source.getAbsoluteFile(), header -> writeTags(header, tags));
    }

    /** Change only the name in the header. Preserve legacy formats, unknown tags and the compressed body verbatim. */
    public static File rename(File source, String newName) throws IOException {
        String name = newName.trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Blueprint name is empty");
        File dir = source.getAbsoluteFile().getParentFile();
        File target = blueprintFile(dir, name, BlueprintPng.embedded(source));
        updateHeader(source, target, header -> header.setString("name", name));
        return target;
    }

    private static void updateHeader(File source, File target, Consumer<NBTTagCompound> update) throws IOException {
        Path original = source.toPath().toAbsolutePath();
        Path destination = target.toPath();
        Path thumbnail = sidecarFor(source).toPath();
        Path newThumbnail = sidecarFor(target).toPath();
        boolean sameFile = original.equals(destination);
        if (!sameFile) {
            String extension = BlueprintPng.embedded(target) ? BlueprintPng.EXTENSION : ".dblueprint";
            String stem = target.getName().substring(0, target.getName().length() - extension.length());
            var alternative = destination.resolveSibling(
                    stem + (BlueprintPng.embedded(target) ? ".dblueprint" : BlueprintPng.EXTENSION));
            if (Files.exists(alternative)
                    || Files.exists(destination.resolveSibling(stem + ".dblueprint.png"))
                    || Files.exists(destination)) {
                throw new FileAlreadyExistsException(destination.toString());
            }
        }

        Path temp = Files.createTempFile(original.getParent(), "metadata-", ".tmp");
        try {
            try (DataInputStream in = BlueprintPng.open(source, true);
                    DataOutputStream out = new DataOutputStream(Files.newOutputStream(temp))) {
                NBTTagCompound header = readHeaderTag(in);
                update.accept(header);
                writeHeader(header, out);
                ByteStreams.copy(in, out);
            }
            if (BlueprintPng.embedded(source)) BlueprintPng.wrap(temp, BlueprintPng.thumbnail(source));
            if (sameFile) {
                // Changing spaces to underscores, or case on Windows, can leave the file path unchanged.
                try {
                    Files.move(temp, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(temp, destination);
                boolean movedThumbnail = false;
                try {
                    if (!BlueprintPng.embedded(source) && Files.exists(thumbnail)) {
                        Files.move(thumbnail, newThumbnail);
                        movedThumbnail = true;
                    }
                    Files.delete(original);
                } catch (IOException e) {
                    if (movedThumbnail) Files.move(newThumbnail, thumbnail);
                    Files.delete(destination);
                    throw e;
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Reads only name/tags/dims. O(header size), not O(block count). */
    static String storedFolder(File file) throws IOException {
        try (DataInputStream in = BlueprintPng.open(file, false)) {
            return readHeaderTag(in).getString("folder");
        }
    }

    public static Blueprint loadHeader(File file) throws IOException {
        try (DataInputStream in = BlueprintPng.open(file, false)) {
            return fromHeaderTag(readHeaderTag(in));
        }
    }

    /** Reads full blueprint including block offsets. */
    public static Blueprint load(File file) throws IOException {
        return load(file, Integer.MAX_VALUE);
    }

    public static Blueprint load(File file, int limit) throws IOException {
        try (DataInputStream in = BlueprintPng.open(file, true)) {
            NBTTagCompound headerTag = readHeaderTag(in);
            Blueprint header = fromHeaderTag(headerTag);
            int version = headerTag.getInteger("version");
            NBTTagCompound bodyTag;
            if (limit == Integer.MAX_VALUE) bodyTag = CompressedStreamTools.readCompressed(in);
            else
                try (var body =
                        new DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(in)))) {
                    bodyTag = CompressedStreamTools.func_152456_a(
                            body, new net.minecraft.nbt.NBTSizeTracker(TileArchive.READ_BUDGET));
                }
            if (bodyTag.getIntArray("offsets").length / 5 > limit)
                throw new IOException("Blueprint preview exceeds limit");
            if (version > FORMAT_VERSION) throw new IOException("Newer blueprint format");
            List<ClipboardBlock> offsets =
                    version >= 2 ? decodeOffsets(bodyTag) : decodeOffsetLegacy(bodyTag.getIntArray("offsets"));
            byte[] archive = null;
            if (version == FORMAT_VERSION) {
                archive = bodyTag.getByteArray("archive");
                int[] refs = bodyTag.getIntArray("tileRefs");
                if (refs.length < 1
                        || refs.length > TileArchive.MAX_TILES
                        || archive.length < 1
                        || archive.length > TileArchive.MAX_BYTES
                        || offsets.size() * 5 != bodyTag.getIntArray("offsets").length)
                    throw new IOException("Invalid blueprint tile archive");
                for (int i = 0; i < refs.length; i++) {
                    int index = refs[i] - 1;
                    if (index < 0
                            || index >= offsets.size()
                            || offsets.get(index).snapshot() != 0) throw new IOException("Invalid tile index");
                    ClipboardBlock o = offsets.get(index);
                    offsets.set(index, new ClipboardBlock(o.offset(), o.registryName(), o.meta(), i + 1));
                }
            }
            return new Blueprint(header.name(), header.tags(), header.clipDim(), offsets, null, archive);
        }
    }

    static void checkImport(File file) throws IOException {
        try (DataInputStream in = BlueprintPng.open(file, true)) {
            readHeaderTag(in);
        }
    }

    private static NBTTagCompound readHeaderTag(DataInputStream in) throws IOException {
        int magic = in.readInt();
        if (magic != MAGIC) throw new IOException("trying to open blueprint file that is not a blueprint");
        int headerLen = in.readInt();
        if (headerLen < 0 || headerLen > 4194304) throw new IOException("Invalid blueprint header size");
        byte[] headerBytes = new byte[headerLen];
        readFully(in, headerBytes);
        return CompressedStreamTools.read(new DataInputStream(new ByteArrayInputStream(headerBytes)));
    }

    public static boolean isBlueprint(String name) {
        return name.endsWith(".dblueprint") || name.endsWith(BlueprintPng.EXTENSION);
    }

    public static void replacePreview(File file, byte[] png) throws IOException {
        if (!BlueprintPng.usable(png)) throw new IOException("Invalid preview");
        Path target = previewFile(file).toPath().toAbsolutePath();
        var temp = Files.createTempFile(target.getParent(), "frames-", ".tmp");
        try {
            if (BlueprintPng.embedded(file)) {
                try (var input = BlueprintPng.open(file, true);
                        var out = Files.newOutputStream(temp)) {
                    ByteStreams.copy(input, out);
                }
                BlueprintPng.wrap(temp, png);
            } else Files.write(temp, png);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static File previewFile(File file) {
        return BlueprintPng.embedded(file) ? file : sidecarFor(file);
    }

    public static byte[] previewBytes(File file) throws IOException {
        return BlueprintPng.embedded(file) ? BlueprintPng.thumbnail(file) : Files.readAllBytes(file.toPath());
    }

    public static File sidecarFor(File blueprintFile) {
        return new File(blueprintFile.getParentFile(), blueprintFile.getName() + ".png");
    }

    public static List<File> scanBlueprints(File dir) {
        List<File> result = new ArrayList<>();
        scanRecursive(dir, result);
        return result;
    }

    private static void scanRecursive(File dir, List<File> result) {
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children);
        for (File f : children) {
            if (Files.isSymbolicLink(f.toPath())) continue;
            if (f.isDirectory() && !f.getName().startsWith(".unpack-")) scanRecursive(f, result);
            else if (isBlueprint(f.getName())) result.add(f);
        }
    }

    public static List<String> collectAllTags(File dir) {
        List<String> all = new ArrayList<>();
        for (File f : scanBlueprints(dir)) {
            try {
                Blueprint bp = loadHeader(f);
                for (String t : bp.tags()) if (!all.contains(t)) all.add(t);
            } catch (Exception ignored) {
            }
        }
        Collections.sort(all);
        return all;
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private static Blueprint fromHeaderTag(NBTTagCompound tag) {
        NBTTagList tagList = tag.getTagList("tags", 8);
        List<String> tags = new ArrayList<>(tagList.tagCount());
        for (int i = 0; i < tagList.tagCount(); i++) tags.add(tagList.getStringTagAt(i));
        return new Blueprint(
                tag.getString("name"),
                tags,
                Vec3DInt.from(tag.getInteger("clipW"), tag.getInteger("clipH"), tag.getInteger("clipD")),
                new ArrayList<>(),
                null);
    }

    private static List<ClipboardBlock> decodeOffsets(NBTTagCompound bodyTag) {
        NBTTagList paletteTag = bodyTag.getTagList("palette", 8);
        String[] palette = new String[paletteTag.tagCount()];
        for (int i = 0; i < palette.length; i++) palette[i] = paletteTag.getStringTagAt(i);
        int[] flat = bodyTag.getIntArray("offsets");
        List<ClipboardBlock> offsets = new ArrayList<>(flat.length / 5);
        for (int i = 0; i + 4 < flat.length; i += 5) {
            int paletteIdx = flat[i + 3];
            if (paletteIdx < 0 || paletteIdx >= palette.length) continue;
            offsets.add(new ClipboardBlock(
                    Vec3DInt.from(flat[i], flat[i + 1], flat[i + 2]), palette[paletteIdx], flat[i + 4]));
        }
        return offsets;
    }

    /**
     * Migrates v1 blueprints (numeric IDs) to registry names using the current session's block registry.
     * Best-effort: IDs must be valid in the current world's registry mapping.
     */
    private static List<ClipboardBlock> decodeOffsetLegacy(int[] flat) {
        List<ClipboardBlock> offsets = new ArrayList<>(flat.length / 5);
        for (int i = 0; i + 4 < flat.length; i += 5) {
            Block block = Block.getBlockById(flat[i + 3]);
            String registryName =
                    block != null ? (String) Block.blockRegistry.getNameForObject(block) : "minecraft:air";
            offsets.add(
                    new ClipboardBlock(Vec3DInt.from(flat[i], flat[i + 1], flat[i + 2]), registryName, flat[i + 4]));
        }
        return offsets;
    }

    private static void readFully(DataInputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new IOException("Unexpected end of file");
            off += n;
        }
    }

    private static File blueprintFile(File dir, String name, boolean embedded) {
        String stem = name.replaceAll("[^\\p{L}\\p{M}\\p{N}_.\\- ]", "_").trim().replace(' ', '_');
        return new File(dir, stem + (embedded ? BlueprintPng.EXTENSION : ".dblueprint"));
    }
}

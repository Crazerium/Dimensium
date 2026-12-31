/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.chunk.storage.RegionFile;

/**
 * Render-only legacy Anvil snapshot. Compact observed mod variants into 12-bit IDs + 4 bits
 * of metadata. The live world and its region files are never opened by the writer.
 */
final class MiExExport {

    private final ObjTextures sprites;

    MiExExport(ObjTextures sprites) {
        this.sprites = sprites;
    }

    private static final int VERSION = 1343;

    @Desugar
    private record Variant(
            int original, int meta, String registry, List<TileVisuals.Box> parts, List<Integer> textures) {}

    @Desugar
    private record Cell(int x, int y, int z, int id, int data, int biome) {}

    private final Map<Variant, Integer> variants = new LinkedHashMap<>();
    private final Map<Integer, String> biomes = new HashMap<>();
    private final Map<Integer, Integer> compact = new java.util.TreeMap<>();
    private final Map<Integer, JsonObject> climates = new HashMap<>();

    void sampleBiome(net.minecraft.world.biome.BiomeGenBase biome, int x, int y, int z) {
        int id = biome.biomeID;
        if (climates.containsKey(id)
                || id >= 0 && id <= 255 && biome.getClass().getName().startsWith("net.minecraft.world.biome.")) return;
        var definition = new JsonObject();
        if (Float.isFinite(biome.temperature)) definition.addProperty("temperature", biome.temperature);
        if (Float.isFinite(biome.rainfall)) definition.addProperty("downfall", biome.rainfall);
        var effects = new JsonObject();
        try {
            effects.addProperty("grass_color", biome.getBiomeGrassColor(x, y, z) & 0xffffff);
            effects.addProperty("foliage_color", biome.getBiomeFoliageColor(x, y, z) & 0xffffff);
            effects.addProperty("water_color", biome.getWaterColorMultiplier() & 0xffffff);
        } catch (RuntimeException | LinkageError unavailable) {
            // A modded biome may depend on providers that are absent in this dimension.
        }
        definition.add("effects", effects);
        climates.put(id, definition);
    }

    private void indexBiomes() {
        var occupied = new java.util.BitSet(256);
        occupied.set(1);
        for (int id : biomes.keySet()) if (id >= 0 && id <= 255) occupied.set(id);
        for (int id : new java.util.TreeSet<>(biomes.keySet())) {
            if (id >= 0 && id <= 255) {
                if (climates.containsKey(id)) compact.put(id, id);
                continue;
            }
            int slot = occupied.previousClearBit(255);
            if (slot < 0) continue;
            compact.put(id, slot);
            occupied.set(slot);
        }
    }

    private void writeBiomes(Path pack, Path translation) throws IOException {
        if (compact.isEmpty()) return;
        var dir = Files.createDirectories(pack.resolve("data/dimensium/worldgen/biome"));
        var mapping = new JsonArray();
        for (var pair : compact.entrySet()) {
            int id = pair.getKey();
            String name = "biome_" + Integer.toUnsignedString(id);
            var row = new JsonObject();
            row.addProperty("id", pair.getValue());
            row.addProperty("name", "dimensium:" + name);
            mapping.add(row);
            json(dir.resolve(name + ".json"), climates.getOrDefault(id, new JsonObject()));
        }
        var range = new JsonObject();
        range.addProperty("minDataVersion", VERSION);
        range.addProperty("maxDataVersion", VERSION);
        range.add("mapping", mapping);
        json(translation.resolve("biome_ids.json"), java.util.Collections.singletonList(range));
    }

    // Legacy Anvil has only a byte per column. Preserve overflow IDs and positions outside that stream.
    private final Map<Long, int[]> extendedBiomes = new LinkedHashMap<>();
    private final Map<Long, Map<Long, List<Cell>>> regions = new LinkedHashMap<>();
    private final Set<Integer> colors = new HashSet<>();

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    void add(
            int x,
            int y,
            int z,
            int id,
            int data,
            String name,
            List<TileVisuals.Box> boxes,
            int ox,
            int oy,
            int oz,
            int biome,
            String biomeName) {
        add(null, x, y, z, id, data, name, boxes, ox, oy, oz, biome, biomeName);
    }

    void add(
            ObjBatch batch,
            int x,
            int y,
            int z,
            int id,
            int data,
            String name,
            List<TileVisuals.Box> boxes,
            int ox,
            int oy,
            int oz,
            int biome,
            String biomeName) {
        if (!name.startsWith("minecraft:") || id > 255 || data > 15) {
            var parts = new ArrayList<TileVisuals.Box>();
            var faces = new ArrayList<Integer>(6 * boxes.size());
            for (var b : boxes) {
                appendFaces(batch, b, faces);
                parts.add(new TileVisuals.Box(
                        b.x() - ox,
                        b.y() - oy,
                        b.z() - oz,
                        b.maxX() - ox,
                        b.maxY() - oy,
                        b.maxZ() - oz,
                        "",
                        0,
                        b.rgb() & 0xffffff,
                        b.mesh()));
            }
            var variant = new Variant(id, data, name, parts, faces);
            int index = variants.computeIfAbsent(variant, k -> variants.size());
            id = 256 + (index >> 4);
            data = index & 15;
        }
        biomes.put(biome, biomeName);
        if (biome < 0 || biome > 255) extendedBiomes.putIfAbsent(key(x, z), new int[] {x, z, biome});
        regions.computeIfAbsent(key(x >> 9, z >> 9), k -> new LinkedHashMap<>())
                .computeIfAbsent(key(x >> 4, z >> 4), k -> new ArrayList<>())
                .add(new Cell(x, y, z, id, data, biome));
    }

    static void appendFaces(ObjBatch batch, TileVisuals.Box box, List<Integer> target) {
        int[] sides = batch == null ? null : batch.faces.get(box);
        int common = 0;
        if (sides != null) {
            for (int sprite : sides) {
                if (sprite == 0) continue;
                if (common == 0) common = sprite;
                else if (common != sprite) {
                    common = 0;
                    break;
                }
            }
        }
        // A renderer may omit occluded faces. Reuse an unambiguous material before falling back to RGB.
        for (int side = 0; side < 6; side++) {
            int sprite = sides == null ? 0 : sides[side];
            if (sprite == 0 && sides != null) sprite = sides[side ^ 1];
            target.add(sprite == 0 ? common : sprite);
        }
    }

    void write(Path folder, String export) throws IOException {
        String archive = "Dimensium-MiEx" + export.substring("miex".length()) + ".zip";
        if (variants.size() > 61440 || regions.size() > 256)
            throw new IOException("MiEx export exceeds 61440 variants or 256 regions");
        indexBiomes();
        Path world = Files.createDirectories(folder.resolve("world"));
        Path region = Files.createDirectories(world.resolve("region"));
        for (var area : regions.entrySet()) {
            long r = area.getKey();
            var file = new RegionFile(region.resolve("r." + (int) (r >> 32) + "." + (int) r + ".mca")
                    .toFile());
            try {
                for (var entry : area.getValue().entrySet()) {
                    long k = entry.getKey();
                    int x = (int) (k >> 32), z = (int) k;
                    try (var out = file.getChunkDataOutputStream(x & 31, z & 31)) {
                        CompressedStreamTools.write(chunk(x, z, entry.getValue()), out);
                    }
                }
            } finally {
                file.close();
            }
        }
        var level = new NBTTagCompound();
        var info = new NBTTagCompound();
        info.setInteger("DataVersion", VERSION);
        info.setInteger("version", 19133);
        info.setString("LevelName", "Dimensium selection");
        info.setInteger("SpawnY", 64);
        info.setLong("LastPlayed", System.currentTimeMillis());
        level.setTag("Data", info);
        try (var out = Files.newOutputStream(world.resolve("level.dat"))) {
            CompressedStreamTools.writeCompressed(level, out);
        }
        writePack(folder);
        var pack = folder.resolve("Dimensium-MiEx");
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(folder.resolve(archive)));
                var entries = Files.walk(pack)) {
            for (var path : entries.filter(Files::isRegularFile).sorted().toArray(Path[]::new)) {
                zip.putNextEntry(new java.util.zip.ZipEntry(
                        pack.relativize(path).toString().replace('\\', '/')));
                Files.copy(path, zip);
                zip.closeEntry();
            }
        }
        try (var paths = Files.walk(pack)) {
            for (var file : paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(file);
        }
        Files.write(
                folder.resolve("README-MiEx.txt"),
                Arrays.asList(
                        "In the MiEx resource pack installer, select " + archive + ".",
                        "Type a new name such as Dimensium into Install To Resource Pack.",
                        "Leaving the placeholder in this field causes Invalid resource pack name!",
                        "Enable that resource pack and open the world folder containing level.dat.",
                        "If a face has no accessible texture, variants.json lists its model under fallbackFaces.",
                        "This world is for rendering only. For Blender, use Export selection to OBJ or enable OBJ alongside MiEx."));
    }

    private static void nibble(byte[] data, int index, int value) {
        data[index >> 1] |= (byte) ((value & 15) << ((index & 1) * 4));
    }

    private static NBTTagCompound section(int y) {
        var section = new NBTTagCompound();
        section.setByte("Y", (byte) y);
        section.setByteArray("Blocks", new byte[4096]);
        for (String k : new String[] {"Add", "Data", "BlockLight", "SkyLight"}) section.setByteArray(k, new byte[2048]);
        Arrays.fill(section.getByteArray("SkyLight"), (byte) 255);
        return section;
    }

    private NBTTagCompound chunk(int cx, int cz, List<Cell> cells) {
        var sections = new NBTTagCompound[16];
        var biomes = new byte[256];
        Arrays.fill(biomes, (byte) 1);
        int[] heights = new int[256];
        for (var cell : cells) {
            int column = (cell.z & 15) * 16 + (cell.x & 15);
            int biome = compact.getOrDefault(cell.biome, cell.biome);
            biomes[column] = (byte) (biome >= 0 && biome <= 255 ? biome : 1);
            // MiEx reads one sample at the centre of each 4x4 footprint, even for sparse selections.
            int sample = (column & 0xcc) | 0x22;
            if (heights[sample] == 0) biomes[sample] = biomes[column];
            heights[column] = Math.max(heights[column], cell.y + 1);
            int layer = cell.y >> 4;
            if (sections[layer] == null) sections[layer] = section(layer);
            int i = (cell.y & 15) * 256 + column;
            var s = sections[layer];
            s.getByteArray("Blocks")[i] = (byte) cell.id;
            nibble(s.getByteArray("Add"), i, cell.id >> 8);
            nibble(s.getByteArray("Data"), i, cell.data);
        }
        var list = new NBTTagList();
        for (var s : sections) if (s != null) list.appendTag(s);
        var level = new NBTTagCompound();
        level.setInteger("xPos", cx);
        level.setInteger("zPos", cz);
        level.setBoolean("TerrainPopulated", true);
        level.setBoolean("LightPopulated", true);
        level.setTag("Sections", list);
        level.setByteArray("Biomes", biomes);
        level.setIntArray("HeightMap", heights);
        level.setTag("Entities", new NBTTagList());
        level.setTag("TileEntities", new NBTTagList());
        var root = new NBTTagCompound();
        root.setInteger("DataVersion", VERSION);
        root.setTag("Level", level);
        return root;
    }

    private static void json(Path file, Object value) throws IOException {
        try (var writer = Files.newBufferedWriter(file)) {
            new Gson().toJson(value, writer);
        }
    }

    private void writePack(Path folder) throws IOException {
        Path pack = Files.createDirectory(folder.resolve("Dimensium-MiEx"));
        Path translation = Files.createDirectories(pack.resolve("translation/minecraft/java"));
        Path assets = pack.resolve("assets/dimensium");
        Files.createDirectories(assets.resolve("blockstates"));
        Files.createDirectories(assets.resolve("models/block"));
        Files.createDirectories(assets.resolve("textures/block"));
        Files.write(
                pack.resolve("pack.mcmeta"),
                java.util.Collections.singletonList(
                        "{\"pack\":{\"pack_format\":3,\"description\":\"Dimensium selection\"}}"));
        var mapping = new JsonArray();
        JsonArray entries = null;
        var originals = new JsonArray();
        for (var pair : variants.entrySet()) {
            int i = pair.getValue();
            String name = "part_" + i;
            var def = new JsonObject();
            def.addProperty("name", "dimensium:" + name);
            def.addProperty("dataValue", i & 15);
            if (entries == null || (i & 15) == 0) {
                entries = new JsonArray();
                var block = new JsonObject();
                block.addProperty("id", 256 + (i >> 4));
                block.addProperty("name", "dimensium:" + name);
                block.add("variants", entries);
                mapping.add(block);
            }
            entries.add(def);
            var original = new JsonObject();
            original.addProperty("model", name);
            original.addProperty("registry", pair.getKey().registry);
            original.addProperty("id", pair.getKey().original);
            original.addProperty("meta", pair.getKey().meta);
            int missing = java.util.Collections.frequency(pair.getKey().textures, 0);
            if (missing > 0) original.addProperty("fallbackFaces", missing);
            originals.add(original);
            model(assets, name, pair.getKey().parts, pair.getKey().textures);
        }
        var data = new JsonObject();
        data.addProperty("minDataVersion", 0);
        data.addProperty("maxDataVersion", 1443);
        data.add("mapping", mapping);
        json(translation.resolve("block_ids.json"), java.util.Collections.singletonList(data));
        json(folder.resolve("variants.json"), originals);
        writeBiomes(pack, translation);
        json(folder.resolve("biome-ids.json"), biomes);
        if (!extendedBiomes.isEmpty()) json(folder.resolve("extended-biomes.json"), extendedBiomes.values());
    }

    private static JsonArray xyz(int x, int y, int z) {
        var coords = new JsonArray();
        for (int coord : new int[] {x, y, z}) coords.add(new com.google.gson.JsonPrimitive(coord));
        return coords;
    }

    private static JsonArray halfUnits(int[] point, int start) {
        var coords = new JsonArray();
        for (int i = 0; i < 3; i++) coords.add(new com.google.gson.JsonPrimitive(point[start + i] * .5));
        return coords;
    }

    private void model(Path assets, String name, List<TileVisuals.Box> parts, List<Integer> ids) throws IOException {
        var state = new JsonObject();
        var reference = new JsonObject();
        reference.addProperty("model", "dimensium:block/" + name);
        var variants = new JsonObject();
        variants.add("", reference);
        state.add("variants", variants);
        json(assets.resolve("blockstates/" + name + ".json"), state);
        var output = new JsonObject();
        var textures = new JsonObject();
        var elements = new JsonArray();
        int index = 0;
        for (var p : parts) {
            String swatch = "c" + Integer.toHexString(p.rgb());
            boolean fallback = ids.subList(index, index + 6).contains(0);
            if (fallback && colors.add(p.rgb())) {
                var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) image.setRGB(x, y, p.rgb());
                if (!ImageIO.write(
                        image,
                        "png",
                        assets.resolve("textures/block/" + swatch + ".png").toFile()))
                    throw new IOException("PNG writer unavailable");
            }
            if (fallback) textures.addProperty(swatch, "dimensium:block/" + swatch);
            // Convert each distinct model only once. Vanilla model coordinates accept half units.
            List<int[]> pieces = p.mesh() == null
                    ? java.util.Collections.emptyList()
                    : LittleMesh.voxelize(p.mesh().triangles(), 32);
            var faces = new JsonObject();
            for (String side : new String[] {"down", "up", "north", "south", "west", "east"}) {
                int id = ids.get(index++);
                String key = swatch;
                if (id != 0) {
                    key = "t" + id;
                    Path file = assets.resolve("textures/block/" + key + ".png");
                    if (!Files.exists(file)) sprites.writeSprite(id, file);
                    textures.addProperty(key, "dimensium:block/" + key);
                }
                var face = new JsonObject();
                face.addProperty("texture", "#" + key);
                faces.add(side, face);
            }
            if (pieces.isEmpty()) {
                var element = new JsonObject();
                element.add("from", xyz(p.x(), p.y(), p.z()));
                element.add("to", xyz(p.maxX(), p.maxY(), p.maxZ()));
                element.add("faces", faces);
                elements.add(element);
            } else
                for (int[] piece : pieces) {
                    var element = new JsonObject();
                    element.add("from", halfUnits(piece, 0));
                    element.add("to", halfUnits(piece, 3));
                    element.add("faces", faces);
                    elements.add(element);
                }
        }
        output.add("textures", textures);
        output.add("elements", elements);
        json(assets.resolve("models/block/" + name + ".json"), output);
    }
}

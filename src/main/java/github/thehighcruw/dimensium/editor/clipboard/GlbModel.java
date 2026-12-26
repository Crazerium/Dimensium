/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import com.github.bsideup.jabel.Desugar;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;

/** GLB 2.0 static triangle meshes. Positions use glTF's column-major node transforms. */
public final class GlbModel {

    private static final int MAX_TRIANGLES = 300000;
    private static final int MAX_BLOCKS = 1048576;
    private final JsonObject model;
    private final ByteBuffer binary;
    private final List<Triangle> triangles = new ArrayList<>();
    private final double[] low = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
    private final double[] high = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
    private int visited, vertexBudget = 2000000;

    @Desugar
    private record Triangle(double[] a, double[] b, double[] c, int color, Texture texture) {

        int sample(int i, int j, int steps) {
            int tinted = color;
            if (a.length >= 9) {
                tinted = 0;
                for (int channel = 0; channel < 4; channel++) {
                    int k = 5 + channel;
                    double factor = ((steps - i - j) * a[k] + i * b[k] + j * c[k]) / steps;
                    if (channel == 3) {
                        if (factor < .5) return -1;
                    } else {
                        int shift = 16 - 8 * channel;
                        tinted |= ((int) Math.round((color >>> shift & 255) * factor)) << shift;
                    }
                }
            }
            if (texture == null) return tinted;
            double u = ((steps - i - j) * a[3] + i * b[3] + j * c[3]) / steps;
            double v = ((steps - i - j) * a[4] + i * b[4] + j * c[4]) / steps;
            var image = texture.image;
            int pixel = image.getRGB(texel(u, image.getWidth(), texture.s), texel(v, image.getHeight(), texture.t));
            if ((pixel >>> 24) < 128) return -1;
            int out = 0;
            for (int shift = 0; shift <= 16; shift += 8)
                out |= ((pixel >>> shift & 255) * (tinted >>> shift & 255) + 127) / 255 << shift;
            return out;
        }
    }

    static int texel(double uv, int size, int wrap) {
        double v = uv;
        if (wrap == 10497) v -= Math.floor(v);
        else if (wrap == 33648) v = 1 - Math.abs(1 - (v - 2 * Math.floor(v / 2)));
        return Math.max(0, Math.min(size - 1, (int) (v * size)));
    }

    @Desugar
    private record Texture(
            BufferedImage image, int s, int t, Data uv, double[] offset, double[] scale, double cos, double sin) {}

    private final HashMap<Integer, BufferedImage> images = new HashMap<>();
    private final Path folder;
    private long externalBytes = 64L * 1024 * 1024;

    private java.io.InputStream textureStream(JsonObject source) throws IOException {
        if (!source.has("uri")) {
            var view = entry("bufferViews", number(source, "bufferView", -1));
            int start = number(view, "byteOffset", 0), length = number(view, "byteLength", -1);
            require(number(view, "buffer", 0) == 0
                    && start >= 0
                    && length > 0
                    && (long) start + length <= binary.limit());
            return new java.io.ByteArrayInputStream(binary.array(), binary.arrayOffset() + start, length);
        }
        require(!source.has("bufferView"));
        String uri = source.get("uri").getAsString();
        if (uri.startsWith("data:image/png;base64,") || uri.startsWith("data:image/jpeg;base64,")) {
            try {
                byte[] bytes = java.util.Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1));
                externalBytes -= bytes.length;
                require(externalBytes >= 0);
                return new java.io.ByteArrayInputStream(bytes);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Invalid GLB texture", ex);
            }
        }
        Path path = texturePath(folder, uri);
        long bytes = Files.size(path);
        require(bytes > 0 && bytes <= externalBytes);
        externalBytes -= bytes;
        return Files.newInputStream(path);
    }

    static Path texturePath(Path directory, String uri) throws IOException {
        require(directory != null && !uri.isEmpty() && uri.length() <= 4096);
        try {
            var location = new java.net.URI(uri);
            require(!location.isAbsolute()
                    && location.getRawAuthority() == null
                    && location.getRawQuery() == null
                    && location.getRawFragment() == null);
            String path = location.getPath();
            require(path != null && !path.startsWith("/") && !path.contains("\\") && !path.contains(":"));
            var root = directory.toRealPath();
            var resolved = root.resolve(path).normalize();
            require(resolved.startsWith(root));
            resolved = resolved.toRealPath();
            require(resolved.startsWith(root) && Files.isRegularFile(resolved));
            return resolved;
        } catch (java.net.URISyntaxException | java.nio.file.InvalidPathException invalid) {
            throw new IOException("Invalid GLB image path", invalid);
        }
    }

    private long pixels = 16777216;

    private BufferedImage image(int index) throws IOException {
        var cached = images.get(index);
        if (cached != null) return cached;
        var source = entry("images", index);
        require(images.size() < 128);
        try (var stream = textureStream(source);
                var in = new javax.imageio.stream.MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(in);
            require(readers.hasNext());
            var reader = readers.next();
            try {
                require("png".equalsIgnoreCase(reader.getFormatName())
                        || "jpeg".equalsIgnoreCase(reader.getFormatName()));
                reader.setInput(in, true, true);
                pixels -= (long) reader.getWidth(0) * reader.getHeight(0);
                require(pixels >= 0);
                var decoded = reader.read(0);
                images.put(index, decoded);
                return decoded;
            } finally {
                reader.dispose();
            }
        }
    }

    private Texture texture(JsonObject primitive, int count) throws IOException {
        if (!primitive.has("material")) return null;
        var pbr = entry("materials", number(primitive, "material", -1)).getAsJsonObject("pbrMetallicRoughness");
        if (pbr == null || !pbr.has("baseColorTexture")) return null;
        var spec = pbr.getAsJsonObject("baseColorTexture");
        var ext = spec.getAsJsonObject("extensions");
        var transform = ext != null && ext.has("KHR_texture_transform")
                ? ext.getAsJsonObject("KHR_texture_transform")
                : new JsonObject();
        int channel = number(transform, "texCoord", number(spec, "texCoord", 0));
        int attr = number(primitive.getAsJsonObject("attributes"), "TEXCOORD_" + channel, -1);
        double angle = transform.has("rotation") ? transform.get("rotation").getAsDouble() : 0;
        require(Double.isFinite(angle));
        if (attr < 0) return null;
        Data uv = data(attr, 2);
        require(uv.count == count);
        var tex = entry("textures", number(spec, "index", -1));
        var sampler = tex.has("sampler") ? entry("samplers", number(tex, "sampler", -1)) : new JsonObject();
        return new Texture(
                image(number(tex, "source", -1)),
                number(sampler, "wrapS", 10497),
                number(sampler, "wrapT", 10497),
                uv,
                values(transform, "offset", 0, 0),
                values(transform, "scale", 1, 1),
                Math.cos(angle),
                Math.sin(angle));
    }

    private double coordinate(Data uv, int vertex, int component) throws IOException {
        int pos = uv.offset + uv.stride * vertex;
        double value =
                switch (uv.type) {
                    case 5121 -> (binary.get(pos + component) & 255) / 255d;
                    case 5123 -> (binary.getShort(pos + component * 2) & 65535) / 65535d;
                    default -> binary.getFloat(pos + component * 4);
                };
        require(Double.isFinite(value));
        return value;
    }

    @Desugar
    private record Data(int offset, int stride, int count, int type) {}

    private static int number(JsonObject o, String key, int fallback) {
        return o.has(key) ? o.get(key).getAsInt() : fallback;
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Unsupported or damaged GLB, or model exceeds import limits");
    }

    public static GlbModel read(File file) throws IOException {
        require(file.isFile() && file.length() >= 28 && file.length() <= 64 * 1024 * 1024);
        return new GlbModel(
                Files.readAllBytes(file.toPath()), file.toPath().toRealPath().getParent());
    }

    GlbModel(byte[] bytes) throws IOException {
        this(bytes, null);
    }

    private GlbModel(byte[] bytes, Path folder) throws IOException {
        this.folder = folder;
        var input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        require(input.remaining() >= 28
                && input.getInt() == 0x46546c67
                && input.getInt() == 2
                && input.getInt() == bytes.length);
        int size = input.getInt();
        require(input.getInt() == 0x4e4f534a && size > 0 && size <= 8388608 && size <= input.remaining() - 8);
        model = new JsonParser()
                .parse(new String(bytes, 20, size, StandardCharsets.UTF_8))
                .getAsJsonObject();
        input.position(20 + size);
        int length = input.getInt();
        require(input.getInt() == 0x004e4942 && length > 0 && length <= input.remaining());
        binary = input.slice().order(ByteOrder.LITTLE_ENDIAN);
        binary.limit(length);
        require(!model.getAsJsonArray("buffers").get(0).getAsJsonObject().has("uri"));
        double[] unit = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        if (model.has("scenes")) {
            for (var node : entry("scenes", number(model, "scene", 0)).getAsJsonArray("nodes"))
                visit(node.getAsInt(), unit, 0);
        } else {
            for (int i = 0; i < model.getAsJsonArray("meshes").size(); i++) mesh(i, unit);
        }
        require(!triangles.isEmpty());
    }

    private JsonObject entry(String array, int index) {
        return model.getAsJsonArray(array).get(index).getAsJsonObject();
    }

    private static double[] values(JsonObject obj, String attr, double... defaults) throws IOException {
        if (!obj.has(attr)) return defaults;
        var a = obj.getAsJsonArray(attr);
        require(a.size() == defaults.length);
        for (int i = 0; i < defaults.length; i++) defaults[i] = a.get(i).getAsDouble();
        return defaults;
    }

    private void visit(int index, double[] parent, int depth) throws IOException {
        require(depth < 64 && ++visited <= 20000);
        var node = entry("nodes", index);
        double[] matrix;
        if (node.has("matrix")) matrix = values(node, "matrix", new double[16]);
        else {
            double[] p = values(node, "translation", 0, 0, 0),
                    s = values(node, "scale", 1, 1, 1),
                    q = values(node, "rotation", 0, 0, 0, 1);
            double x = q[0], y = q[1], z = q[2], w = q[3];
            matrix = new double[] {
                1 - 2 * (y * y + z * z),
                2 * (x * y + z * w),
                2 * (x * z - y * w),
                0,
                2 * (x * y - z * w),
                1 - 2 * (x * x + z * z),
                2 * (y * z + x * w),
                0,
                2 * (x * z + y * w),
                2 * (y * z - x * w),
                1 - 2 * (x * x + y * y),
                0,
                p[0],
                p[1],
                p[2],
                1
            };
            for (int i = 0; i < 12; i++) matrix[i] *= s[i / 4];
        }
        double[] next = new double[16];
        for (int i = 0; i < 16; i++)
            for (int k = 0; k < 4; k++) next[i] += parent[4 * k + i % 4] * matrix[4 * (i / 4) + k];
        if (node.has("mesh")) mesh(node.get("mesh").getAsInt(), next);
        if (node.has("children"))
            for (var child : node.getAsJsonArray("children")) visit(child.getAsInt(), next, depth + 1);
    }

    private Data data(int index, int components) throws IOException {
        return data(index, components, false);
    }

    private Data data(int index, int components, boolean color) throws IOException {
        var a = entry("accessors", index);
        var view = entry("bufferViews", number(a, "bufferView", -1));
        require(!a.has("sparse") && number(view, "buffer", 0) == 0);
        int type = number(a, "componentType", -1), count = number(a, "count", 0);
        require(count > 0
                && count <= MAX_TRIANGLES * 3
                && (color
                        ? type == 5126
                                || (type == 5121 || type == 5123)
                                        && a.has("normalized")
                                        && a.get("normalized").getAsBoolean()
                        : components == 3
                                ? type == 5126
                                : type == 5121 || type == 5123 || type == (components == 2 ? 5126 : 5125)));
        require(a.get("type").getAsString().equals(components == 1 ? "SCALAR" : "VEC" + components));
        int n = components * (type == 5121 ? 1 : type == 5123 ? 2 : 4);
        int stride = number(view, "byteStride", n),
                start = number(view, "byteOffset", 0),
                skip = number(a, "byteOffset", 0);
        int length = number(view, "byteLength", -1);
        require(start >= 0
                && skip >= 0
                && stride >= n
                && stride <= 252
                && (long) start + length <= binary.limit()
                && skip + (long) (count - 1) * stride + n <= length);
        return new Data(start + skip, stride, count, type);
    }

    private int index(Data data, int i) {
        if (data == null) return i;
        int pos = data.offset + i * data.stride;
        return switch (data.type) {
            case 5121 -> binary.get(pos) & 255;
            case 5123 -> binary.getShort(pos) & 65535;
            default -> binary.getInt(pos);
        };
    }

    private int color(JsonObject primitive) throws IOException {
        if (!primitive.has("material")) return 0xcccccc;
        var pbr = entry("materials", primitive.get("material").getAsInt()).getAsJsonObject("pbrMetallicRoughness");
        if (pbr == null) return 0xcccccc;
        var tint = values(pbr, "baseColorFactor", 1, 1, 1, 1);
        int rgb = 0;
        for (int i = 0; i < 3; i++)
            rgb = (rgb << 8) | (int) Math.round(255 * Math.pow(Math.max(0, Math.min(1, tint[i])), 1 / 2.2));
        return tint[3] < .5 ? -1 : rgb;
    }

    private void mesh(int id, double[] m) throws IOException {
        for (var element : entry("meshes", id).getAsJsonArray("primitives")) {
            var primitive = element.getAsJsonObject();
            int mode = number(primitive, "mode", 4), rgb = color(primitive);
            if (mode < 4 || mode > 6 || rgb < 0) continue;
            var positions =
                    data(primitive.getAsJsonObject("attributes").get("POSITION").getAsInt(), 3);
            var indices =
                    primitive.has("indices") ? data(primitive.get("indices").getAsInt(), 1) : null;
            int n = indices == null ? positions.count : indices.count;
            vertexBudget -= positions.count;
            require(vertexBudget >= 0 && (mode != 4 || n % 3 == 0));
            var texture = texture(primitive, positions.count);
            int tintIndex = number(primitive.getAsJsonObject("attributes"), "COLOR_0", -1);
            int channels = tintIndex < 0
                    ? 0
                    : "VEC4".equals(entry("accessors", tintIndex).get("type").getAsString()) ? 4 : 3;
            var tint = tintIndex < 0 ? null : data(tintIndex, channels, true);
            require(tint == null || tint.count == positions.count);
            double[][] points = new double[positions.count][tint != null ? 9 : texture == null ? 3 : 5];
            for (int i = 0; i < positions.count; i++) {
                int offset = positions.offset + i * positions.stride;
                if (tint != null) {
                    points[i][8] = 1;
                    for (int j = 0; j < channels; j++)
                        points[i][5 + j] = Math.min(1, Math.max(0, coordinate(tint, i, j)));
                }
                if (texture != null) {
                    double u = coordinate(texture.uv, i, 0) * texture.scale[0],
                            v = coordinate(texture.uv, i, 1) * texture.scale[1];
                    points[i][3] = texture.offset[0] + u * texture.cos - v * texture.sin;
                    points[i][4] = texture.offset[1] + u * texture.sin + v * texture.cos;
                    require(Double.isFinite(points[i][3]) && Double.isFinite(points[i][4]));
                }
                for (int k = 0; k < 3; k++) {
                    double value = m[12 + k];
                    for (int j = 0; j < 3; j++) value += binary.getFloat(offset + 4 * j) * m[4 * j + k];
                    require(Double.isFinite(value) && Math.abs(value) < 1e15);
                    points[i][k] = value;
                    low[k] = Math.min(low[k], value);
                    high[k] = Math.max(high[k], value);
                }
            }
            for (int i = 2; i < n; i += (mode == 4 ? 3 : 1)) {
                int a = index(indices, mode == 6 ? 0 : i - 2), b = index(indices, i - 1), c = index(indices, i);
                require(Math.min(a, Math.min(b, c)) >= 0
                        && Math.max(a, Math.max(b, c)) < points.length
                        && triangles.size() < MAX_TRIANGLES);
                triangles.add(new Triangle(points[a], points[b], points[c], rgb, texture));
            }
        }
    }

    public int count() {
        return triangles.size();
    }

    public Vec3DInt size(int side) {
        double max = Math.max(1e-20, Math.max(high[0] - low[0], Math.max(high[1] - low[1], high[2] - low[2])));
        int[] dims = new int[3];
        for (int i = 0; i < 3; i++) dims[i] = Math.max(1, (int) Math.round(side * (high[i] - low[i]) / max));
        return Vec3DInt.from(dims[0], dims[1], dims[2]);
    }

    public List<ClipboardBlock> voxelize(int side, List<ImageMosaic.Material> palette, boolean little)
            throws IOException {
        return voxelize(side, palette, little, false);
    }

    public List<ClipboardBlock> voxelize(int side, List<ImageMosaic.Material> palette, boolean little, boolean solid)
            throws IOException {
        require(side >= 1 && side <= 256 && (little || !palette.isEmpty()));
        Vec3DInt dim = size(side);
        var cells = new HashMap<Integer, Integer>();
        long budget = 32000000;
        for (var tri : triangles) {
            double[][] p = {tri.a.clone(), tri.b.clone(), tri.c.clone()};
            int steps = 1;
            for (int k = 0; k < 3; k++) {
                for (double[] point : p)
                    point[k] = (point[k] - low[k]) / Math.max(1e-20, high[k] - low[k]) * (dim.get(k) - 1);
                for (int i = 0; i < 3; i++)
                    steps = Math.max(steps, (int) Math.ceil(2 * Math.abs(p[i][k] - p[(i + 1) % 3][k])));
            }
            budget -= (steps + 1L) * (steps + 2) / 2;
            require(budget >= 0);
            for (int i = 0; i <= steps; i++)
                for (int j = 0; j <= steps - i; j++) {
                    int key = 0;
                    for (int k = 0; k < 3; k++)
                        key = key << 8
                                | (int) Math.round(((steps - i - j) * p[0][k] + i * p[1][k] + j * p[2][k]) / steps);
                    int rgb = tri.sample(i, j, steps);
                    if (rgb >= 0) cells.put(key, rgb);
                    if (cells.size() > MAX_BLOCKS) throw new IOException("Too many voxels");
                }
            require(cells.size() <= MAX_BLOCKS);
        }
        if (solid) ModelInterior.fill(cells, dim, MAX_BLOCKS);
        var result = new ArrayList<ClipboardBlock>(cells.size());
        var mapped = new HashMap<Integer, ImageMosaic.Material>();
        for (var e : cells.entrySet()) {
            int key = e.getKey();
            var pos = Vec3DInt.from(key >>> 16, (key >>> 8) & 255, key & 255);
            if (little)
                result.add(new ClipboardBlock(pos, TileMaterial.LITTLE_BLOCK, 0, Integer.MIN_VALUE | e.getValue()));
            else {
                var block = mapped.computeIfAbsent(e.getValue(), rgb -> ImageMosaic.closest(rgb, palette));
                result.add(new ClipboardBlock(pos, block.name(), block.meta()));
            }
        }
        return result;
    }
}

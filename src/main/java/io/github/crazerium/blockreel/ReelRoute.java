/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

final class ReelRoute {

    List<double[]> points = new ArrayList<>();
    String recordings = "";
    int ticks = 240;
    int copies = 1;
    long seed;

    private static Path file(Path root, String name) throws IOException {
        if (!name.matches("[a-zA-Z0-9_-]{1,48}"))
            throw new IOException("Use a short route name with letters, digits, _ or -");
        return root.resolve("routes").resolve(name + ".json");
    }

    void validate() throws IOException {
        if (points == null || points.size() < 2 || points.size() > 128)
            throw new IOException("Choose 2-128 path points");
        for (double[] p : points) {
            if (p == null || p.length != 3) throw new IOException("Invalid path point");
            for (double value : p)
                if (!Double.isFinite(value) || Math.abs(value) > 30000000) throw new IOException("Invalid coordinate");
        }
        if (recordings == null
                || recordings.length() > 391
                || !recordings.matches("[a-zA-Z0-9_-]{1,48}(,[a-zA-Z0-9_-]{1,48}){0,7}"))
            throw new IOException("Specify 1-8 recordings separated by commas");
        if (ticks < 2 || ticks > Reel.MAX_TICKS || copies < 1 || copies > 32)
            throw new IOException("Use 2-1728000 ticks and 1-32 copies");
        new ReelCurve(points);
    }

    void save(Path root, String name) throws IOException {
        validate();
        var out = file(root, name);
        Files.createDirectories(out.getParent());
        Files.write(out, new Gson().toJson(this).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
    }

    static ReelRoute load(Path root, String name) throws IOException {
        var in = file(root, name);
        if (Files.isSymbolicLink(in) || !Files.isRegularFile(in) || Files.size(in) > 65536)
            throw new IOException("Missing or invalid route");
        try (var stream = Files.newBufferedReader(in, StandardCharsets.UTF_8)) {
            var route = new Gson().fromJson(stream, ReelRoute.class);
            if (route == null) throw new IOException("Empty route");
            route.validate();
            return route;
        }
    }
}

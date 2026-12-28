/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class BlueprintPack {

    private static final long LIMIT = 256L * 1024 * 1024;
    private static final int MAX_FILES = 2048;

    private BlueprintPack() {}

    static Path checked(Path root, String name) throws IOException {
        if (name.length() > 512
                || name.contains("\\")
                || name.contains(":")
                || !(BlueprintIO.isBlueprint(name) || name.endsWith(".dblueprint.png")))
            throw new IOException("Invalid entry");
        for (String part : name.split("/")) {
            if (part.isEmpty() || part.endsWith(".") || part.endsWith(" ") || part.indexOf(0) >= 0)
                throw new IOException("Invalid entry");
        }
        Path file = root.resolve(name).normalize();
        if (!file.startsWith(root)) throw new IOException("Invalid entry");
        return file;
    }

    private static long transfer(InputStream input, OutputStream output, long remaining) throws IOException {
        byte[] buffer = new byte[16384];
        for (int n; (n = input.read(buffer)) != -1; ) {
            remaining -= n;
            if (remaining < 0) throw new IOException("Pack too large");
            output.write(buffer, 0, n);
        }
        return remaining;
    }

    public static String export(Path directory, Collection<File> selected) throws IOException {
        Path root = directory.toRealPath();
        Path folder = Files.createDirectories(root.resolve("export"));
        if (Files.isSymbolicLink(folder)) throw new IOException("Invalid folder");
        Path archive = Files.createTempFile(folder, "pack-", ".tmp");
        try {
            long remaining = LIMIT;
            int count = 0;
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
                for (File file : selected) {
                    for (File entry : new File[] {file, BlueprintIO.sidecarFor(file)}) {
                        if (entry != file && (BlueprintPng.embedded(file) || !entry.isFile())) continue;
                        if (++count > MAX_FILES) throw new IOException("Too many files");
                        Path source = entry.toPath().toRealPath();
                        if (!source.startsWith(root)) throw new IOException("Invalid file");
                        String name = root.relativize(source).toString().replace('\\', '/');
                        checked(root, name);
                        zip.putNextEntry(new ZipEntry(name));
                        try (InputStream input = Files.newInputStream(source)) {
                            remaining = transfer(input, zip, remaining);
                        }
                        zip.closeEntry();
                    }
                }
            }
            Path target = folder.resolve(archive.getFileName().toString().replace(".tmp", ".zip"));
            Files.move(archive, target);
            return target.getFileName().toString();
        } finally {
            Files.deleteIfExists(archive);
        }
    }

    public static Path importDrop(Path directory, Path file) throws IOException {
        Path root = directory.toRealPath();
        if (!Files.isRegularFile(file) || Files.isSymbolicLink(file) || Files.size(file) > LIMIT)
            throw new IOException("Invalid drop");
        Path incoming = Files.createDirectories(root.resolve("import"));
        if (Files.isSymbolicLink(incoming)) throw new IOException("Invalid import directory");
        if (file.getFileName().toString().endsWith(".zip")) {
            Path copy = Files.createTempFile(incoming, "drop-", ".tmp");
            try {
                Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return root.resolve(unpack(root, copy));
            } finally {
                Files.deleteIfExists(copy);
            }
        }
        String name = file.getFileName().toString();
        if (!BlueprintIO.isBlueprint(name)) throw new IOException("Expected .dblueprint or .dbp.png");
        Path stage = Files.createTempDirectory(incoming, ".unpack-");
        try {
            Path temp = checked(stage, name);
            Files.copy(file, temp);
            BlueprintIO.load(temp.toFile(), 1000000);
            String relative = BlueprintIO.storedFolder(temp.toFile());
            Path placed = relative.isEmpty() ? temp : checked(stage, relative + "/" + name);
            Files.createDirectories(placed.getParent());
            if (!placed.equals(temp)) Files.move(temp, placed);
            var thumbnail = BlueprintIO.sidecarFor(file.toFile()).toPath();
            if (!BlueprintPng.embedded(file.toFile())
                    && Files.isRegularFile(thumbnail, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && Files.size(thumbnail) <= LIMIT - Files.size(placed))
                Files.copy(thumbnail, BlueprintIO.sidecarFor(placed.toFile()).toPath());
            Path folder = root.resolve(stage.getFileName().toString().replace(".unpack-", "drop-"));
            Files.move(stage, folder);
            return folder.resolve(stage.relativize(placed));
        } finally {
            clearStage(stage);
        }
    }

    public static String unpack(Path directory, Path archive) throws IOException {
        Path root = directory.toRealPath();
        Path folder = Files.createDirectories(root.resolve("import"));
        if (Files.isSymbolicLink(folder) || !archive.toRealPath().getParent().equals(folder))
            throw new IOException("Invalid folder");
        Path stage = Files.createTempDirectory(folder, ".unpack-");
        try {
            try (ZipInputStream zip =
                    new ZipInputStream(Files.newInputStream(archive), java.nio.charset.Charset.forName("IBM866"))) {
                extract(stage, zip);
            }
            Path target = root.resolve(stage.getFileName().toString().replace(".unpack-", "pack-"));
            Files.move(stage, target);
            return target.getFileName().toString();
        } finally {
            clearStage(stage);
        }
    }

    private static void clearStage(Path stage) throws IOException {
        if (Files.exists(stage)) {
            try (var paths = Files.walk(stage)) {
                for (Path path :
                        paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))
                    Files.deleteIfExists(path);
            }
        }
    }

    private static void extract(Path stage, ZipInputStream zip) throws IOException {
        long remaining = LIMIT;
        int count = 0;
        boolean present = false;
        for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
            if (++count > MAX_FILES) throw new IOException("Too many files");
            if (entry.isDirectory()) {
                if (zip.read() != -1) throw new IOException("Invalid directory");
                continue;
            }
            Path path = checked(stage, entry.getName());
            Files.createDirectories(path.getParent());
            try (OutputStream output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                remaining = transfer(zip, output, remaining);
            }
            if (BlueprintIO.isBlueprint(entry.getName())) {
                BlueprintIO.checkImport(path.toFile());
                present = true;
            }
        }
        if (!present) throw new IOException("Empty pack");
    }
}

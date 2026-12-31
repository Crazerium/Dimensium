/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

/** Only the server serializes and reads tile data. The blueprint transports an opaque server-authenticated archive. */
public final class TileArchive {

    public static final int MAX_BYTES = 64 * 1024 * 1024;
    public static final int MAX_TILES = 131072;
    public static final int PALETTE_BYTES = 16 * 1024 * 1024;
    static final int MAX_PAYLOAD = 96 * 1024 * 1024;
    // Allow room for entry headers and the extra accounting Forge charges for each tag.
    public static final long READ_BUDGET = 192L * 1024 * 1024;
    private static final String ALGORITHM = "HmacSHA256";

    private TileArchive() {}

    static byte[] key() throws IOException {
        Path path = MinecraftServer.getServer()
                .getFile("dimensium/tile-archive.key")
                .toPath();
        if (!Files.exists(path)) {
            Files.createDirectories(path.getParent());
            byte[] generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            Files.write(path, generated, StandardOpenOption.CREATE_NEW);
            return generated;
        }
        byte[] key = Files.readAllBytes(path);
        if (key.length != 32) throw new IOException("Invalid tile archive key");
        return key;
    }

    private static byte[] authenticate(byte[] key, byte[] data, int length) throws IOException {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            mac.update(data, 0, length);
            return mac.doFinal();
        } catch (GeneralSecurityException ex) {
            throw new IOException("Cannot authenticate tile archive", ex);
        }
    }

    static byte[] seal(NBTTagCompound tag, byte[] key) throws IOException {
        byte[] archive = sealIfFits(tag, key);
        if (archive == null) throw new IOException("Tile archive too large");
        return archive;
    }

    static byte[] sealIfFits(NBTTagCompound tag, byte[] key) throws IOException {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(tag, stream);
        byte[] data = stream.toByteArray();
        if (data.length > MAX_BYTES - 32) return null;
        byte[] sealed = Arrays.copyOf(data, data.length + 32);
        System.arraycopy(authenticate(key, data, data.length), 0, sealed, data.length, 32);
        return sealed;
    }

    static NBTTagCompound open(byte[] data, byte[] key) throws IOException {
        return open(data, key, new NBTSizeTracker(READ_BUDGET));
    }

    static NBTTagCompound open(byte[] data, byte[] key, NBTSizeTracker budget) throws IOException {
        int length = data.length - 32;
        if (length <= 0
                || data.length > MAX_BYTES
                || !MessageDigest.isEqual(
                        Arrays.copyOfRange(data, length, data.length), authenticate(key, data, length)))
            throw new IOException("Tile archive is damaged or from another server");
        return readBody(data, budget);
    }

    /** Preview decoding is client-only. The server calls this only after signature verification. */
    static NBTTagCompound readBody(byte[] data) throws IOException {
        return readBody(data, new NBTSizeTracker(READ_BUDGET));
    }

    static NBTTagCompound readBody(byte[] data, NBTSizeTracker budget) throws IOException {
        if (data.length <= 32 || data.length > MAX_BYTES) throw new IOException("Invalid tile archive length");
        try (var body = new DataInputStream(
                new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(data, 0, data.length - 32))))) {
            return CompressedStreamTools.func_152456_a(body, budget);
        }
    }
}

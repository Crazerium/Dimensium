/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

/** Only the server serializes and reads tile data. The blueprint transports an opaque server-authenticated archive. */
public final class TileArchive {

    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int MAX_TILES = 16384;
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
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(tag, stream);
        byte[] data = stream.toByteArray();
        if (data.length > MAX_BYTES - 32) throw new IOException("Tile archive too large");
        stream.write(authenticate(key, data, data.length));
        return stream.toByteArray();
    }

    static NBTTagCompound open(byte[] data, byte[] key) throws IOException {
        int length = data.length - 32;
        if (length <= 0
                || data.length > MAX_BYTES
                || !MessageDigest.isEqual(
                        Arrays.copyOfRange(data, length, data.length), authenticate(key, data, length)))
            throw new IOException("Tile archive is damaged or from another server");
        return CompressedStreamTools.readCompressed(new ByteArrayInputStream(data, 0, length));
    }
}

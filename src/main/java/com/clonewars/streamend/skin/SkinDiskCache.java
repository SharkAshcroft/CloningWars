package com.clonewars.streamend.skin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Best-effort on-disk cache of downloaded skin PNGs, keyed by a hash of the URL (so file names can never escape the
 * folder). Every file is re-checked as a real 64x64/64x32 PNG on read and write. A stale file is still returned when
 * the caller asks for it, which keeps skins available during a provider outage or offline. All I/O errors are swallowed:
 * a broken cache must never break a clone.
 */
public final class SkinDiskCache {
    public static final int MAX_FILE_BYTES = 65_536;

    private final Path directory;
    private final int maxFiles;
    private final Duration maxAge;

    public SkinDiskCache(Path directory, int maxFiles, Duration maxAge) {
        this.directory = directory;
        this.maxFiles = maxFiles;
        this.maxAge = maxAge;
    }

    public static String fileName(String url) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(url.getBytes(StandardCharsets.UTF_8))) + ".png";
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url.hashCode()) + Integer.toHexString(url.length()) + ".png";
        }
    }

    /** @param allowStale return files older than the maximum age too (used when the network fails) */
    public Optional<byte[]> read(String url, boolean allowStale) {
        Path file = directory.resolve(fileName(url));
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE_BYTES) {
                return Optional.empty();
            }
            long age = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis();
            if (!allowStale && age > maxAge.toMillis()) {
                return Optional.empty();
            }
            byte[] data = Files.readAllBytes(file);
            if (PngInfo.read(data).filter(PngInfo::isSkinSized).isEmpty()) {
                Files.deleteIfExists(file);       // corrupted or tampered with
                return Optional.empty();
            }
            return Optional.of(data);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    public void write(String url, byte[] png) {
        if (png == null || png.length > MAX_FILE_BYTES || PngInfo.read(png).filter(PngInfo::isSkinSized).isEmpty()) {
            return;
        }
        try {
            Files.createDirectories(directory);
            Path target = directory.resolve(fileName(url));
            Path temp = Files.createTempFile(directory, "skin", ".tmp");
            Files.write(temp, png);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            Files.setLastModifiedTime(target, FileTime.fromMillis(System.currentTimeMillis()));
            prune();
        } catch (IOException | RuntimeException e) {
            // best effort
        }
    }

    private void prune() throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "*.png")) {
            stream.forEach(files::add);
        }
        if (files.size() <= maxFiles) {
            return;
        }
        files.sort(Comparator.comparingLong(p -> {
            try {
                return Files.getLastModifiedTime(p).toMillis();
            } catch (IOException e) {
                return 0L;
            }
        }));
        for (int i = 0; i < files.size() - maxFiles; i++) {
            Files.deleteIfExists(files.get(i));
        }
    }
}

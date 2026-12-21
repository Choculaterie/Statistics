package com.choculaterie.statistics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import static com.choculaterie.statistics.Statistics.*;

final class Icons {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int MAX_SIZE = 256 * 1024;
    private static Set<String> sent;

    private Icons() {
    }

    private static Path folder() {
        return directory.resolve("icons");
    }

    private static synchronized Set<String> sent() {
        if (sent == null) {
            sent = new HashSet<>();
            try {
                sent.addAll(Files.readAllLines(folder().resolve("sent.txt")));
            } catch (Exception ignored) {
            }
        }
        return sent;
    }

    static String remember(Path file) {
        try {
            return Files.isRegularFile(file) && Files.size(file) <= MAX_SIZE ? remember(Files.readAllBytes(file)) : null;
        } catch (Exception e) {
            return null;
        }
    }

    static synchronized String remember(byte[] png) {
        if (png == null || png.length > MAX_SIZE || png.length < PNG.length) return null;
        for (int i = 0; i < PNG.length; i++) if (png[i] != PNG[i]) return null;
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png));
            if (!sent().contains(hash)) {
                Path pending = folder().resolve("pending");
                Files.createDirectories(pending);
                Path file = pending.resolve(hash + ".png");
                if (!Files.exists(file)) Files.write(file, png);
            }
            return hash;
        } catch (Exception e) {
            return null;
        }
    }

    static synchronized List<Path> pending() {
        try (var files = Files.list(folder().resolve("pending"))) {
            return files.filter(f -> f.getFileName().toString().matches("[0-9a-f]{64}\\.png")).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    static synchronized void uploaded(Path file) {
        String hash = file.getFileName().toString().substring(0, 64);
        try {
            if (sent().add(hash))
                Files.writeString(folder().resolve("sent.txt"), hash + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Files.deleteIfExists(file);
        } catch (Exception ignored) {
        }
    }
}

package com.choculaterie.statistics;

import com.google.gson.*;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.*;
import static com.choculaterie.statistics.Statistics.*;

final class Account {
    private static final String API = "https://api.choculaterie.com/api/";
    private static final String FLOW = "Statistics/connection";
    private static final HttpClient client = HttpClient.newHttpClient();
    private static String key, queued;
    private static int generation;
    static boolean linking, uploading, validating;
    static String authUrl;
    static String status = "Not linked";
    static volatile String username = "", pictureUrl = "";
    static volatile boolean profileKnown;

    private record Snapshot(String updated, History data) {}
    private static Map<String, Snapshot> snapshots = Map.of();

    static Map<String, History.Place> locations() {
        return history.combined(snapshots.values().stream().map(Snapshot::data).toList());
    }

    private static CompletableFuture<Map<String, Snapshot>> download(String credential) {
        var previous = snapshots;
        String local = history.device;
        return fetch(request("Statistics").header("X-Statistics-Key", credential)).thenCompose(json -> {
            profile(json);
            Map<String, Snapshot> next = new ConcurrentHashMap<>();
            CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
            for (JsonElement entry : json.getAsJsonArray("devices")) {
                var info = entry.getAsJsonObject();
                String id = UUID.fromString(info.get("device").getAsString()).toString();
                if (local.equals(id) || history.retired.contains(id)) continue;
                String updated = info.get("updatedUtc").getAsString();
                var existing = previous.get(id);
                if (existing != null && updated.equals(existing.updated())) {
                    next.put(id, existing);
                    continue;
                }
                chain = chain.thenCompose(unused ->
                    fetch(request("Statistics/" + id).header("X-Statistics-Key", credential)).thenAccept(body -> {
                        History remote = JSON.fromJson(body, History.class);
                        if (!id.equals(remote.device) || remote.places == null ||
                            remote.places.values().stream().anyMatch(p -> p == null || p.name == null ||
                                p.days == null || p.modes == null || p.dimensions == null || p.stats == null))
                            throw new IllegalArgumentException();
                        next.put(id, new Snapshot(updated, remote));
                    }));
            }
            return chain.thenApply(unused -> next);
        });
    }

    static boolean linked() { return key != null; }

    private static void profile(JsonObject json) {
        username = json.has("username") && !json.get("username").isJsonNull() ? json.get("username").getAsString() : "";
        pictureUrl = json.has("profilePictureUrl") && !json.get("profilePictureUrl").isJsonNull()
            ? json.get("profilePictureUrl").getAsString() : "";
        profileKnown = true;
    }

    static void refreshProfile() {
        String credential = key;
        if (credential == null) return;
        fetch(request("Statistics").header("X-Statistics-Key", credential))
            .thenAccept(Account::profile)
            .exceptionally(error -> {
                profileKnown = true;
                return null;
            });
    }

    static void load() {
        try {
            Files.deleteIfExists(directory.resolve("account.key"));
            String saved = Files.readString(directory.resolve("statistics.key")).trim();
            if (saved.matches("[0-9A-F]{64}")) {
                key = saved;
                status = "Account linked";
            }
        } catch (java.io.IOException ignored) {}
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(API + path)).timeout(Duration.ofSeconds(15));
    }

    private static CompletableFuture<JsonObject> fetch(HttpRequest.Builder builder) {
        return client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
            .thenApply(response -> {
                if (response.statusCode() != 200) throw new IllegalStateException();
                return JsonParser.parseString(response.body()).getAsJsonObject();
            });
    }

    static void toggle() {
        int attempt = ++generation;
        authUrl = null;
        validating = false;
        if (linked() || linking) {
            if (key != null) {
                client.sendAsync(request(FLOW).header("X-Statistics-Key", key).DELETE().build(),
                    HttpResponse.BodyHandlers.discarding()).whenCompleteAsync((res, err) -> {
                        if (generation == attempt && (err != null || res.statusCode() != 204))
                            status = "Offline. Unlinked on this device.";
                    }, Minecraft.getInstance());
            }
            try {
                Files.deleteIfExists(directory.resolve("statistics.key"));
                key = queued = null;
                username = pictureUrl = "";
                profileKnown = false;
                snapshots = Map.of();
                revision++;
                linking = uploading = false;
                status = "Not linked";
            } catch (Exception e) { status = "Could not remove saved login"; }
            return;
        }
        linking = true;
        status = "Opening browser…";
        fetch(request(FLOW).POST(HttpRequest.BodyPublishers.noBody()))
            .thenAcceptAsync(json -> {
                if (attempt != generation) return;
                String id = json.get("flowId").getAsString();
                String token = json.get("token").getAsString();
                authUrl = "https://choculaterie.com/statistics/authorize/" + UUID.fromString(id);
                try { Blaze3D.openUri(URI.create(authUrl)); }
                catch (Exception ignored) {}
                status = "Waiting for approval...";
                poll(attempt, id, token, 150);
            }, Minecraft.getInstance()).exceptionally(error -> failed(attempt));
    }

    private static Void failed(int attempt) {
        Minecraft.getInstance().execute(() -> {
            if (attempt == generation) {
                linking = false;
                status = "Login failed or expired. Try again.";
            }
        });
        return null;
    }

    private static void poll(int attempt, String id, String token, int left) {
        CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS, Minecraft.getInstance()).execute(() -> {
            if (generation != attempt) return;
            if (left == 0) { failed(attempt); return; }
            fetch(request(FLOW + "/" + id).header("X-Statistics-Key", token))
                .thenAcceptAsync(json -> {
                    if (generation != attempt) return;
                    if (json.has("cancelled") && json.get("cancelled").getAsBoolean()) {
                        linking = false;
                        authUrl = null;
                        status = "Access denied";
                        return;
                    }
                    if (json.get("approved").getAsBoolean()) {
                        remember(token);
                        return;
                    }
                    poll(attempt, id, token, left - 1);
                }, Minecraft.getInstance()).exceptionally(error -> failed(attempt));
        });
    }

    static void applyManualKey(String input) {
        if (linked() || validating) return;
        String value = input.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("[0-9A-F]{64}")) {
            status = "Invalid statistics key";
            return;
        }
        int attempt = generation;
        validating = true;
        status = "Checking statistics key...";
        fetch(request("Statistics").header("X-Statistics-Key", value))
            .whenCompleteAsync((info, error) -> {
                if (attempt != generation) return;
                validating = false;
                if (error != null || !info.has("devices")) {
                    status = "Could not verify statistics key";
                    return;
                }
                remember(value);
            }, Minecraft.getInstance());
    }

    private static void remember(String value) {
        generation++;
        validating = false;
        authUrl = null;
        linking = false;
        try {
            if (!value.matches("[0-9A-F]{64}")) throw new IllegalArgumentException();
            Path file = directory.resolve("statistics.key");
            if (Files.getFileStore(directory).supportsFileAttributeView("posix"))
                Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(file, value);
            key = value;
            status = "Linked";
            save();
        } catch (Exception e) { status = "Could not save login"; }
    }

    static void upload(String data) {
        if (!linked()) return;
        if (uploading) { queued = data; return; }
        int attempt = generation;
        uploading = true;
        SyncIndicator.started();
        status = "Syncing…";
        String credential = key;
        sendIcons(credential).thenCompose(unused -> client.sendAsync(request("Statistics/" + history.device)
            .header("X-Statistics-Key", credential).header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(data)).build(), HttpResponse.BodyHandlers.discarding()))
            .whenCompleteAsync((response, error) -> {
                if (attempt != generation) return;
                if (error != null || response.statusCode() != 204) {
                    if (error == null && response.statusCode() == 401) {
                        key = queued = null;
                        snapshots = Map.of();
                        revision++;
                        try { Files.deleteIfExists(directory.resolve("statistics.key")); }
                        catch (java.io.IOException ignored) {}
                        complete("Account disconnected");
                        return;
                    }
                    complete(error != null ? "Offline. Saved locally." : switch (response.statusCode()) {
                        case 403 -> "Access denied";
                        default -> "Sync failed (" + response.statusCode() + ")";
                    });
                    return;
                }
                download(key).whenCompleteAsync((result, failure) -> {
                    if (attempt != generation) return;
                    if (failure != null) {
                        complete("Could not load other devices");
                        return;
                    }
                    snapshots = result;
                    revision++;
                    complete("Synced");
                }, Minecraft.getInstance());
            }, Minecraft.getInstance());
    }

    private static CompletableFuture<Void> sendIcons(String credential) {
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (Path file : Icons.pending()) {
            chain = chain.thenCompose(unused -> {
                byte[] png;
                try {
                    png = Files.readAllBytes(file);
                } catch (java.io.IOException e) {
                    return CompletableFuture.<Void>completedFuture(null);
                }
                String hash = file.getFileName().toString().substring(0, 64);
                return client.sendAsync(request("Statistics/icons/" + hash).header("X-Statistics-Key", credential)
                    .header("Content-Type", "image/png").PUT(HttpRequest.BodyPublishers.ofByteArray(png)).build(),
                    HttpResponse.BodyHandlers.discarding()).<Void>thenApply(response -> {
                        if (response.statusCode() == 204) Icons.uploaded(file);
                        return null;
                    }).exceptionally(e -> null);
            });
        }
        return chain;
    }

    private static void complete(String message) {
        uploading = false;
        status = message;
        String next = queued;
        queued = null;
        if (next != null) upload(next);
    }
}

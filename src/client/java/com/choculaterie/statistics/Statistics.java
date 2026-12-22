package com.choculaterie.statistics;

import com.google.gson.Gson;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.stats.*;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class Statistics implements ClientModInitializer {
    static final Gson JSON = new Gson();
    static History history = new History();
    static History.Place active;
    static Path directory;
    static String warning = "";
    private static boolean writable = true;
    private static long previous, checkpoint;
    private static int ticks;
    static int revision;
    private static final java.util.Map<Stat<?>, Integer> pending = new java.util.HashMap<>();

    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof net.minecraft.client.gui.screens.TitleScreen title) TitleShortcut.install(title);
        });
        SyncIndicator.register();
        var open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.statistics.open",
            InputConstants.KEY_K, KeyMapping.Category.MISC));
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            directory = FabricLoader.getInstance().getConfigDir().resolve("statistics");
            try {
                Files.createDirectories(directory);
                Path file = directory.resolve("history.json");
                if (Files.exists(file)) history = read(file);
                migrateProfiles(Files.exists(file));
                Account.load();
                Prefs.load();
                LocalWorlds.refresh();
            } catch (Exception e) {
                writable = false;
                warning = "Cannot read history. Saving disabled.";
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            tick(mc);
            while (open.consumeClick()) {
                if (mc.gui.screen() == null) mc.gui.setScreen(new Dashboard(null));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> finish());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> finish());
    }

    private static History read(Path file) throws java.io.IOException {
        History saved = JSON.fromJson(Files.readString(file), History.class);
        if (saved == null || saved.device == null || saved.places == null || saved.places.containsValue(null))
            throw new IllegalArgumentException();
        if (saved.retired == null) saved.retired = new java.util.ArrayList<>();
        return saved;
    }

    private static void migrateProfiles(boolean hadShared) throws java.io.IOException {
        java.util.List<Path> old;
        try (var list = Files.list(directory)) {
            old = list.filter(Files::isDirectory).filter(d -> d.getFileName().toString()
                .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")).toList();
        }
        if (old.isEmpty()) return;
        record Found(Path dir, History history, long modified, boolean key) {}
        java.util.List<Found> found = new java.util.ArrayList<>();
        for (Path dir : old) {
            Path file = dir.resolve("history.json");
            if (!Files.exists(file)) continue;
            found.add(new Found(dir, read(file), Files.getLastModifiedTime(file).toMillis(),
                Files.exists(dir.resolve("statistics.key"))));
        }
        found.sort(java.util.Comparator.comparing(Found::key).thenComparingLong(Found::modified).reversed());
        if (!hadShared && !found.isEmpty()) {
            History base = new History();
            base.device = found.getFirst().history().device;
            history = base;
        }
        for (Found f : found) history.absorb(f.history());
        Path key = directory.resolve("statistics.key");
        if (!Files.exists(key)) {
            for (Found f : found) if (f.key()) {
                Files.copy(f.dir().resolve("statistics.key"), key);
                break;
            }
        }
        Path archive = directory.resolve("old-profiles");
        Files.createDirectories(archive);
        String data = JSON.toJson(history);
        Files.writeString(directory.resolve("history.json"), data);
        for (Path dir : old) Files.move(dir, archive.resolve(dir.getFileName()));
    }

    static String soloId(String folder, long seed) {
        return UUID.nameUUIDFromBytes(("solo:" + folder + ":" + seed).getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String serverId(String ip) {
        return UUID.nameUUIDFromBytes(("server:" + ip.toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String legacySoloId(String folder) {
        return UUID.nameUUIDFromBytes(("solo:" + folder).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.getConnection() == null) return;
        long now = System.currentTimeMillis();
        if (active == null) {
            var local = mc.getSingleplayerServer();
            var remote = mc.getCurrentServer();
            if (local == null && remote == null) return;
            String folder = local != null ? String.valueOf(local.getWorldPath(LevelResource.ROOT).normalize().getFileName()) : null;
            String location = local != null ? soloId(folder, local.overworld().getSeed()) : serverId(remote.ip);
            if (local != null) {
                var legacy = history.places.remove(legacySoloId(folder));
                if (legacy != null) history.places.merge(location, legacy, History::merge);
            }
            String name = local != null ? local.getWorldData().getLevelName() : remote.name;
            if (local == null && (name.equalsIgnoreCase(remote.ip) || name.isBlank() || name.equals("Minecraft Server")))
                name = "Server " + location.substring(0, 6);
            active = history.join(location,
                name, local != null, now);
            String icon = local != null ? Icons.remember(local.getWorldPath(LevelResource.ROOT).resolve("icon.png"))
                : Icons.remember(remote.getIconBytes());
            if (icon != null) active.icon = icon;
            previous = checkpoint = now;
            ticks = 0;
            pending.forEach(Statistics::record);
            if (!pending.isEmpty()) Tracker.totals(active);
            pending.clear();
        }
        long elapsed = now - previous;
        previous = active.last = now;
        boolean counted = !mc.isPaused() && elapsed > 0 && elapsed < 5000 && mc.gameMode != null;
        if (counted)
            active.play(elapsed, mc.level.dimension().identifier().getPath(), mc.gameMode.getPlayerMode().getName());
        Tracker.tick(mc, active, elapsed, counted);
        if (ticks++ % 1200 == 0) request(mc);
        if (now - checkpoint >= 30000) {
            checkpoint = now;
            save();
        }
    }

    static void request(Minecraft mc) {
        if (mc.getConnection() != null)
            mc.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
    }

    public static void capture(ClientboundAwardStatsPacket packet) {
        if (active == null) pending.putAll(packet.stats());
        else {
            packet.stats().forEach(Statistics::record);
            Tracker.totals(active);
        }
        revision++;
    }

    private static void record(Stat<?> stat, int value) {
        String key = stat.getName();
        active.stats.put(key, new History.Counter(value, stat.format(value)));
        if (key.equals(History.PLAY_TIME)) active.statsTime = active.time;
    }

    private static void finish() {
        pending.clear();
        if (active == null) return;
        active = null;
        save();
        LocalWorlds.refresh();
    }

    static void save() {
        if (!writable) return;
        try {
            String data = JSON.toJson(history);
            Path temp = Files.createTempFile(directory, "stats", ".tmp");
            Files.writeString(temp, data);
            Files.move(temp, directory.resolve("history.json"), StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
            warning = "";
            Account.upload(data);
        } catch (Exception e) {
            warning = "History save failed. Check config folder.";
        }
    }
}

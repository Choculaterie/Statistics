package com.choculaterie.statistics;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import static com.choculaterie.statistics.Statistics.*;

final class LocalWorlds {
    private record World(String id, String name, String icon, long lastPlayed, Map<String, Map<String, Integer>> raw) {}
    private record Scan(List<World> worlds, Map<String, String> servers) {}

    private static final AtomicBoolean running = new AtomicBoolean();

    private LocalWorlds() {
    }

    static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getUser() == null || !running.compareAndSet(false, true)) return;
        Path saves = mc.gameDirectory.toPath().resolve("saves");
        String uuid = mc.getUser().getProfileId().toString();
        CompletableFuture.supplyAsync(() -> new Scan(scan(saves, uuid), servers(mc))).whenCompleteAsync((found, error) -> {
            running.set(false);
            if (found != null) apply(found.worlds(), found.servers());
        }, mc);
    }

    private static Map<String, String> servers(Minecraft mc) {
        Map<String, String> icons = new HashMap<>();
        try {
            ServerList list = new ServerList(mc);
            list.load();
            for (int i = 0; i < list.size(); i++) {
                ServerData server = list.get(i);
                String icon = Icons.remember(server.getIconBytes());
                if (icon != null) icons.put(serverId(server.ip), icon);
            }
        } catch (Exception ignored) {
        }
        return icons;
    }

    private static List<World> scan(Path saves, String uuid) {
        List<World> worlds = new ArrayList<>();
        if (!Files.isDirectory(saves)) return worlds;
        try (var dirs = Files.list(saves)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                try {
                    World world = read(dir, uuid);
                    if (world != null) worlds.add(world);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return worlds;
    }

    private static World read(Path dir, String uuid) throws Exception {
        Path levelFile = dir.resolve("level.dat");
        Path statsFile = dir.resolve("players/stats/" + uuid + ".json");
        if (!Files.exists(statsFile)) statsFile = dir.resolve("stats/" + uuid + ".json");
        if (!Files.exists(levelFile) || !Files.exists(statsFile)) return null;
        CompoundTag level = NbtIo.readCompressed(levelFile, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("Data");
        Optional<Long> seed = Optional.empty();
        Path genFile = dir.resolve("data/minecraft/world_gen_settings.dat");
        if (Files.exists(genFile))
            seed = NbtIo.readCompressed(genFile, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data").getLong("seed");
        if (seed.isEmpty()) seed = level.getCompoundOrEmpty("WorldGenSettings").getLong("seed");
        if (seed.isEmpty()) return null;
        String folder = dir.getFileName().toString();
        Map<String, Map<String, Integer>> raw = new LinkedHashMap<>();
        JsonObject root = JsonParser.parseString(Files.readString(statsFile)).getAsJsonObject();
        if (root.has("stats") && root.get("stats").isJsonObject()) {
            for (Map.Entry<String, JsonElement> type : root.getAsJsonObject("stats").entrySet()) {
                if (!type.getValue().isJsonObject()) continue;
                Map<String, Integer> values = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> value : type.getValue().getAsJsonObject().entrySet()) {
                    if (value.getValue().isJsonPrimitive()) values.put(value.getKey(), value.getValue().getAsInt());
                }
                raw.put(type.getKey(), values);
            }
        }
        return new World(soloId(folder, seed.get()), level.getStringOr("LevelName", folder), Icons.remember(dir.resolve("icon.png")),
            level.getLongOr("LastPlayed", 0L), raw);
    }

    private static void apply(List<World> worlds, Map<String, String> servers) {
        String activeId = active == null ? null : history.places.entrySet().stream()
            .filter(e -> e.getValue() == active).map(Map.Entry::getKey).findFirst().orElse(null);
        boolean changed = false;
        for (World world : worlds) {
            if (world.id().equals(activeId)) continue;
            Map<String, History.Counter> stats = convert(world.raw());
            History.Place place = history.places.get(world.id());
            if (place == null) {
                place = new History.Place();
                place.name = world.name();
                place.solo = true;
                history.places.put(world.id(), place);
                changed = true;
            }
            if (world.icon() != null && !world.icon().equals(place.icon)) {
                place.icon = world.icon();
                changed = true;
            }
            if (world.lastPlayed() > place.last) {
                place.last = world.lastPlayed();
                changed = true;
            }
            if (!stats.isEmpty() && !stats.equals(place.stats)) {
                place.stats.clear();
                place.stats.putAll(stats);
                place.statsTime = place.time;
                Tracker.totals(place);
                changed = true;
            }
        }
        for (Map.Entry<String, String> server : servers.entrySet()) {
            History.Place place = history.places.get(server.getKey());
            if (place != null && !server.getValue().equals(place.icon)) {
                place.icon = server.getValue();
                changed = true;
            }
        }
        if (changed) {
            revision++;
            save();
        }
    }

    private static Map<String, History.Counter> convert(Map<String, Map<String, Integer>> raw) {
        Map<String, History.Counter> stats = new TreeMap<>();
        raw.forEach((typeId, values) -> {
            Identifier typeKey = Identifier.tryParse(typeId);
            StatType<?> type = typeKey == null ? null : BuiltInRegistries.STAT_TYPE.getValue(typeKey);
            if (type == null) return;
            values.forEach((valueId, count) -> {
                Stat<?> stat = statOf(type, valueId);
                if (stat != null) stats.put(stat.getName(), new History.Counter(count, stat.format(count)));
            });
        });
        return stats;
    }

    private static <T> Stat<T> statOf(StatType<T> type, String valueId) {
        Identifier key = Identifier.tryParse(valueId);
        Registry<T> registry = type.getRegistry();
        if (key == null || !registry.containsKey(key)) return null;
        T value = registry.getValue(key);
        return value == null ? null : type.get(value);
    }
}

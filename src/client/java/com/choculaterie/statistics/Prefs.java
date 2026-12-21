package com.choculaterie.statistics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import static com.choculaterie.statistics.Statistics.*;

final class Prefs {
    static boolean syncMessage = true;
    static boolean solidBackground;

    private Prefs() {
    }

    private static Path file() {
        return directory.resolve("settings.json");
    }

    static void load() {
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            if (json.has("syncMessage")) syncMessage = json.get("syncMessage").getAsBoolean();
            if (json.has("solidBackground")) solidBackground = json.get("solidBackground").getAsBoolean();
        } catch (Exception ignored) {
        }
    }

    static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("syncMessage", syncMessage);
        json.addProperty("solidBackground", solidBackground);
        try {
            Files.writeString(file(), json.toString());
        } catch (Exception ignored) {
        }
    }
}

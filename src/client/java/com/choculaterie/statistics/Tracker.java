package com.choculaterie.statistics;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;
import java.util.Set;
import static com.choculaterie.statistics.Statistics.*;

public final class Tracker {
    private static final long AFK_AFTER = 5 * 60 * 1000L;
    private static final double MAX_STEP = 10;
    private static final Set<String> PRIVATE = Set.of("msg", "tell", "w", "whisper", "m", "r", "reply", "dm", "pm");

    private static History.Place place;
    private static String dimension;
    private static Vec3 position;
    private static double mouseX, mouseY;
    private static long lastInput;
    private static boolean attacking, using, flying;
    private static double flight;
    private static final double[] speeds = new double[20];
    private static int ticks;

    private Tracker() {
    }

    static void tick(Minecraft mc, History.Place current, long elapsed, boolean counted) {
        LocalPlayer player = mc.player;
        long now = System.currentTimeMillis();
        if (current != place) {
            place = current;
            dimension = null;
            position = null;
            flying = false;
            lastInput = now;
        }
        if (input(mc)) lastInput = now;
        if (counted) {
            if (now - lastInput >= AFK_AFTER) add("afk", elapsed);
            if (player.isAlive()) place.life += elapsed;
        }

        String dim = mc.level.dimension().identifier().getPath();
        Vec3 pos = player.position();
        if (dimension != null && !dimension.equals(dim)) add("dimension_changes", 1);
        double step = position != null && dim.equals(dimension) ? pos.distanceTo(position) : 0;
        if (step > MAX_STEP) step = 0;
        if (step > 0) add("distance." + dim, Math.round(step * 100));
        dimension = dim;
        position = pos;

        high("y_max", (long) Math.floor(pos.y));
        low("y_min", (long) Math.floor(pos.y));
        double scale = dim.equals("the_nether") ? 8 : 1;
        high("farthest", Math.round(Math.hypot(pos.x, pos.z) * scale));
        high("xp_level", player.experienceLevel);

        if (player.isFallFlying()) {
            if (!flying) {
                flying = true;
                flight = 0;
                java.util.Arrays.fill(speeds, 0);
            }
            flight += step;
            speeds[ticks % speeds.length] = step;
            double second = 0;
            for (double s : speeds) second += s;
            high("elytra_speed", Math.round(second * 10));
            high("elytra_distance", Math.round(flight));
        } else {
            flying = false;
        }

        boolean screen = mc.gui.screen() != null;
        boolean attack = !screen && mc.options.keyAttack.isDown();
        boolean use = !screen && mc.options.keyUse.isDown();
        if (attack && !attacking) add("clicks.left", 1);
        if (use && !using) add("clicks.right", 1);
        attacking = attack;
        using = use;

        if (ticks % 40 == 0 && mc.getConnection() != null) {
            var self = player.getUUID();
            for (var info : mc.getConnection().getOnlinePlayers()) {
                var id = info.getProfile().id();
                if (!id.equals(self)) place.met.add(id.toString());
            }
        }
        if (ticks % 100 == 0) advancements(mc);
        ticks++;
    }

    private static boolean input(Minecraft mc) {
        double x = mc.mouseHandler.getScaledXPos(mc.getWindow()) + mc.player.getYRot();
        double y = mc.mouseHandler.getScaledYPos(mc.getWindow()) + mc.player.getXRot();
        boolean moved = x != mouseX || y != mouseY;
        mouseX = x;
        mouseY = y;
        if (moved) return true;
        for (KeyMapping key : mc.options.keyMappings) if (key.isDown()) return true;
        return false;
    }

    private static void advancements(Minecraft mc) {
        if (mc.getConnection() == null) return;
        long done = mc.getConnection().getAdvancements().progress().entrySet().stream()
            .filter(e -> e.getKey().value().display().isPresent() && e.getValue().isDone()).count();
        high("advancements", done);
    }

    private static void add(String key, long amount) {
        if (place != null) place.counts.merge(key, amount, Long::sum);
    }

    private static void high(String key, long value) {
        if (place != null) place.highs.merge(key, value, Math::max);
    }

    private static void low(String key, long value) {
        if (place != null) place.lows.merge(key, value, Math::min);
    }

    public static void sent(Packet<?> packet) {
        if (active == null) return;
        lastInput = System.currentTimeMillis();
        switch (packet) {
            case ServerboundChatPacket ignored -> add("chat", 1);
            case ServerboundChatCommandPacket p -> command(p.command());
            case ServerboundChatCommandSignedPacket p -> command(p.command());
            case ServerboundSignUpdatePacket ignored -> add("signs", 1);
            case ServerboundEditBookPacket p -> { if (p.title().isPresent()) add("books", 1); }
            default -> { }
        }
    }

    private static void command(String command) {
        String name = command.split(" ", 2)[0].toLowerCase(java.util.Locale.ROOT);
        add(PRIVATE.contains(name.substring(name.indexOf(':') + 1)) ? "private_messages" : "commands", 1);
    }

    public static void died(ClientboundPlayerCombatKillPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (active == null || mc.player == null || packet.playerId() != mc.player.getId()) return;
        place = active;
        high("longest_life", place.life);
        place.life = 0;
        Component message = packet.message();
        if (message.getContents() instanceof TranslatableContents text && text.getKey().startsWith("death.")
            && text.getArgs().length <= 1)
            add("deaths." + text.getKey().substring("death.".length()), 1);
    }

    public static void screenshot() {
        if (active != null) {
            place = active;
            add("screenshots", 1);
        }
    }

    static void totals(History.Place target) {
        long placed = 0, mined = 0, crafted = 0;
        for (var entry : target.stats.entrySet()) {
            String key = entry.getKey();
            long value = entry.getValue().raw();
            if (key.startsWith("minecraft.mined:")) mined += value;
            else if (key.startsWith("minecraft.crafted:")) crafted += value;
            else if (key.startsWith("minecraft.used:")) {
                Identifier id = Identifier.tryParse(key.substring("minecraft.used:".length()).replaceFirst("\\.", ":"));
                if (id != null && BuiltInRegistries.ITEM.getValue(id) instanceof BlockItem) placed += value;
            }
        }
        target.highs.put("total_placed", placed);
        target.highs.put("total_mined", mined);
        target.highs.put("total_crafted", crafted);
    }
}

package com.choculaterie.statistics;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import com.choculaterie.statistics.mixin.HudAccessor;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

public final class SyncIndicator {

    private static final Identifier ID = Identifier.fromNamespaceAndPath("statistics", "sync_indicator");
    private static final Component SYNCING_TEXT = Component.literal("Syncing statistics to Choculaterie");

    private static final float FADE_SPEED_FACTOR = 0.2F;
    private static final int PADDING_RIGHT = 5;
    private static final int PADDING_BOTTOM = 5;
    private static final int LINE_HEIGHT = 9;
    private static final int LINE_GAP = 4;

    private static float indicatorValue;
    private static float lastIndicatorValue;
    private static long showUntil;
    private static MethodHandle saveManager = findSaveManager();

    static void started() {
        showUntil = System.nanoTime() + 1_000_000_000L;
    }

    private SyncIndicator() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        HudElementRegistry.addLast(ID, context -> {
            if (!Prefs.syncMessage)
                return;
            if (indicatorValue <= 0.0F && lastIndicatorValue <= 0.0F)
                return;

            int alpha = Mth.floor(255.0F * Math.clamp(
                    Mth.lerp(context.deltaTracker().getRealtimeDeltaTicks(), lastIndicatorValue, indicatorValue),
                    0.0F, 1.0F));
            if (alpha <= 0)
                return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            if (font == null)
                return;

            int width = font.width(SYNCING_TEXT);
            int color = ARGB.color(alpha, -1);
            int x = context.guiWidth() - width - PADDING_RIGHT;
            int y = context.guiHeight() - LINE_HEIGHT - PADDING_BOTTOM - savingOffset(mc, context.deltaTracker().getRealtimeDeltaTicks());

            context.nextStratum();
            context.textWithBackdrop(font, SYNCING_TEXT, x, y, width, color);
        });
    }

    private static int savingOffset(Minecraft mc, float delta) {
        float shown = saveManagerVisibility(delta);
        if (mc.options.showAutosaveIndicator().get()) {
            HudAccessor hud = (HudAccessor) mc.gui.hud;
            shown += Math.clamp(Mth.lerp(delta, hud.statistics$lastAutosave(), hud.statistics$autosave()), 0.0F, 1.0F);
        }
        return Math.round(shown * (LINE_HEIGHT + LINE_GAP));
    }

    private static float saveManagerVisibility(float delta) {
        if (saveManager == null)
            return 0.0F;
        try {
            return (float) saveManager.invokeExact(delta);
        } catch (Throwable t) {
            saveManager = null;
            return 0.0F;
        }
    }

    private static MethodHandle findSaveManager() {
        if (!FabricLoader.getInstance().isModLoaded("savemanager"))
            return null;
        try {
            Class<?> type = Class.forName("com.choculaterie.sync.SyncIndicator");
            return MethodHandles.publicLookup().findStatic(type, "visibility", MethodType.methodType(float.class, float.class));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static void tick() {
        boolean syncing = Account.uploading || System.nanoTime() < showUntil;
        lastIndicatorValue = indicatorValue;
        indicatorValue = Mth.lerp(FADE_SPEED_FACTOR, indicatorValue, syncing ? 1.0F : 0.0F);
    }
}

package com.choculaterie.statistics;

import com.choculaterie.vanilib.gui.theme.UIDraw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class VanillaRows {
    private static final Identifier HEADER = Identifier.withDefaultNamespace("statistics/header");
    private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
    private static final Identifier SORT_UP = Identifier.withDefaultNamespace("statistics/sort_up");
    private static final Identifier SORT_DOWN = Identifier.withDefaultNamespace("statistics/sort_down");
    private static final Identifier[] ICONS = Breakdown.ITEMS.stream()
        .map(key -> Identifier.withDefaultNamespace("statistics/" + (key.equals("mined") ? "block_" : "item_") + key))
        .toArray(Identifier[]::new);

    private static int firstColumn() {
        return Items.DIRT.builtInRegistryHolder().areComponentsBound() ? 32 : 92;
    }

    static ItemStack stack(String name) {
        Identifier id = Identifier.tryParse(name.replaceFirst("\\.", ":"));
        if (id == null) return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.getOptional(id).filter(item -> item.builtInRegistryHolder().areComponentsBound())
            .map(item -> item.getDefaultInstance()).orElse(ItemStack.EMPTY);
    }

    static int headerAt(int left, int right, int top, double x, double y) {
        for (int i = 0; i < ICONS.length; i++) {
            if (HitBox.contains(center(left, right, i) - 9, top + 1, 18, 18, x, y)) return i;
        }
        return -1;
    }

    private static int center(int left, int right, int i) {
        return left + firstColumn() + (right - left - firstColumn()) * (2 * i + 1) / (2 * ICONS.length);
    }

    static void headers(GuiGraphicsExtractor g, int left, int right, int y, int xMouse, int yMouse,
                        int sort, boolean descending) {
        int hover = headerAt(left, right, y, xMouse, yMouse);
        for (int i = 0; i < ICONS.length; i++) {
            int x = center(left, right, i);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, i == hover ? SLOT : HEADER, x - 9, y + 1, 18, 18);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, ICONS[i], x - 9, y + 1, 18, 18);
            if (i == sort)
                g.blitSprite(RenderPipelines.GUI_TEXTURED, descending ? SORT_DOWN : SORT_UP, x - 27, y + 1, 18, 18);
            if (i == hover)
                g.setTooltipForNextFrame(Component.translatable("stat_type.minecraft." + Breakdown.ITEMS.get(i)), xMouse, yMouse);
        }
    }

    static void item(GuiGraphicsExtractor g, Font font, int left, int right, int y, int xMouse, int yMouse,
                     String name, ItemStack stack, int[] values, int color) {
        boolean showName;
        if (!stack.isEmpty()) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, HEADER, left + 6, y + 2, 18, 18);
            g.fakeItem(stack, left + 7, y + 3);
            showName = HitBox.contains(left + 6, y + 2, 18, 18, xMouse, yMouse);
        } else {
            String text = font.plainSubstrByWidth(name, firstColumn() - 6);
            UIDraw.text(g, text, left + 3, y + 7, color);
            showName = !text.equals(name) && HitBox.contains(left + 3, y + 7, font.width(text), 9, xMouse, yMouse);
        }
        if (showName) g.setTooltipForNextFrame(Component.literal(name), xMouse, yMouse);
        for (int i = 0; i < values.length; i++) {
            int x = center(left, right, i);
            String text = Integer.toString(values[i]);
            int limit = (right - left - firstColumn()) / values.length - 2;
            if (font.width(text) > limit) {
                String full = text;
                text = font.plainSubstrByWidth(text, limit - font.width("…")) + "…";
                if (HitBox.contains(x - font.width(text) / 2, y + 7, font.width(text), 9, xMouse, yMouse))
                    g.setTooltipForNextFrame(Component.literal(full), xMouse, yMouse);
            }
            UIDraw.text(g, text, x - font.width(text) / 2, y + 7, color);
        }
    }

    static void mob(GuiGraphicsExtractor g, Font font, int left, int right, int y, String name, int[] counts) {
        UIDraw.text(g, name, left + 5, y + 3, 0xffffffff);
        Component kills = counts[0] == 0 ? Component.translatable("stat_type.minecraft.killed.none", name)
            : Component.translatable("stat_type.minecraft.killed", counts[0], name);
        Component deaths = counts[1] == 0 ? Component.translatable("stat_type.minecraft.killed_by.none", name)
            : Component.translatable("stat_type.minecraft.killed_by", name, counts[1]);
        int width = right - left - 18;
        UIDraw.text(g, font.plainSubstrByWidth(kills.getString(), width), left + 14, y + 14,
            counts[0] == 0 ? 0xff909090 : 0xffdddddd);
        UIDraw.text(g, font.plainSubstrByWidth(deaths.getString(), width), left + 14, y + 24,
            counts[1] == 0 ? 0xff909090 : 0xffdddddd);
    }
}

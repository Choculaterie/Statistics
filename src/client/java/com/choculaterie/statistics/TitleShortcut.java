package com.choculaterie.statistics;

import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.FriendsButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Comparator;

final class TitleShortcut extends Button {
    private static final Identifier ICON = Identifier.fromNamespaceAndPath("statistics", "icon.png");

    private TitleShortcut(TitleScreen title, int x, int y) {
        super(x, y, 20, 20, Component.translatable("key.statistics.open"),
            button -> Minecraft.getInstance().gui.setScreen(new Dashboard(title)), DEFAULT_NARRATION);
        setTooltip(Tooltip.create(getMessage()));
    }

    static void install(TitleScreen title) {
        var widgets = Screens.getWidgets(title);
        var friends = widgets.stream().filter(FriendsButton.class::isInstance).findFirst().orElse(null);
        if (friends == null || widgets.stream().anyMatch(TitleShortcut.class::isInstance)) return;
        var row = widgets.stream().filter(w -> w == friends || w instanceof SpriteIconButton)
            .filter(w -> w.getY() == friends.getY() && w.getWidth() == 20)
            .sorted(Comparator.comparingInt(AbstractWidget::getX)).toList();
        if (row.size() != 3) return;
        int step = row.get(1).getX() - row.getFirst().getX();
        int start = title.width / 2 - (3 * step + 20) / 2;
        for (int i = 0; i < row.size(); i++) row.get(i).setX(start + step * i);
        widgets.add(new TitleShortcut(title, start + 3 * step, friends.getY()));
    }

    @Override protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int opacity = Math.round(getAlpha() * 255);
        g.blit(RenderPipelines.GUI_TEXTURED, ICON, getX(), getY(), 0, 0,
            getWidth(), getHeight(), getWidth(), getHeight(), (opacity << 24) | 0xffffff);
        if (isHoveredOrFocused()) {
            int highlight = (Math.round(getAlpha() * 48) << 24) | 0xffffff;
            g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), highlight);
        }
    }
}

package com.choculaterie.statistics.mixin;

import com.choculaterie.statistics.Dashboard;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
abstract class StatisticsScreenMixin {
    @Shadow public abstract Screen screen();

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen statistics$replace(Screen next) {
        return next instanceof StatsScreen ? new Dashboard(screen()) : next;
    }
}

package com.choculaterie.statistics.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudAccessor {
    @Accessor("autosaveIndicatorValue")
    float statistics$autosave();

    @Accessor("lastAutosaveIndicatorValue")
    float statistics$lastAutosave();
}

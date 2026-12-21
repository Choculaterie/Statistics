package com.choculaterie.statistics.mixin;

import com.choculaterie.statistics.Tracker;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.io.File;
import java.util.function.Consumer;

@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
    @Inject(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At("HEAD"))
    private static void statistics$screenshot(File directory, String name, RenderTarget target, int downscale, Consumer<Component> callback, CallbackInfo ci) {
        Tracker.screenshot();
    }
}

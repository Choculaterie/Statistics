package com.choculaterie.statistics.mixin;

import com.choculaterie.statistics.Tracker;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class SentMixin {
    @Inject(method = "send", at = @At("HEAD"))
    private void statistics$sent(Packet<?> packet, CallbackInfo ci) {
        Tracker.sent(packet);
    }
}

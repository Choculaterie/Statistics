package com.choculaterie.statistics.mixin;

import com.choculaterie.statistics.Statistics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import com.choculaterie.statistics.Tracker;
import net.minecraft.network.protocol.game.ClientboundAwardStatsPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class StatsMixin {
    @Inject(method = "handleAwardStats", at = @At("TAIL"))
    private void statistics$capture(ClientboundAwardStatsPacket packet, CallbackInfo ci) {
        Statistics.capture(packet);
    }

    @Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
    private void statistics$died(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
        Tracker.died(packet);
    }
}

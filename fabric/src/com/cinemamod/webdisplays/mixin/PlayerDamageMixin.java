package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.DisplaysClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class PlayerDamageMixin {
    // After vanilla dispatch, on the client thread. Absorption can leave health unchanged.
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void webdisplays$onDamage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && packet.entityId() == mc.player.getId())
            DisplaysClient.exitBrowser(mc);
    }
}

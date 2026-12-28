package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.DisplaysClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class WorldExitMixin {
    // Tear down on the game thread, before Minecraft drops queued work and
    // FastQuit lets the integrated server finish saving in the background.
    @Inject(method = {"disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", "clearClientLevel"},
            at = @At("HEAD"))
    private void webdisplays$closeWorld(CallbackInfo ci) {
        DisplaysClient.closeWorld();
    }
}

package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.WebDisplays;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Leave the body renderer in control when NEA can draw the map in-world.
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
abstract class FirstPersonCompatMixin {
    @Shadow public abstract void addAutoVanillaHandsItem(Item item);

    @Inject(method = "reloadAutoVanillaHandsSettings", at = @At("RETURN"), require = 0)
    private void webdisplays$useMapHands(CallbackInfo ci) {
        if (!hasWorldMaps()) addAutoVanillaHandsItem(WebDisplays.PAD);
    }

    @Unique
    private static boolean hasWorldMaps() {
        if (!FabricLoader.getInstance().isModLoaded("notenoughanimations")) return false;
        try {
            Class<?> base = Class.forName("dev.tr7zw.notenoughanimations.versionless.NEABaseMod");
            Object config = base.getField("config").get(null);
            return config != null && config.getClass().getField("enableInWorldMapRendering").getBoolean(config);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}

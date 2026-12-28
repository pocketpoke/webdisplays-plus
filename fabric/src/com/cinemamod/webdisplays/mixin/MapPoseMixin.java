package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.WebDisplays;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;

// Only NEA's two map pose selectors see a map. The real stack stays a tablet,
// with no map ID, saved map, cartography behavior or inventory ticking.
@Pseudo
@Mixin(targets = {
        "dev.tr7zw.notenoughanimations.animations.hands.MapHoldingAnimation",
        "dev.tr7zw.notenoughanimations.animations.held.MapAnimation"
}, remap = false)
abstract class MapPoseMixin {
    @Redirect(method = {"isValid", "applyAnimation"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;getItem()Lnet/minecraft/world/item/Item;"))
    private Item webdisplays$selectMapPose(ItemStack stack) {
        return stack.is(WebDisplays.PAD) ? Items.FILLED_MAP : stack.getItem();
    }
}

package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.MinePad;
import com.cinemamod.webdisplays.WebDisplays;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class MinePadHandMixin {
    // The ordinary two-handed map lies nearly flat when looking at the horizon.
    // Limit the tilt for video while keeping the arms and tablet in the same pose.
    @ModifyVariable(method = "renderTwoHandedMap", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float webdisplays$viewingAngle(float pitch, PoseStack poses, SubmitNodeCollector collector,
                                         int light, float originalPitch, float equip, float swing,
                                         PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands) {
        return hands.mainHandItem.is(WebDisplays.PAD) ? Math.max(35f, pitch) : pitch;
    }

    // Enter the vanilla map animation without putting fake map data on the stack.
    @Redirect(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;has(Lnet/minecraft/core/component/DataComponentType;)Z"))
    private boolean webdisplays$mapPose(ItemStack stack, DataComponentType<?> component) {
        return (component == DataComponents.MAP_ID && stack.is(WebDisplays.PAD)) || stack.has(component);
    }

    @Inject(method = "renderMap", at = @At("HEAD"), cancellable = true)
    private void webdisplays$tablet(PoseStack poses, SubmitNodeCollector collector, int light,
                                   ItemStack stack, boolean main, FirstPersonHandsAndItemsRenderState hands,
                                   CallbackInfo ci) {
        if (!stack.is(WebDisplays.PAD)) return;
        MinePad.render(poses, collector, main && hands.offHandItem.isEmpty(), main);
        ci.cancel();
    }
}

package com.cinemamod.webdisplays.mixin;

import com.cinemamod.webdisplays.MinePad;
import com.cinemamod.webdisplays.WebDisplays;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.tr7zw.notenoughanimations.util.MapRenderer", remap = false)
abstract class MapSurfaceMixin {
    // At this point NEA has applied the player, arm and map transforms, including handedness.
    @Inject(method = "renderFirstPersonMap", at = @At(value = "FIELD",
            target = "Lnet/minecraft/core/component/DataComponents;MAP_ID:Lnet/minecraft/core/component/DataComponentType;"),
            cancellable = true)
    private static void webdisplays$replacePaper(PoseStack poses, SubmitNodeCollector collector, int light,
                                                ItemStack stack, boolean oneHand, boolean left, CallbackInfo ci) {
        if (!stack.is(WebDisplays.PAD)) return;
        var player = Minecraft.getInstance().player;
        boolean local = player != null && (stack == player.getMainHandItem() || stack == player.getOffhandItem());
        poses.pushPose();
        // NEA's map space is centered at (64, 64), with Y pointing down.
        if (oneHand) {
            // Seat the lower bezel in the palm, including when the other hand is busy.
            poses.translate(64, 96, 0);
        } else {
            // NEA anchors the map to the dominant arm. Level the case across both palms.
            int side = left ? -1 : 1;
            poses.translate(64 + 3 * side, 94, 0);
            poses.rotate(Axis.ZP.rotationDegrees(-2.8f * side));
            poses.rotate(Axis.YP.rotationDegrees(2f * side));
        }
        float scale = 142f / .426f;
        poses.scale(scale, -scale, -scale);
        if (local) MinePad.adjustGrip(poses, !oneHand, stack == player.getMainHandItem());
        MinePad.renderTablet(poses, collector, local);
        poses.popPose();
        ci.cancel();
    }
}

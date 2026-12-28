package com.cinemamod.webdisplays;

import com.mojang.blaze3d.vertex.*;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.*;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.lwjgl.sdl.SDLScancode;
import static com.cinemamod.webdisplays.WebDisplays.*;

public final class MinePad {
    private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    private static final float HALF_WIDTH = .213f, HALF_HEIGHT = .126f, DEPTH = .022f;
    static DisplaysClient.View session;
    private static boolean suspended;
    private static boolean checked;
    private static Sessions.Saved pending;
    static KeyMapping controls;
    private static KeyMapping grip;

    static void initialize() {
        PipScreen.load();
        Grip.load();
        grip = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.webdisplays.grip", SDLScancode.SDL_SCANCODE_Y, KeyMapping.Category.MISC));
        controls = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.webdisplays.pip", SDLScancode.SDL_SCANCODE_K, KeyMapping.Category.MISC));
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!level.isClientSide() || player.isSpectator() || !player.getItemInHand(hand).is(PAD))
                return InteractionResult.PASS;
            Minecraft.getInstance().gui.setScreen(new BrowserScreen(session, session == null || player.isShiftKeyDown()));
            return InteractionResult.SUCCESS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            if (session == null && carried(mc)) restore(mc);
            suspended = !carried(mc);
            if (session != null) session.tickTabs(suspended);
            while (grip.consumeClick()) {
                if (mc.gui.screen() != null) continue;
                if (held(mc)) mc.gui.setScreen(new GripScreen(Grip.held(mc.player)));
                else mc.player.sendOverlayMessage(Component.literal("Hold a minePad to adjust its grip."));
            }
            while (controls.consumeClick()) {
                if (mc.player == null || mc.gui.screen() != null) continue;
                if (session != null && !suspended) mc.gui.setScreen(new PipScreen());
                else if (held(mc)) mc.gui.setScreen(new BrowserScreen(null, true));
                else mc.player.sendOverlayMessage(Component.literal("Hold a minePad to start watching."));
            }
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, PAD_ID, (g, delta) -> {
            var mc = Minecraft.getInstance();
            if (session == null || suspended || !carried(mc) || mc.gui.screen() instanceof PipScreen
                    || mc.gui.screen() instanceof BrowserScreen || mc.gui.screen() instanceof GripScreen) return;
            if (!held(mc) || !mc.options.getCameraType().isFirstPerson()) PipScreen.draw(g);
        });
    }

    static boolean carried(Minecraft mc) {
        return mc.player != null && (held(mc) || mc.player.getInventory().contains(stack -> stack.is(PAD)));
    }

    private static boolean held(Minecraft mc) {
        return mc.player.getMainHandItem().is(PAD) || mc.player.getOffhandItem().is(PAD);
    }

    private static void restore(Minecraft mc) {
        if (!checked) {
            var file = Sessions.path(mc, null, null);
            if (file == null) return;
            pending = Sessions.read(file, null);
            checked = true;
        }
        if (pending == null) return;
        var runtime = BraveRuntime.get();
        if (runtime == null) return;
        session = new DisplaysClient.View(null, pending, runtime, Sessions.path(mc, null, null), null);
        pending = null;
    }

    static DisplaysClient.View start(Minecraft mc, BraveRuntime api) {
        restore(mc);
        if (session == null) session = new DisplaysClient.View(null,
                new Sessions.Saved(java.util.List.of(Sessions.BLANK), 0), api, Sessions.path(mc, null, null), null);
        return session;
    }

    static void stop() {
        if (session != null) session.forget = true;
        closeWorld();
        checked = true;
    }

    static void closeWorld() {
        var previous = session;
        session = null;
        pending = null;
        checked = suspended = false;
        if (previous != null) previous.release();
    }
    public static void render(PoseStack poses, SubmitNodeCollector collector, boolean twoHands, boolean main) {
        poses.pushPose();
        poses.translate(0, twoHands ? 0 : .03f, 0);
        adjustGrip(poses, twoHands, main);
        renderTablet(poses, collector, true);
        poses.popPose();
    }

    public static void adjustGrip(PoseStack poses, boolean twoHands, boolean main) {
        Grip.forHand(Minecraft.getInstance().player, twoHands, main).apply(poses);
    }

    public static void renderTablet(PoseStack poses, SubmitNodeCollector collector, boolean local) {
        // The reverse side is visible in third person. Never mirror a browser onto the back.
        quad(poses, collector, WHITE, HALF_WIDTH, -HALF_HEIGHT, -HALF_WIDTH, HALF_HEIGHT, -DEPTH, 0xff354354);
        quad(poses, collector, WHITE, .018f, -.018f, -.018f, .018f, -DEPTH - .001f, 0xff8695ab);
        collector.submitCustomGeometry(poses, RenderTypes.entityCutoutCull(WHITE), (pose, vertices) -> {
            rim(pose, vertices, 0, 0, -.003f, .003f, 0xff98a7b9);
            rim(pose, vertices, -.003f, .003f, -DEPTH + .004f, .003f, 0xff546478);
            rim(pose, vertices, -DEPTH + .004f, .003f, -DEPTH, 0, 0xff39465a);
        });
        // Local +Z faces the camera. Separate the casing, glass and status LED to avoid z-fighting.
        quad(poses, collector, WHITE, -HALF_WIDTH, -HALF_HEIGHT, HALF_WIDTH, HALF_HEIGHT, 0, 0xff526070);
        quad(poses, collector, WHITE, -.211f, -.124f, .211f, .124f, .001f, 0xff12161c);
        boolean ready = local && session != null && session.getTextureView() != null;
        quad(poses, collector, ready ? session.id : WHITE, -.196f, -.11025f, .196f, .11025f,
                .002f, ready ? -1 : 0xff242e3a);
        quad(poses, collector, WHITE, -.022f, -.119f, .022f, -.116f, .003f,
                !local || session == null ? 0xff808994 : 0xff52ffbd);
    }

    // Join two rectangular outlines. Expanding the middle outline bevels both lips.
    private static void rim(PoseStack.Pose pose, VertexConsumer vertices, float front, float frontOut,
                            float back, float backOut, int color) {
        float slope = (backOut - frontOut) / (front - back);
        float length = (float)Math.sqrt(1 + slope * slope);
        for (int side = 0; side < 4; side++) {
            int nx = side == 0 ? 1 : side == 2 ? -1 : 0;
            int ny = side == 1 ? 1 : side == 3 ? -1 : 0;
            for (int i = 0; i < 4; i++) {
                boolean rear = i == 1 || i == 2;
                float out = rear ? backOut : frontOut;
                int end = i < 2 ? -1 : 1;
                float x = (nx - end * ny) * (HALF_WIDTH + out);
                float y = (ny + end * nx) * (HALF_HEIGHT + out);
                vertices.addVertex(pose, x, y, rear ? back : front).setColor(color)
                        .setUv(i < 2 ? 0 : 1, rear ? 1 : 0).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(0xf000f0).setNormal(pose, nx / length, ny / length, slope / length);
            }
        }
    }

    private static void quad(PoseStack poses, SubmitNodeCollector collector, Identifier id,
                             float x0, float y0, float x1, float y1, float z, int color) {
        collector.submitCustomGeometry(poses, RenderTypes.entityCutoutCull(id), (pose, vertices) -> {
            for (int i = 0; i < 4; i++) {
                int u = i == 1 || i == 2 ? 1 : 0, v = i < 2 ? 1 : 0;
                vertices.addVertex(pose, u == 0 ? x0 : x1, v == 0 ? y1 : y0, z)
                        .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(0xf000f0).setNormal(pose, 0, 0, x0 < x1 ? 1 : -1);
            }
        });
    }
}

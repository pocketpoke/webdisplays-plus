package com.cinemamod.webdisplays;

import java.util.*;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.*;
import com.mojang.renderpearl.api.textures.*;
import static com.cinemamod.webdisplays.WebDisplays.*;

public final class DisplaysClient implements ClientModInitializer {
    static final Map<Panel, View> active = new LinkedHashMap<>();

    @Override public void onInitializeClient() {

        BlockEntityRendererRegistry.register(type, context -> new WallRenderer());
        MinePad.initialize();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() || hand != InteractionHand.MAIN_HAND || player.isSpectator()
                    || !player.getMainHandItem().isEmpty() || !level.getBlockState(hit.getBlockPos()).is(SCREEN))
                return InteractionResult.PASS;
            var wall = Wall.find(level, hit.getBlockPos(), hit.getDirection());
            var mc = Minecraft.getInstance();
            if (wall == null || !(level.getBlockEntity(wall.origin()) instanceof Panel panel)) {
                mc.player.sendOverlayMessage(Component.literal("Use a rectangular vertical wall up to 16 × 16."));
            } else {
                View view = active.get(panel);
                if (view != null && view.wall.equals(wall))
                    mc.gui.setScreen(new BrowserScreen(panel, wall, hit.getBlockPos(), view, player.isShiftKeyDown()));
                else mc.gui.setScreen(new BrowserScreen(panel, wall, hit.getBlockPos(), null, true));
            }
            return InteractionResult.SUCCESS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(DisplaysClient::tick);
    }

    private static void tick(Minecraft mc) {
        // Also cover modded quit paths that clear the level without a normal disconnect.
        if (mc.level == null) {
            closeWorld();
            return;
        }
        active.entrySet().removeIf(entry -> {
            var panel = entry.getKey();
            var view = entry.getValue();
            view.tickTabs(false);
            if (mc.player != null && panel.getLevel() == mc.level && !panel.isRemoved()
                    && panel.getBlockPos().closerToCenterThan(mc.player.position(), 64)
                    && view.wall.equals(Wall.find(mc.level, panel.getBlockPos(), view.wall.face()))) return false;
            view.release();
            return true;
        });
    }

    public static void exitBrowser(Minecraft mc) {
        if (mc.gui.screen() instanceof BrowserScreen screen) screen.onClose();
        else if (mc.gui.screen() instanceof GripScreen editor) editor.onClose();
    }

    public static void closeWorld() {
        MinePad.closeWorld();
        active.values().forEach(View::release);
        active.clear();
    }

    static void stop(Panel panel) {
        View previous = active.remove(panel);
        if (previous != null) previous.release();
    }

    static final class View extends AbstractTexture {
        final Wall wall;
        final Identifier id;
        final int width, height;
        final java.nio.file.Path file;
        final List<Tab> tabs = new ArrayList<>();
        final BraveRuntime api;
        BravePage browser;
        int selected;
        boolean closed, forget;
        String shared;

        static final class Tab {
            String url;
            BravePage live;

            Tab(String url) { this.url = url; }

            String current() {
                if (live != null) {
                    String actual = live.getURL();
                    if (actual != null && !actual.isBlank() && !Sessions.BLANK.equals(actual)) url = actual;
                }
                return url;
            }

            void suspend(boolean pause) {
                if (live != null) live.suspend(pause);
            }

            void close() {
                if (live == null) return;

                live.close();
                live = null;
            }
        }

        View(Wall wall, Sessions.Saved saved, BraveRuntime api, java.nio.file.Path file, String shared) {
            this.wall = wall;
            this.file = file;
            this.shared = shared;
            this.api = api;
            id = wall == null ? PAD_ID.withSuffix("_live") : nextWallId();
            int scale = wall == null ? 80 : 1536 / Math.max(wall.width(), wall.height());
            width = (wall == null ? 16 : wall.width()) * scale;
            height = (wall == null ? 9 : wall.height()) * scale;
            saved.urls().forEach(url -> tabs.add(new Tab(url)));
            select(saved.selected());
            Minecraft.getInstance().getTextureManager().register(id, this);
        }

        void select(int index) {
            if (browser != null) {
                tabs.get(selected).current();
                browser.setFocus(false);
            }
            selected = index;
            Tab tab = tabs.get(index);
            if (tab.live == null) {
                tab.live = new BravePage(api, tab.url, width, height);
            }
            browser = tab.live;
            tickTabs(false);
        }

        void tickTabs(boolean absent) {
            if (closed) return;
            for (int i = 0; i < tabs.size(); i++) tabs.get(i).suspend(absent || i != selected);
        }

        void closeTab(int index) {
            Tab removed = tabs.remove(index);
            if (index == selected) {
                browser = null;
                select(Math.min(index, tabs.size() - 1));
            } else if (index < selected) selected--;
            removed.close();
        }

        void save() {
            Sessions.write(file, forget ? null : new Sessions.Saved(tabs.stream().map(Tab::current).toList(), selected), shared);
        }
        private static Identifier nextWallId() {
            // Reuse a bounded set of texture keys, as render types cache them permanently.
            int slot = 0;
            Set<Identifier> used = new HashSet<>();
            active.values().forEach(v -> used.add(v.id));
            while (used.contains(ID.withSuffix("_" + slot))) slot++;
            return ID.withSuffix("_" + slot);
        }

        // The active Brave tab owns the backing texture.
        @Override public GpuTexture getTexture() { var t = browser.texture(); return t == null ? null : t.getTexture(); }
        @Override public GpuTextureView getTextureView() { var t = browser.texture(); return t == null ? null : t.getTextureView(); }

        void release() {
            // TextureManager removes this view and calls close on the render thread.
            if (!closed) Minecraft.getInstance().getTextureManager().release(id);
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            try { save(); }
            finally { tabs.forEach(Tab::close); }
        }
    }
}

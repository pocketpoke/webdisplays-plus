package com.cinemamod.webdisplays;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

final class PipScreen extends Screen {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("webdisplays-pip.properties");
    // Position is a fraction of the available travel, so a corner stays anchored across GUI scales.
    private static double x = 1, y = 0, scale = .28;
    private boolean dragging;
    private double grabX, grabY;

    PipScreen() { super(Component.literal("Picture in Picture")); }

    static void load() {
        if (!Files.isRegularFile(FILE)) return;
        Properties settings = new Properties();
        try (var input = Files.newBufferedReader(FILE)) {
            settings.load(input);
            x = number(settings, "x", 1, 0, 1);
            y = number(settings, "y", 0, 0, 1);
            scale = number(settings, "width", .28, .16, .65);
        } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Cannot read PiP settings", e);
        }
    }

    private static double number(Properties settings, String key, double fallback, double min, double max) {
        double n = Double.parseDouble(settings.getProperty(key, Double.toString(fallback)));
        return Double.isFinite(n) ? Math.clamp(n, min, max) : fallback;
    }

    @Override public void removed() {
        try {
            Files.writeString(FILE, "x=" + x + "\ny=" + y + "\nwidth=" + scale + "\n");
        } catch (IOException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Cannot save PiP settings", e);
        }
    }

    private record Box(int left, int top, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= left && mx < left + w && my >= top && my < top + h;
        }
    }

    private static Box bounds(int width, int height) {
        int w = (int)Math.min(width * scale, (height - 12) * 16.0 / 9);
        int h = Math.round(w * 9f / 16);
        return new Box(6 + (int)Math.round((width - w - 12) * x),
                6 + (int)Math.round((height - h - 12) * y), w, h);
    }

    static void draw(GuiGraphicsExtractor g) {
        var view = MinePad.session;
        if (view == null || view.closed) return;
        Box b = bounds(g.guiWidth(), g.guiHeight());
        int right = b.left + b.w, bottom = b.top + b.h;
        g.fill(b.left - 2, b.top, right + 2, bottom + 3, 0x64000000);
        g.fill(b.left - 2, b.top - 2, right + 2, bottom + 2, 0xff171c24);
        if (view.getTextureView() != null) g.blit(view.id, b.left, b.top, right, bottom, 0, 1, 0, 1);
    }

    @Override protected void init() {
        int start = width / 2 - 141;
        button("Browse", start, () -> minecraft.gui.setScreen(new BrowserScreen(MinePad.session)));
        button("Address", start + 71, () -> minecraft.gui.setScreen(new BrowserScreen(MinePad.session, true)));
        button("Stop", start + 142, () -> { MinePad.stop(); onClose(); });
        button("Done", start + 213, this::onClose);
    }

    private void button(String label, int left, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(left, height - 26, 68, 20).build());
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0x55000000);
        draw(g);
        g.fill(width / 2 - 144, height - 43, width / 2 + 144, height - 3, 0xdd11161e);
        g.centeredText(font, "Drag to move  ·  Scroll to resize  ·  Esc to save", width / 2, height - 39, -1);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        Box b = bounds(width, height);
        if (!b.contains(e.x(), e.y())) return false;
        dragging = true;
        grabX = e.x() - b.left;
        grabY = e.y() - b.top;
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (!dragging) return super.mouseDragged(e, dx, dy);
        Box b = bounds(width, height);
        x = Math.clamp((e.x() - grabX - 6) / Math.max(1, width - b.w - 12), 0, 1);
        y = Math.clamp((e.y() - grabY - 6) / Math.max(1, height - b.h - 12), 0, 1);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        dragging = false;
        return super.mouseReleased(e);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scale = Math.clamp(scale + dy * .025, .16, .65);
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (MinePad.session == null || !MinePad.carried(minecraft)) onClose();
    }
}

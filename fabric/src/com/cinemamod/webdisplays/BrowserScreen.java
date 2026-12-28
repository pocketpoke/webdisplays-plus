package com.cinemamod.webdisplays;

import java.net.URI;
import java.util.List;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import static org.lwjgl.sdl.SDLScancode.*;
import static com.cinemamod.webdisplays.WebDisplays.*;
import static com.cinemamod.webdisplays.DisplaysClient.*;

final class BrowserScreen extends Screen {
    private final Panel panel;
    private final Wall wall;
    private final BlockPos hit;
    private View view;
    private EditBox address;
    private boolean editing, pressed;
    private float lastHealth = Float.NaN;
    private String status = "";
    private int left, top, w, h;
    private static final int BAR = 42, ACCENT = 0xff52ffbd;

    BrowserScreen(View view) { this(view, false); }
    BrowserScreen(View view, boolean edit) { this(null, null, null, view, edit); }

    BrowserScreen(Panel panel, Wall wall, BlockPos hit, View view, boolean edit) {
        super(Component.literal(panel == null ? "minePad" : "Web Screen"));
        this.panel = panel;
        this.wall = wall;
        this.hit = hit;
        this.view = view;
        editing = edit;
    }

    @Override protected void init() {
        if (minecraft.player != null) lastHealth = minecraft.player.getHealth();
        String value = address == null ? null : address.getValue();
        address = addRenderableWidget(new EditBox(font, 65, 26, width - (panel == null ? 95 : 135), 12,
                Component.literal("Address")));
        address.setMaxLength(2048);
        address.setBordered(false);
        address.setHint(Component.literal("Enter a web address"));
        if (view != null) layout();
        if (value != null && editing) address.setValue(value);
        else sync();
        focus(editing);
        minecraft.onTextInputFocusChange(this, true);
    }

    private void layout() {
        double scale = Math.min((width - 8.0) / view.width, (height - BAR - 8.0) / view.height);
        w = Math.max(1, (int)(view.width * scale));
        h = Math.max(1, (int)(view.height * scale));
        left = (width - w) / 2;
        top = BAR + (height - BAR - h) / 2;
    }

    private String url() {
        if (view == null) return panel == null ? "" : panel.url;
        String url = view.tabs.get(view.selected).current();
        return Sessions.BLANK.equals(url) ? "" : url;
    }

    private void sync() {
        String value = url();
        if (!address.getValue().equals(value)) {
            address.setValue(value);
            address.moveCursorToStart(false);
        }
    }

    private void focus(boolean edit) {
        editing = edit;
        status = "";
        setFocused(edit ? address : null);
        if (edit) {
            address.moveCursorToEnd(false);
            address.setHighlightPos(0);
        } else sync();
        // The address box stops SDL text input when it loses focus; re-enable it for the page.
        if (minecraft != null) {
            if (edit) minecraft.onTextInputFocusChange(address, true);
            else minecraft.onTextInputFocusChange(this, true);
        }
        if (view != null && !view.closed) view.browser.setFocus(!edit);
    }

    @Override public void tick() {
        // Some health updates arrive without a separate hurt animation.
        if (minecraft.level == null || minecraft.player == null || minecraft.player.getHealth() < lastHealth
                || (panel == null ? !MinePad.carried(minecraft)
                : panel.isRemoved() || panel.getLevel() != minecraft.level) || (view != null && view.closed)) {
            onClose();
            return;
        }
        lastHealth = minecraft.player.getHealth();
        if (view == null) {
            var runtime = BraveRuntime.get();
            if (runtime == null) { status = BraveRuntime.status(); return; }
            status = "";
            if (panel == null) view = MinePad.start(minecraft, runtime);
            else {
                if (!wall.equals(Wall.find(minecraft.level, hit, wall.face()))) { onClose(); return; }
                stop(panel);
                if (active.size() >= 4) stop(active.keySet().iterator().next());
                var path = Sessions.path(minecraft, panel, wall);
                var saved = Sessions.read(path, panel.url);
                // Never auto-load a remote player's wall address on first interaction.
                if (saved == null) saved = new Sessions.Saved(List.of(Sessions.BLANK), 0);
                view = new View(wall, saved, runtime, path, panel.url);
                active.put(panel, view);
            }
            layout();
            if (!url().isEmpty()) sync();
            focus(editing);
        }
        if (view.browser.failed()) status = "Brave disconnected. Close this tab to retry.";
        if (!editing) sync();
    }

    @Override public void removed() {
        minecraft.onTextInputFocusChange(this, false);
        if (address != null) minecraft.onTextInputFocusChange(address, false);
        if (view != null && !view.closed) view.browser.setFocus(false);
    }
    @Override public boolean isPauseScreen() { return false; }

    private void navigate(boolean share) {
        if (view == null) return;
        String value = address.getValue().strip();
        if (value.isEmpty()) {
            if (share) {
                ClientPlayNetworking.send(new Edit(hit, wall.face(), ""));
                view.forget = true;
                stop(panel);
                onClose();
            } else closeTab(view.selected);
            return;
        }
        if (!value.contains("://")) value = "https://" + value;
        if (!valid(value)) { status = "Enter a valid HTTP or HTTPS address"; return; }
        if (share) {
            ClientPlayNetworking.send(new Edit(hit, wall.face(), value));
            view.shared = value;
        }
        if (!share || !value.equals(url())) view.browser.loadURL(value);
        focus(false);
    }

    private void select(int index) {
        pressed = false;
        view.select(index);
        sync();
        focus(url().isEmpty());
    }

    private void addTab() {
        if (view.tabs.size() >= Sessions.LIMIT) { status = "Close a tab to open another"; return; }
        view.tabs.add(new View.Tab(Sessions.BLANK));
        select(view.tabs.size() - 1);
    }

    private void closeTab(int index) {
        if (view.tabs.size() == 1) {
            view.forget = true;
            if (panel == null) MinePad.stop();
            else stop(panel);
            onClose();
            return;
        }
        boolean current = index == view.selected;
        view.closeTab(index);
        if (current) {
            pressed = false;
            sync();
            focus(url().isEmpty());
        }
    }

    private void history(boolean back) {
        var page = view.browser;
        focus(false);
        if (back && page.canGoBack()) page.goBack();
        if (!back && page.canGoForward()) page.goForward();
    }

    private int tabWidth() { return Math.min(114, (width - 28) / view.tabs.size()); }

    private void button(GuiGraphicsExtractor g, int x, int y, int l, int t, int size, String label, boolean enabled) {
        boolean hover = enabled && x >= l && x < l + size && y >= t && y < t + 18;
        if (hover) g.fill(l, t, l + size, t + 18, 0xff334454);
        g.centeredText(font, label, l + size / 2, t + 5, hover ? ACCENT : enabled ? -1 : 0xff788898);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int x, int y, float tick) {
        g.fill(0, 0, width, height, 0xff10151c);
        g.fill(0, 19, width, BAR, 0xff253240);
        if (view != null && !view.closed) {
            int tw = tabWidth();
            for (int i = 0; i < view.tabs.size(); i++) {
                int l = 4 + i * tw;
                boolean current = i == view.selected;
                g.fill(l, 2, l + tw - 1, 19, current ? 0xff253240 : 0xff19232e);
                if (current) g.fill(l, 1, l + tw - 1, 3, ACCENT);
                String value = view.tabs.get(i).url;
                String label = Sessions.BLANK.equals(value) ? "New tab" : "Page";
                if (valid(value)) {
                    URI uri = URI.create(value);
                    label = uri.getHost().replaceFirst("^www[.]", "");
                    if (uri.getPath().length() > 1) label += uri.getRawPath();
                }
                g.text(font, font.plainSubstrByWidth(label, tw - 21), l + 4, 7, current ? -1 : 0xffafc1d1, false);
                button(g, x, y, l + tw - 16, 1, 15, "×", true);
            }
            button(g, x, y, 4 + tw * view.tabs.size(), 1, 20, "+", view.tabs.size() < Sessions.LIMIT);
            var page = view.browser;
            button(g, x, y, 1, 21, 19, "←", page.canGoBack());
            button(g, x, y, 20, 21, 19, "→", page.canGoForward());
            button(g, x, y, 39, 21, 19, "", true);
            // Pixel-art reload arrow stays legible with the default Minecraft font.
            int ink = x >= 39 && x < 58 && y >= 21 && y < 39 ? ACCENT : -1;
            g.fill(45, 27, 51, 28, ink);
            g.fill(44, 28, 45, 33, ink);
            g.fill(45, 33, 51, 34, ink);
            g.fill(51, 31, 52, 33, ink);
            g.fill(51, 26, 52, 30, ink);
            g.fill(48, 29, 51, 30, ink);
            button(g, x, y, width - 24, 21, 22, "Go", true);
            if (panel != null) button(g, x, y, width - 64, 21, 40, "Share", true);
            if (Sessions.BLANK.equals(view.tabs.get(view.selected).url)) {
                g.centeredText(font, title, width / 2, top + h / 2 - 13, ACCENT);
                g.centeredText(font, panel == null ? "Type an address above to start browsing" :
                        "Go opens locally · Share updates the wall", width / 2, top + h / 2 + 3, -1);
            } else if (view.getTextureView() != null)
                g.blit(view.id, left, top, left + w, top + h, 0, 1, 0, 1);
            else g.centeredText(font, "Loading…", width / 2, top + h / 2, -1);
        }
        g.fill(59, 21, address.getX() + address.getWidth() + 4, 39, 0xff10151c);
        if (editing) g.fill(59, 38, address.getX() + address.getWidth() + 4, 39, ACCENT);
        super.extractRenderState(g, x, y, tick);
        if (!status.isEmpty()) {
            g.fill(0, BAR, width, BAR + 15, 0xff253240);
            g.centeredText(font, status, width / 2, BAR + 3, 0xffffce84);
        }
    }

    private boolean inside(double x, double y) {
        return view != null && !view.closed && x >= left && x < left+w && y >= top && y < top+h;
    }
    private int px(double x) { return (int)Math.floor((x - left) * view.width / w); }
    private int py(double y) { return (int)Math.floor((y - top) * view.height / h); }
    private MouseButtonEvent map(MouseButtonEvent e) {
        return new MouseButtonEvent(px(e.x()), py(e.y()), e.buttonInfo());
    }
    @Override public void mouseMoved(double x, double y) {
        if (inside(x,y) || (pressed && view != null && !view.closed)) view.browser.onMouseMoved(px(x), py(y));
    }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (!pressed) return super.mouseDragged(e, dx, dy);
        mouseMoved(e.x(), e.y());
        return true;
    }
    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (view == null || view.closed) return true;
        int x = (int)e.x(), y = (int)e.y();
        if (y < 19 && x < 4) return true;
        if (y < 19) {
            int tw = tabWidth(), index = (x - 4) / tw;
            if (index < view.tabs.size()) {
                if (e.button() == 2 || (x - 4) % tw >= tw - 16) closeTab(index);
                else select(index);
            } else if (x < 24 + tw * view.tabs.size()) addTab();
        } else if (y < BAR) {
            if (x < 39) history(x < 20);
            else if (x < 59) view.browser.reload();
            else if (x >= width - 24) navigate(false);
            else if (panel != null && x >= width - 64) navigate(true);
            else if (!editing) focus(true);
            else super.mouseClicked(e, twice);
        } else if (inside(x,y)) {
            if (Sessions.BLANK.equals(view.tabs.get(view.selected).url)) { focus(true); return true; }
            focus(false);
            pressed = true;
            view.browser.onMouseClicked(map(e), twice);
        }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (!pressed || view == null || view.closed) return super.mouseReleased(e);
        pressed = false;
        view.browser.onMouseReleased(map(e));
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (inside(x,y)) view.browser.onMouseScrolled(px(x), py(y), -dy);
        return true;
    }
    @Override public boolean keyPressed(KeyEvent e) {
        if (e.isEscape()) { onClose(); return true; }
        if (view == null && e.key() == SDL_SCANCODE_R) BraveInstaller.retry();
        if (view == null || view.closed) return true;
        if (e.hasControlDown()) {
            switch (e.key()) {
                case SDL_SCANCODE_L -> { focus(true); return true; }
                case SDL_SCANCODE_T -> { addTab(); return true; }
                case SDL_SCANCODE_W -> { closeTab(view.selected); return true; }
                case SDL_SCANCODE_TAB -> {
                    select(Math.floorMod(view.selected + (e.hasShiftDown() ? -1 : 1), view.tabs.size()));
                    return true;
                }
                case SDL_SCANCODE_R -> { view.browser.reload(); return true; }
            }
        }
        if (e.hasAltDown() && (e.key() == SDL_SCANCODE_LEFT || e.key() == SDL_SCANCODE_RIGHT)) {
            history(e.key() == SDL_SCANCODE_LEFT);
        } else if (editing) {
            if (e.key() == SDL_SCANCODE_RETURN || e.key() == SDL_SCANCODE_KP_ENTER) navigate(false);
            else address.keyPressed(e);
        } else view.browser.onKeyPressed(e);
        return true;
    }
    @Override public boolean keyReleased(KeyEvent e) {
        if (!editing && view != null && !view.closed) view.browser.onKeyReleased(e);
        return true;
    }
    @Override public boolean charTyped(CharacterEvent e) {
        if (view == null) return true;
        if (editing) address.charTyped(e);
        else if (view != null && !view.closed) view.browser.onCharTyped(e);
        return true;
    }
}

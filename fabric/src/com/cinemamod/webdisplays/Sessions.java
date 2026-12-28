package com.cinemamod.webdisplays;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import static com.cinemamod.webdisplays.WebDisplays.*;

// Client-only. Capture the path while connected, before disconnect clears the level.
final class Sessions {
    static final int LIMIT = 8;
    static final String BLANK = "about:blank";
    record Saved(List<String> urls, int selected) {}

    static Path path(Minecraft mc, Panel panel, Wall wall) {
        var local = mc.getSingleplayerServer();
        var remote = mc.getCurrentServer();
        if (local == null && remote == null) return null;
        String world = local != null ? "save/" + local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                : "server/" + remote.ip;
        String key = mc.player.getUUID() + "/" + world + (panel == null ? "/tablet"
                : "/" + mc.level.dimension() + "/" + panel.getBlockPos().asLong() + "/" + wall.face());
        return FabricLoader.getInstance().getConfigDir().resolve("webdisplays-sessions")
                .resolve(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".properties");
    }

    static Saved read(Path file, String shared) {
        if (file == null || !Files.isRegularFile(file)) return null;
        try (var in = Files.newBufferedReader(file)) {
            Properties data = new Properties();
            data.load(in);
            if (!Objects.equals(shared, data.getProperty("shared"))) return null;
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < LIMIT; i++) {
                String url = data.getProperty("tab." + i);
                if (url == null) break;
                urls.add(valid(url) ? url : BLANK);
            }
            if (!urls.isEmpty()) return new Saved(urls, Math.clamp(Integer.parseInt(
                    data.getProperty("selected", "0")), 0, urls.size() - 1));
        } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Could not read browser session", e);
        }
        return null;
    }

    static void write(Path file, Saved saved, String shared) {
        if (file == null) return;
        try {
            if (saved == null || saved.urls.stream().noneMatch(WebDisplays::valid)) {
                Files.deleteIfExists(file);
                return;
            }
            Properties data = new Properties();
            if (shared != null) data.setProperty("shared", shared);
            data.setProperty("selected", Integer.toString(saved.selected));
            for (int i = 0; i < saved.urls.size(); i++) {
                String url = saved.urls.get(i);
                data.setProperty("tab." + i, valid(url) ? url : BLANK);
            }
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (var out = Files.newBufferedWriter(tmp)) { data.store(out, "WebDisplays tabs"); }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Could not save browser session", e);
        }
    }
}

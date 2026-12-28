package com.cinemamod.webdisplays;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.slf4j.LoggerFactory;
import static com.cinemamod.webdisplays.WebDisplays.PAD;

enum Grip {
    // Position in map pixels, rotation in degrees, size in percent.
    BOTH("Two hands", 5.9f, 4.1f, 4.1f, 0, 2, -1, 100),
    RIGHT("Right hand", 26.2f, 8.5f, 13.8f, 0, -4, -9.3f, 100),
    LEFT("Left hand", 0, 13.5f, 0, 0, 0, 0, 100);

    enum Setting {
        X("Right", -70, 70), Y("Up", -70, 70), Z("Depth", -70, 70),
        PITCH("Pitch", -60, 60), YAW("Yaw", -60, 60), ROLL("Roll", -60, 60),
        SCALE("Size", 50, 150);

        final String label;
        final int min, max;
        Setting(String label, int min, int max) {
            this.label = label;
            this.min = min;
            this.max = max;
        }
    }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("webdisplays-grip.properties");
    final String label;
    private final float[] defaults;
    final float[] values;
    Grip(String label, float x, float y, float z, float pitch, float yaw, float roll, float scale) {
        this.label = label;
        defaults = new float[]{x, y, z, pitch, yaw, roll, scale};
        values = defaults.clone();
    }

    static Grip forHand(Player player, boolean both, boolean main) {
        if (both || player == null) return BOTH;
        return (player.getMainArm() == HumanoidArm.RIGHT) == main ? RIGHT : LEFT;
    }

    static Grip held(Player player) {
        boolean main = player.getMainHandItem().is(PAD);
        if (!main && !player.getOffhandItem().is(PAD)) return null;
        return forHand(player, main && player.getOffhandItem().isEmpty(), main);
    }

    float initial(Setting setting) {
        return defaults[setting.ordinal()];
    }

    float clamp(Setting s, float n) {
        return Float.isFinite(n) ? Math.round(Math.clamp(n, s.min, s.max) * 10f) / 10f : initial(s);
    }

    // Translation uses NEA map pixels, converted to the tablet's local space.
    void apply(PoseStack poses) {
        float unit = .426f / 142f;
        poses.translate(values[0] * unit, values[1] * unit, values[2] * unit);
        if (values[3] != 0) poses.rotate(Axis.XP.rotationDegrees(values[3]));
        if (values[4] != 0) poses.rotate(Axis.YP.rotationDegrees(values[4]));
        if (values[5] != 0) poses.rotate(Axis.ZP.rotationDegrees(values[5]));
        float scale = values[6] / 100f;
        if (scale != 1) poses.scale(scale, scale, scale);
    }

    static void load() {
        if (!Files.isRegularFile(FILE)) return;
        Properties props = new Properties();
        try (var input = Files.newBufferedReader(FILE)) {
            props.load(input);
            for (Grip grip : values()) for (Setting s : Setting.values()) {
                String value = props.getProperty(grip.name() + "." + s.name());
                if (value != null) {
                    try { grip.values[s.ordinal()] = grip.clamp(s, Float.parseFloat(value)); }
                    catch (NumberFormatException ignored) { grip.values[s.ordinal()] = grip.initial(s); }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Cannot read grip settings", e);
        }
    }

    static boolean save() {
        Properties props = new Properties();
        for (Grip grip : values()) for (Setting s : Setting.values())
            props.setProperty(grip.name() + "." + s.name(), Float.toString(grip.values[s.ordinal()]));
        Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try {
            try (var out = Files.newBufferedWriter(tmp)) { props.store(out, "minePad grip offsets"); }
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            LoggerFactory.getLogger("WebDisplays").warn("Cannot save grip settings", e);
            return false;
        }
    }
}

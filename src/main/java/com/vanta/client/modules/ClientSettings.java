package com.vanta.client.modules;

import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.Setting;

/** Theme, interface and notification preferences, stored in the profile like any module. */
public final class ClientSettings extends Module {
    public final Setting.Color accent = add(new Setting.Color("Accent", 0xFF8055FF));
    public final Setting.Color secondary = add(new Setting.Color("Secondary accent", 0xFF438BFF));
    public final Setting.Color background = add(new Setting.Color("Background", 0xFF101018));
    public final Setting.Color panel = add(new Setting.Color("Secondary background", 0xFF181824));
    public final Setting.Color card = add(new Setting.Color("Cards", 0xFF202034));
    public final Setting.Color text = add(new Setting.Color("Text", 0xFFF5F5FF));
    public final Setting.Color subtext = add(new Setting.Color("Secondary text", 0xFF9292AA));
    public final Setting.Num opacity = add(new Setting.Num("Background opacity", 0.96, 0.4, 1, 0.02));
    public final Setting.Num animationSpeed = add(new Setting.Num("Animation speed", 1, 0.25, 3, 0.25));
    public final Setting.Num guiScale = add(new Setting.Num("GUI scale", 1, 0.6, 1.5, 0.05));
    public final Setting.Bool blur = add(new Setting.Bool("Blur behind GUI", true));
    public final Setting.Bool sounds = add(new Setting.Bool("Sounds", true));
    public final Setting.Bool notifications = add(new Setting.Bool("Notifications", true));
    public final Setting.Mode corner = add(new Setting.Mode("Notification corner", "Bottom right",
            "Bottom right", "Bottom left", "Top right", "Top left"));
    public final Setting.Num duration = add(new Setting.Num("Notification seconds", 2.5, 1, 8, 0.5));
    public final Setting.Mode animation = add(new Setting.Mode("Notification animation", "Slide", "Slide", "Fade"));

    public final Setting<Double> windowX = add(new Setting.Num("Window x", -1, -1, 4000, 1)).hide();
    public final Setting<Double> windowY = add(new Setting.Num("Window y", -1, -1, 4000, 1)).hide();
    public final Setting<Double> windowW = add(new Setting.Num("Window width", 520, 380, 1600, 1)).hide();
    public final Setting<Double> windowH = add(new Setting.Num("Window height", 300, 220, 1000, 1)).hide();

    public ClientSettings() {
        super("Client Settings", "Theme and interface options", Category.SETTINGS, false);
    }

    @Override public boolean toggleable() { return false; }

    public void resetWindow() {
        windowX.reset();
        windowY.reset();
        windowW.reset();
        windowH.reset();
        guiScale.reset();
    }

    /** Built-in starting points for custom themes. */
    public void applyPreset(String name) {
        int[] c = switch (name) {
            case "Ocean" -> new int[]{0xFF22C1C3, 0xFF3A7BD5, 0xFF0B1419, 0xFF122029, 0xFF192C38};
            case "Ember" -> new int[]{0xFFFF6B4A, 0xFFFFB03A, 0xFF17100F, 0xFF221715, 0xFF2E1F1C};
            default -> new int[]{0xFF8055FF, 0xFF438BFF, 0xFF101018, 0xFF181824, 0xFF202034};
        };
        accent.set(c[0]);
        secondary.set(c[1]);
        background.set(c[2]);
        panel.set(c[3]);
        card.set(c[4]);
    }
}

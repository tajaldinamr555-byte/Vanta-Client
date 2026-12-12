package com.vanta.client.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Base class of every feature. "Enabled" is the user's choice and is persisted; "active" means the
 * module is actually running (enabled, and permitted in the current environment).
 */
public abstract class Module {
    public final String id;
    public final String name;
    public final String description;
    public final Category category;
    /** Automation or information advantage: only runs in private singleplayer. */
    public final boolean restricted;
    public final Setting.Key keybind = new Setting.Key("Keybind", -1);

    private final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;
    private boolean favorite;
    boolean active;
    ModuleManager manager;

    protected Module(String name, String description, Category category, boolean restricted) {
        this.name = name;
        this.id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        this.description = description;
        this.category = category;
        this.restricted = restricted;
        add(keybind);
    }

    protected <S extends Setting<?>> S add(S setting) {
        settings.add(setting);
        setting.listen(() -> { if (manager != null) manager.changed(); });
        return setting;
    }

    public List<Setting<?>> settings() { return Collections.unmodifiableList(settings); }

    public boolean enabled() { return enabled; }
    public boolean active() { return active; }
    public boolean favorite() { return favorite; }
    /** Pages such as client settings have no on/off switch. */
    public boolean toggleable() { return true; }

    public void setFavorite(boolean value) {
        if (favorite == value) return;
        favorite = value;
        if (manager != null) manager.changed();
    }

    public void setEnabled(boolean value) {
        if (enabled == value || !toggleable()) return;
        enabled = value;
        if (manager != null) manager.toggled(this);
    }

    public void toggle() { setEnabled(!enabled); }

    public void resetSettings() {
        for (Setting<?> s : settings) if (s != keybind && !s.hidden()) s.reset();
    }

    /** Short live status shown on the module card, or null. */
    public String status() { return null; }

    protected void onActivate() { }
    protected void onDeactivate() { }
    public void onTick() { }
    /** Called once per frame during world extraction; draw world-space shapes here. */
    public void onWorldRender(float partialTick) { }
}

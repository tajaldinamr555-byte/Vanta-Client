package com.vanta.client.core;

public enum Category {
    COMBAT("Combat"), MOVEMENT("Movement"), RENDER("Render"), WORLD("World"),
    PLAYER("Player"), MISC("Miscellaneous"), HUD("HUD"),
    CONFIGS("Configurations"), SETTINGS("Settings");

    public final String title;

    Category(String title) { this.title = title; }
}

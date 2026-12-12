package com.vanta.client.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;

/** A persisted, user-editable value. Invalid stored data is ignored rather than applied. */
public abstract class Setting<T> {
    public final String name;
    private final T defaultValue;
    protected T value;
    private Runnable listener = () -> { };
    private boolean hidden;

    protected Setting(String name, T defaultValue) {
        this.name = name;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public T get() { return value; }

    public void set(T newValue) {
        T clean = sanitize(newValue);
        if (clean == null || clean.equals(value)) return;
        value = clean;
        listener.run();
    }

    public void reset() { set(defaultValue); }

    public boolean hidden() { return hidden; }

    /** Saved to disk but not shown in the settings panel. */
    public Setting<T> hide() { hidden = true; return this; }

    void listen(Runnable r) { listener = r; }

    protected T sanitize(T v) { return v; }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement json);

    private static boolean isNumber(JsonElement e) {
        return e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber();
    }

    private static boolean isString(JsonElement e) {
        return e.isJsonPrimitive() && e.getAsJsonPrimitive().isString();
    }

    public static final class Bool extends Setting<Boolean> {
        public Bool(String name, boolean def) { super(name, def); }
        public void flip() { set(!value); }
        @Override public JsonElement toJson() { return new JsonPrimitive(value); }
        @Override public void fromJson(JsonElement e) {
            if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) set(e.getAsBoolean());
        }
    }

    public static final class Num extends Setting<Double> {
        public final double min, max, step;

        public Num(String name, double def, double min, double max, double step) {
            super(name, def);
            this.min = min;
            this.max = max;
            this.step = step;
        }

        public int asInt() { return (int) Math.round(value); }
        public float asFloat() { return value.floatValue(); }
        /** Position of the value within its range, 0..1. */
        public double fraction() { return (value - min) / (max - min); }
        public void setFraction(double f) { set(min + Math.max(0, Math.min(1, f)) * (max - min)); }

        @Override protected Double sanitize(Double v) {
            if (v == null || v.isNaN() || v.isInfinite()) return null;
            double snapped = min + Math.round((v - min) / step) * step;
            snapped = Math.round(snapped * 1e6) / 1e6;
            return Math.max(min, Math.min(max, snapped));
        }

        @Override public JsonElement toJson() { return new JsonPrimitive(value); }
        @Override public void fromJson(JsonElement e) { if (isNumber(e)) set(e.getAsDouble()); }
    }

    public static final class Mode extends Setting<String> {
        public final List<String> options;

        public Mode(String name, String def, String... options) {
            super(name, def);
            this.options = List.of(options);
        }

        public boolean is(String option) { return value.equals(option); }
        @Override protected String sanitize(String v) { return options.contains(v) ? v : null; }
        @Override public JsonElement toJson() { return new JsonPrimitive(value); }
        @Override public void fromJson(JsonElement e) { if (isString(e)) set(e.getAsString()); }
    }

    public static final class Text extends Setting<String> {
        public Text(String name, String def) { super(name, def); }
        @Override protected String sanitize(String v) {
            return v == null ? null : v.substring(0, Math.min(v.length(), 512));
        }
        @Override public JsonElement toJson() { return new JsonPrimitive(value); }
        @Override public void fromJson(JsonElement e) { if (isString(e)) set(e.getAsString()); }
    }

    /** ARGB colour. */
    public static final class Color extends Setting<Integer> {
        public Color(String name, int argb) { super(name, argb); }
        @Override public JsonElement toJson() { return new JsonPrimitive(String.format("#%08X", value)); }
        @Override public void fromJson(JsonElement e) {
            if (!isString(e) || !e.getAsString().matches("#[0-9a-fA-F]{8}")) return;
            set((int) Long.parseLong(e.getAsString().substring(1), 16));
        }
    }

    /** GLFW key code, or -1 for unbound. */
    public static final class Key extends Setting<Integer> {
        public Key(String name, int def) { super(name, def); }
        public boolean bound() { return value >= 0; }
        @Override public JsonElement toJson() { return new JsonPrimitive(value); }
        @Override public void fromJson(JsonElement e) { if (isNumber(e)) set(e.getAsInt()); }
    }
}

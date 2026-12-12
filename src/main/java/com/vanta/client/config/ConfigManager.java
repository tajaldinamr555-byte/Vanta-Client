package com.vanta.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** JSON profiles under config/vanta. Writes are atomic so a crash cannot truncate a profile. */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path root, profiles, exports, imports;
    private final ModuleManager modules;
    private String current = "default";
    private boolean dirty, loading;
    private long dirtySince;

    public ConfigManager(Path root, ModuleManager modules) {
        this.root = root;
        this.profiles = root.resolve("profiles");
        this.exports = root.resolve("exports");
        this.imports = root.resolve("imports");
        this.modules = modules;
    }

    public String current() { return current; }
    public Path importFolder() { return imports; }
    public Path exportFolder() { return exports; }

    public static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9 _-]{1,32}") && !name.isBlank();
    }

    public void init() throws IOException {
        Files.createDirectories(profiles);
        Files.createDirectories(exports);
        Files.createDirectories(imports);
        Path marker = root.resolve("current.txt");
        if (Files.exists(marker)) {
            String name = Files.readString(marker, StandardCharsets.UTF_8).trim();
            if (validName(name)) current = name;
        }
        if (Files.exists(file(current))) load(current);
        else save();
    }

    private Path file(String name) {
        if (!validName(name)) throw new IllegalArgumentException("Invalid profile name: " + name);
        return profiles.resolve(name + ".json");
    }

    public List<String> list() { return names(profiles); }
    public List<String> importable() { return names(imports); }

    private static List<String> names(Path dir) {
        List<String> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5))
                    .filter(ConfigManager::validName)
                    .sorted()
                    .forEach(out::add);
        } catch (IOException ignored) {
            // A missing folder simply means there is nothing to list.
        }
        return out;
    }

    public void markDirty() {
        if (loading) return;
        if (!dirty) dirtySince = System.currentTimeMillis();
        dirty = true;
    }

    /** Debounced autosave: waits a second so slider drags do not write every frame. */
    public void tick() throws IOException {
        if (dirty && System.currentTimeMillis() - dirtySince > 1000) save();
    }

    public void save() throws IOException {
        dirty = false;
        write(file(current), GSON.toJson(serialize()));
        write(root.resolve("current.txt"), current);
    }

    /** Saves the live settings under a new name and switches to it. */
    public void saveAs(String name) throws IOException {
        file(name);
        current = name;
        save();
    }

    public void load(String name) throws IOException {
        JsonObject json = read(file(name));
        current = name;
        apply(json);
        dirty = false;
        write(root.resolve("current.txt"), current);
    }

    public boolean rename(String from, String to) throws IOException {
        if (from.equals("default") || !validName(to) || Files.exists(file(to))) return false;
        Files.move(file(from), file(to));
        if (current.equals(from)) {
            current = to;
            write(root.resolve("current.txt"), current);
        }
        return true;
    }

    public boolean delete(String name) throws IOException {
        if (name.equals("default")) return false;
        boolean deleted = Files.deleteIfExists(file(name));
        if (current.equals(name)) {
            if (Files.exists(file("default"))) load("default");
            else saveAs("default");
        }
        return deleted;
    }

    public Path export(String name) throws IOException {
        if (name.equals(current)) save();
        Path target = exports.resolve(name + ".json");
        Files.copy(file(name), target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    /** Validates a file from the imports folder and adds it as a profile without overwriting. */
    public String importProfile(String name) throws IOException {
        if (!validName(name)) throw new IOException("Invalid file name");
        JsonObject json = read(imports.resolve(name + ".json"));
        String target = name;
        for (int i = 2; Files.exists(file(target)); i++) {
            target = name.substring(0, Math.min(name.length(), 28)) + " " + i;
        }
        write(file(target), GSON.toJson(json));
        return target;
    }

    private static JsonObject read(Path path) throws IOException {
        if (Files.size(path) > 2_000_000) throw new IOException("File is too large to be a profile");
        try {
            JsonElement e = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            if (!e.isJsonObject() || !e.getAsJsonObject().has("modules")
                    || !e.getAsJsonObject().get("modules").isJsonObject()) {
                throw new IOException("Not a Vanta profile");
            }
            return e.getAsJsonObject();
        } catch (com.google.gson.JsonParseException ex) {
            throw new IOException("Malformed JSON", ex);
        }
    }

    public static void write(Path path, String text) throws IOException {
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    JsonObject serialize() {
        JsonObject all = new JsonObject();
        for (Module m : modules.all()) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.enabled());
            o.addProperty("favorite", m.favorite());
            JsonObject s = new JsonObject();
            for (Setting<?> setting : m.settings()) s.add(setting.name, setting.toJson());
            o.add("settings", s);
            all.add(m.id, o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.add("modules", all);
        return root;
    }

    private void apply(JsonObject json) {
        loading = true;
        try {
            JsonObject all = json.getAsJsonObject("modules");
            for (Module m : modules.all()) {
                JsonElement e = all.get(m.id);
                JsonObject o = e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
                JsonElement s = o.get("settings");
                for (Setting<?> setting : m.settings()) {
                    setting.reset();
                    if (s != null && s.isJsonObject() && s.getAsJsonObject().has(setting.name)) {
                        setting.fromJson(s.getAsJsonObject().get(setting.name));
                    }
                }
                m.setFavorite(flag(o, "favorite"));
                m.setEnabled(flag(o, "enabled"));
            }
        } finally {
            loading = false;
        }
    }

    private static boolean flag(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }
}

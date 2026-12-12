package com.vanta.client.utilities;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.vanta.client.config.ConfigManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Saved locations, tagged by world and dimension so they only show where they were made. */
public final class WaypointStore {
    public record Waypoint(String name, String world, String dimension, int x, int y, int z, String kind) { }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private final List<Waypoint> list = new ArrayList<>();

    public WaypointStore(Path file) { this.file = file; }

    public void load() throws IOException {
        list.clear();
        if (!Files.exists(file)) return;
        try {
            List<Waypoint> read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                    new TypeToken<List<Waypoint>>() { }.getType());
            if (read == null) return;
            for (Waypoint w : read) {
                if (w != null && w.name() != null && w.world() != null && w.dimension() != null && w.kind() != null) {
                    list.add(w);
                }
            }
        } catch (JsonParseException e) {
            // Keep the unreadable file for the user instead of overwriting it.
            Files.copy(file, file.resolveSibling("waypoints.corrupt.json"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            throw new IOException("waypoints.json is malformed; a copy was kept", e);
        }
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        ConfigManager.write(file, GSON.toJson(list));
    }

    public List<Waypoint> in(String world, String dimension) {
        return list.stream().filter(w -> w.world().equals(world) && w.dimension().equals(dimension)).toList();
    }

    public void add(Waypoint w) throws IOException {
        list.add(w);
        save();
    }

    public void remove(Waypoint w) throws IOException {
        if (list.remove(w)) save();
    }
}

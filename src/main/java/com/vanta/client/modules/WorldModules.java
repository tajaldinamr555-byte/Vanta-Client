package com.vanta.client.modules;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;
import com.vanta.client.rendering.Esp;
import com.vanta.client.utilities.ChunkScanner;
import com.vanta.client.utilities.Clusters;
import com.vanta.client.utilities.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class WorldModules {
    private static StashFinder stashFinder;

    private WorldModules() { }

    public static void register(ModuleManager m) {
        stashFinder = new StashFinder();
        m.register(new Waypoints(), stashFinder, new PistonEsp(), new CoordinateLogger(),
                new DeathWaypoint(), new AutoRespawn());
    }

    public static List<Clusters.Point> stashes() {
        return stashFinder == null ? List.of() : stashFinder.found;
    }

    public static void addWaypoint(String name, int x, int y, int z, String kind) {
        try {
            VantaClient.waypoints.add(new WaypointStore.Waypoint(name, VantaClient.worldId(),
                    VantaClient.dimensionId(), x, y, z, kind));
            VantaClient.notify("Waypoint created: " + name);
        } catch (IOException e) {
            VantaClient.LOG.error("Could not save waypoint", e);
            VantaClient.notify("Waypoint could not be saved");
        }
    }

    static final class Waypoints extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFF8055FF));
        final Setting.Color baseColor = add(new Setting.Color("Base color", 0xFFFFB03A));
        final Setting.Bool beams = add(new Setting.Bool("Beams", true));

        Waypoints() { super("Waypoints", "Shows saved locations and bases", Category.WORLD, false); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            Vec3 camera = mc.gameRenderer.getMainCamera().position();
            for (WaypointStore.Waypoint w : VantaClient.waypoints.in(VantaClient.worldId(), VantaClient.dimensionId())) {
                int c = w.kind().equals("base") ? baseColor.get() : color.get();
                Vec3 at = new Vec3(w.x() + 0.5, w.y(), w.z() + 0.5);
                double d = camera.distanceTo(at);
                // Pull far labels closer so they stay inside the render distance.
                Vec3 label = at.add(0, 2, 0);
                if (d > 64) label = camera.add(label.subtract(camera).normalize().scale(64));
                if (beams.get() && d < 256) Esp.line(at, at.add(0, 64, 0), c, 3, true);
                Esp.label(w.name() + "  " + (int) d + "m", label, c);
            }
        }
    }

    static final class StashFinder extends Module {
        final Setting.Num minimum = add(new Setting.Num("Minimum containers", 6, 2, 50, 1));
        final Setting.Num link = add(new Setting.Num("Cluster distance", 12, 4, 48, 2));
        final Setting.Num radius = add(new Setting.Num("Chunk radius", 8, 2, 16, 1));
        final Setting.Color color = add(new Setting.Color("Color", 0xFFE05CFF));
        List<Clusters.Point> found = List.of();
        private int cooldown, known;

        StashFinder() { super("Stash Finder", "Finds clusters of storage in loaded chunks", Category.WORLD, true); }

        @Override public void onTick() {
            if (cooldown-- > 0) return;
            cooldown = 60;
            List<Clusters.Point> points = new ArrayList<>();
            RenderModules.forStorage(radius.asInt(), (pos, be) -> {
                if (be instanceof ChestBlockEntity || be instanceof ShulkerBoxBlockEntity
                        || be instanceof BarrelBlockEntity) {
                    if (points.size() < 1500) points.add(new Clusters.Point(pos.getX(), pos.getY(), pos.getZ()));
                }
            });
            found = Clusters.group(points, link.asInt(), minimum.asInt()).stream().map(Clusters::center).toList();
            if (found.size() > known) VantaClient.notify("Stash Finder: " + found.size() + " cluster(s)");
            known = found.size();
        }

        @Override public void onWorldRender(float pt) {
            for (Clusters.Point p : found) {
                Esp.box(new AABB(new BlockPos(p.x(), p.y(), p.z())).inflate(1), color.get(), "Both", 2, 0.15f, true);
                Esp.label("Stash", new Vec3(p.x() + 0.5, p.y() + 2.5, p.z() + 0.5), color.get());
            }
        }

        @Override protected void onDeactivate() {
            found = List.of();
            known = cooldown = 0;
        }

        @Override public String status() { return found.size() + " clusters"; }
    }

    static final class PistonEsp extends Module {
        final Setting.Num radius = add(new Setting.Num("Chunk radius", 4, 1, 12, 1));
        final Setting.Color color = add(new Setting.Color("Color", 0xFF4DFF88));
        final Setting.Bool heads = add(new Setting.Bool("Include heads", true));
        private final ChunkScanner scanner = new ChunkScanner();

        PistonEsp() { super("Piston ESP", "Highlights pistons in loaded chunks", Category.WORLD, true); }

        @Override public void onTick() {
            boolean withHeads = heads.get();
            scanner.tick(radius.asInt(), s -> s.is(Blocks.PISTON) || s.is(Blocks.STICKY_PISTON)
                    || withHeads && (s.is(Blocks.PISTON_HEAD) || s.is(Blocks.MOVING_PISTON)));
        }

        @Override public void onWorldRender(float pt) {
            for (BlockPos p : scanner.results()) Esp.box(new AABB(p), color.get(), "Outline", 2, 0, true);
        }

        @Override protected void onDeactivate() { scanner.clear(); }
        @Override public String status() { return scanner.results().size() + " found"; }
    }

    static final class CoordinateLogger extends Module {
        final Setting.Num seconds = add(new Setting.Num("Interval seconds", 30, 5, 300, 5));
        private int ticks;

        CoordinateLogger() { super("Coordinate Logger", "Appends your position to a CSV file", Category.WORLD, false); }

        @Override public void onTick() {
            if (ticks-- > 0) return;
            ticks = seconds.asInt() * 20;
            BlockPos p = Minecraft.getInstance().player.blockPosition();
            Path file = VantaClient.folder.resolve("coordinates.csv");
            String line = Instant.now() + "," + VantaClient.worldId().replace(',', ' ') + ","
                    + VantaClient.dimensionId() + "," + p.getX() + "," + p.getY() + "," + p.getZ() + "\n";
            try {
                Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }

        @Override protected void onDeactivate() { ticks = 0; }
    }

    static final class DeathWaypoint extends Module {
        private boolean wasDead;

        DeathWaypoint() { super("Death Waypoint", "Saves a waypoint where you die", Category.MISC, false); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            boolean dead = mc.screen instanceof DeathScreen;
            if (dead && !wasDead) {
                BlockPos p = mc.player.blockPosition();
                addWaypoint("Death", p.getX(), p.getY(), p.getZ(), "manual");
            }
            wasDead = dead;
        }
    }

    static final class AutoRespawn extends Module {
        private int delay;

        AutoRespawn() { super("AutoRespawn", "Respawns automatically after death", Category.MISC, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.screen instanceof DeathScreen)) {
                delay = 20;
            } else if (--delay <= 0) {
                mc.player.respawn();
                mc.setScreen(null);
            }
        }
    }
}

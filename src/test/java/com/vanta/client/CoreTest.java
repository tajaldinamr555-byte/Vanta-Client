package com.vanta.client;

import com.vanta.client.config.ConfigManager;
import com.vanta.client.core.*;
import com.vanta.client.core.Module;
import com.vanta.client.utilities.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Dependency-free tests; run with `gradle coreTest`. */
public final class CoreTest {
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static final class Probe extends Module {
        int on, off, ticks;
        boolean explode;
        final Setting.Num range = add(new Setting.Num("Range", 3, 1, 6, 0.5));
        final Setting.Color color = add(new Setting.Color("Color", 0xFF8055FF));
        final Setting.Mode mode = add(new Setting.Mode("Mode", "A", "A", "B"));

        Probe(String name, boolean restricted) { super(name, "test module", Category.COMBAT, restricted); }
        @Override protected void onActivate() { on++; }
        @Override protected void onDeactivate() { off++; }
        @Override public void onTick() { if (explode) throw new IllegalStateException("boom"); ticks++; }
    }

    public static void main(String[] args) throws Exception {
        boolean[] world = {true}, single = {true};
        EventManager events = new EventManager();
        ModuleManager mm = new ModuleManager(events, () -> world[0], () -> single[0]);
        List<String> errors = new ArrayList<>();
        mm.onError((m, e) -> errors.add(m.id));
        Probe open = new Probe("Open Probe", false), gated = new Probe("Gated", true);
        mm.register(open, gated);

        open.setEnabled(true);
        gated.setEnabled(true);
        mm.tick();
        check(open.active() && gated.active() && gated.ticks == 1, "activate and tick");

        single[0] = false;
        mm.tick();
        check(!gated.active() && gated.enabled() && gated.off == 1 && gated.ticks == 1, "restricted stops on a server");
        check(open.active(), "unrestricted keeps running");
        single[0] = true;
        mm.tick();
        check(gated.active() && gated.on == 2, "restricted resumes in singleplayer");
        world[0] = false;
        mm.deactivateAll();
        check(!open.active() && !gated.active(), "disconnect releases");
        world[0] = true;

        open.range.set(99.0);
        check(open.range.get() == 6.0, "clamp");
        open.range.set(2.74);
        check(open.range.get() == 2.5, "snap to step");
        open.range.set(Double.NaN);
        check(open.range.get() == 2.5, "NaN rejected");
        open.mode.set("Z");
        check(open.mode.is("A"), "unknown mode rejected");

        check(mm.search("gated").size() == 1 && mm.search("combat").size() == 2, "search by name and category");
        check(mm.recent().get(0) == gated, "recent order");

        Path dir = Files.createTempDirectory("vanta");
        ConfigManager cfg = new ConfigManager(dir, mm);
        events.subscribe(EventManager.SettingsChanged.class, e -> cfg.markDirty());
        cfg.init();
        open.color.set(0x80438BFF);
        open.keybind.set(82);
        open.setFavorite(true);
        cfg.saveAs("pvp");
        open.resetSettings();
        check(open.color.get() == 0xFF8055FF && open.keybind.get() == 82, "reset keeps keybind");
        cfg.load("default");
        check(open.color.get() == 0xFF8055FF && !open.favorite(), "default profile");
        cfg.load("pvp");
        check(open.color.get() == 0x80438BFF && open.range.get() == 2.5 && open.keybind.get() == 82
                && open.favorite() && open.enabled(), "round trip");

        // Simulated restart: fresh objects, same folder.
        ModuleManager mm2 = new ModuleManager(new EventManager(), () -> false, () -> false);
        Probe again = new Probe("Open Probe", false);
        mm2.register(again);
        ConfigManager cfg2 = new ConfigManager(dir, mm2);
        cfg2.init();
        check(cfg2.current().equals("pvp") && again.color.get() == 0x80438BFF && again.enabled() && !again.active(),
                "settings survive restart");

        check(cfg.rename("pvp", "arena") && cfg.current().equals("arena"), "rename");
        check(!cfg.rename("default", "x") && !cfg.delete("default"), "default is protected");
        check(!ConfigManager.validName("../evil") && !ConfigManager.validName(""), "path traversal rejected");
        Path exported = cfg.export("arena");
        Files.copy(exported, cfg.importFolder().resolve("shared.json"));
        check(cfg.importProfile("shared").equals("shared") && cfg.importProfile("shared").equals("shared 2"), "import");
        Files.writeString(cfg.importFolder().resolve("bad.json"), "{nope");
        try {
            cfg.importProfile("bad");
            check(false, "malformed accepted");
        } catch (java.io.IOException expected) {
            check(true, "malformed rejected");
        }
        check(cfg.delete("arena") && cfg.current().equals("default"), "delete falls back");

        gated.setEnabled(true);
        gated.explode = true;
        mm.tick();
        check(!gated.enabled() && !gated.active() && errors.contains("gated"), "crashing module disabled");

        check(Clusters.group(List.of(new Clusters.Point(0, 0, 0), new Clusters.Point(5, 0, 0),
                new Clusters.Point(9, 0, 0), new Clusters.Point(100, 0, 0)), 6, 3).size() == 1, "clusters");

        List<String> slots = new ArrayList<>(Arrays.asList("c", null, "a", "b", null, "a"));
        for (SortPlanner.Swap s : SortPlanner.plan(slots)) java.util.Collections.swap(slots, s.a(), s.b());
        check(slots.equals(Arrays.asList("a", "a", "b", "c", null, null)), "sort plan " + slots);

        WaypointStore ws = new WaypointStore(dir.resolve("waypoints.json"));
        ws.add(new WaypointStore.Waypoint("home", "w", "overworld", 1, 2, 3, "manual"));
        WaypointStore ws2 = new WaypointStore(dir.resolve("waypoints.json"));
        ws2.load();
        check(ws2.in("w", "overworld").size() == 1 && ws2.in("w", "nether").isEmpty(), "waypoints persist");

        Anim a = new Anim(0);
        a.update(1, 10, 0);
        for (int i = 1; i <= 100; i++) a.update(1, 10, i * 16_000_000L);
        check(a.value() == 1f, "animation settles");

        Notifications n = new Notifications();
        for (int i = 0; i < 9; i++) n.push("x" + i, 0, 1000);
        check(n.visible(10).size() == 5 && n.visible(1000).isEmpty(), "notifications bounded and expire");
        check(Colors.lerp(0xFF000000, 0xFFFFFFFF, 0.5f) == 0xFF808080, "color lerp");

        System.out.println("All " + checks + " checks passed");
    }
}

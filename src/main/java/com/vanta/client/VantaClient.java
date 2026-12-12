package com.vanta.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vanta.client.config.ConfigManager;
import com.vanta.client.core.EventManager;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Notifications;
import com.vanta.client.gui.ClickGui;
import com.vanta.client.hud.HudRenderer;
import com.vanta.client.modules.ClientSettings;
import com.vanta.client.modules.CombatModules;
import com.vanta.client.modules.HudModules;
import com.vanta.client.modules.PlayerModules;
import com.vanta.client.modules.RenderModules;
import com.vanta.client.modules.WorldModules;
import com.vanta.client.utilities.WaypointStore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class VantaClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Vanta");

    public static EventManager events;
    public static ModuleManager modules;
    public static ConfigManager config;
    public static ClientSettings settings;
    public static Notifications notifications;
    public static WaypointStore waypoints;
    public static Path folder;
    /** Silences per-module popups while a whole profile is being applied. */
    private static boolean quiet;

    private final Set<Module> heldKeys = new HashSet<>();
    private Object lastLevel;
    private KeyMapping openGui;

    @Override
    public void onInitializeClient() {
        folder = FabricLoader.getInstance().getConfigDir().resolve("vanta");
        events = new EventManager();
        notifications = new Notifications();
        modules = new ModuleManager(events,
                () -> Minecraft.getInstance().level != null && Minecraft.getInstance().player != null,
                VantaClient::restrictedAllowed);
        modules.onError((m, e) -> {
            LOG.error("Module {} failed and was disabled", m.name, e);
            notify(m.name + " failed (see log)");
        });

        settings = new ClientSettings();
        modules.register(settings);
        CombatModules.register(modules);
        RenderModules.register(modules);
        WorldModules.register(modules);
        PlayerModules.register(modules);
        HudModules.register(modules);

        config = new ConfigManager(folder, modules);
        waypoints = new WaypointStore(folder.resolve("waypoints.json"));
        events.subscribe(EventManager.SettingsChanged.class, e -> config.markDirty());
        events.subscribe(EventManager.ModuleToggled.class, e -> {
            if (quiet) return;
            String suffix = e.enabled() && !modules.permitted(e.module()) ? " (singleplayer only)" : "";
            notify(e.module().name + (e.enabled() ? " enabled" : " disabled") + suffix);
        });
        quietly(() -> {
            try {
                config.init();
            } catch (IOException ex) {
                LOG.error("Could not load configuration", ex);
                notify("Configuration could not be loaded");
            }
        });
        try {
            waypoints.load();
        } catch (IOException ex) {
            LOG.error("Could not load waypoints", ex);
        }

        openGui = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.vanta.open_gui",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("vanta", "main"))));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        WorldRenderEvents.END_EXTRACTION.register(context -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            try (Gizmos.TemporaryCollection ignored = mc.levelRenderer.collectPerFrameGizmos()) {
                modules.worldRender(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("vanta", "hud"), HudRenderer::render);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(modules::deactivateAll));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            modules.deactivateAll();
            saveNow();
        });
    }

    private void tick(Minecraft mc) {
        if (mc.level != lastLevel) {
            modules.deactivateAll();
            lastLevel = mc.level;
        }
        while (openGui.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new ClickGui());
        }
        for (Module m : modules.all()) {
            int key = m.keybind.get();
            boolean down = key >= 0 && InputConstants.isKeyDown(mc.getWindow(), key);
            if (!down) heldKeys.remove(m);
            else if (heldKeys.add(m) && mc.screen == null && mc.player != null && m.toggleable()) m.toggle();
        }
        modules.tick();
        try {
            config.tick();
        } catch (IOException ex) {
            LOG.error("Autosave failed", ex);
        }
    }

    /**
     * Automation and information modules run only in a private singleplayer world: never on a
     * multiplayer server, and not once a world has been opened to LAN.
     */
    public static boolean restrictedAllowed() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        return server != null && !server.isPublished();
    }

    public static void notify(String text) {
        if (notifications == null || settings == null || !settings.notifications.get()) return;
        notifications.push(text, System.currentTimeMillis(), (long) (settings.duration.get() * 1000));
        if (settings.sounds.get() && Minecraft.getInstance().getSoundManager() != null) {
            Minecraft.getInstance().getSoundManager()
                    .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6f));
        }
    }

    public static void quietly(Runnable action) {
        quiet = true;
        try {
            action.run();
        } finally {
            quiet = false;
        }
    }

    public static void saveNow() {
        try {
            config.save();
        } catch (IOException ex) {
            LOG.error("Save failed", ex);
        }
    }

    /** Identifies the current world for waypoints and logs. */
    public static String worldId() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) return "local:" + server.getWorldData().getLevelName();
        return mc.getCurrentServer() == null ? "unknown" : "server:" + mc.getCurrentServer().ip;
    }

    public static String dimensionId() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "" : mc.level.dimension().identifier().toString();
    }
}

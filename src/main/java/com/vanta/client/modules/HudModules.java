package com.vanta.client.modules;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;
import com.vanta.client.gui.Draw;
import com.vanta.client.hud.HudModule;
import com.vanta.client.hud.HudRenderer;
import com.vanta.client.utilities.Colors;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class HudModules {
    private HudModules() { }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    public static void register(ModuleManager m) {
        m.register(
                text("FPS", "Frames per second", 0.0, 0.0, () -> mc().getFps() + " FPS"),
                text("Coordinates", "Your block position", 0.0, 0.07, () -> {
                    BlockPos p = mc().player.blockPosition();
                    return "XYZ " + p.getX() + " " + p.getY() + " " + p.getZ();
                }),
                text("CPS", "Clicks per second", 0.0, 0.14, () -> HudRenderer.leftCps() + " | " + HudRenderer.rightCps() + " CPS"),
                text("Ping", "Connection latency", 0.0, 0.21, () -> {
                    PlayerInfo info = mc().getConnection().getPlayerInfo(mc().player.getUUID());
                    return (info == null ? "?" : info.getLatency()) + " ms";
                }),
                text("Direction", "The way you are facing", 0.5, 0.02, () -> {
                    String d = mc().player.getDirection().getName();
                    int yaw = Math.floorMod(Math.round(mc().player.getYRot()), 360);
                    return Character.toUpperCase(d.charAt(0)) + d.substring(1) + "  " + yaw + "°";
                }),
                text("Clock", "Your local time", 1.0, 0.0,
                        () -> LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))),
                text("Speed", "Horizontal speed", 0.0, 0.28, () -> {
                    var p = mc().player;
                    return String.format("%.2f b/s", Math.hypot(p.getX() - p.xo, p.getZ() - p.zo) * 20);
                }),
                text("Server Info", "Server or world name", 1.0, 0.07, VantaClient::worldId),
                text("World Info", "Dimension, biome and day", 0.0, 0.35, () -> {
                    var level = mc().level;
                    String biome = level.getBiome(mc().player.blockPosition()).unwrapKey()
                            .map(k -> k.identifier().getPath()).orElse("unknown");
                    return level.dimension().identifier().getPath() + " / " + biome.replace('_', ' ')
                            + " / day " + level.getDayTime() / 24000;
                }),
                text("Totem Counter", "Totems you carry", 0.0, 0.42, () -> {
                    var inventory = mc().player.getInventory();
                    int n = mc().player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? 1 : 0;
                    for (int i = 0; i < 36; i++) if (inventory.getItem(i).is(Items.TOTEM_OF_UNDYING)) n++;
                    return "Totems " + n;
                }),
                new Keystrokes(), new ArmorStatus(), new Potions(), new ActiveModules(), new TargetInfo());
    }

    private static HudModule text(String name, String description, double x, double y, Supplier<String> value) {
        return new HudModule(name, description, x, y) {
            @Override protected void draw(GuiGraphics g, boolean preview) { lines(g, value.get()); }
        };
    }

    static final class Keystrokes extends HudModule {
        Keystrokes() { super("Keystrokes", "Movement keys and mouse buttons", 0.0, 0.62); }

        private void key(GuiGraphics g, int x, int y, int w, String label, boolean down) {
            var theme = VantaClient.settings;
            Draw.round(g, x, y, w, 18, 4, down ? theme.accent.get()
                    : Colors.alpha(theme.background.get(), backdrop.asFloat()));
            Draw.text(g, label, x + (w - Draw.font().width(label)) / 2, y + 5, color.get());
        }

        private void key(GuiGraphics g, int x, int y, KeyMapping mapping) {
            String label = mapping.getTranslatedKeyMessage().getString();
            key(g, x, y, 18, label.length() > 2 ? label.substring(0, 1) : label, mapping.isDown());
        }

        @Override protected void draw(GuiGraphics g, boolean preview) {
            var o = mc().options;
            key(g, 20, 0, o.keyUp);
            key(g, 0, 20, o.keyLeft);
            key(g, 20, 20, o.keyDown);
            key(g, 40, 20, o.keyRight);
            key(g, 0, 40, 28, "LMB", HudRenderer.mouseDown(0));
            key(g, 30, 40, 28, "RMB", HudRenderer.mouseDown(1));
            width = 58;
            height = 58;
        }
    }

    static final class ArmorStatus extends HudModule {
        private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
        final Setting.Num warn = add(new Setting.Num("Warn below %", 10, 0, 50, 5));
        private long warned;

        ArmorStatus() { super("Armor Status", "Equipment and durability", 1.0, 0.6); }

        @Override protected void draw(GuiGraphics g, boolean preview) {
            List<ItemStack> items = new ArrayList<>();
            for (EquipmentSlot slot : SLOTS) {
                ItemStack stack = mc().player.getItemBySlot(slot);
                if (!stack.isEmpty()) items.add(stack);
            }
            if (items.isEmpty()) {
                if (preview) lines(g, "Armor Status");
                return;
            }
            panel(g, 56, items.size() * 18 + 4);
            for (int i = 0; i < items.size(); i++) {
                ItemStack s = items.get(i);
                int y = 2 + i * 18;
                g.renderItem(s, 4, y);
                g.renderItemDecorations(Draw.font(), s, 4, y);
                if (!s.isDamageableItem()) continue;
                int percent = 100 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage();
                Draw.text(g, percent + "%", 24, y + 4, percent < warn.get() ? 0xFFFF5C5C : color.get());
                if (percent < warn.get() && System.currentTimeMillis() - warned > 30000) {
                    warned = System.currentTimeMillis();
                    VantaClient.notify(s.getHoverName().getString() + " is nearly broken");
                }
            }
        }
    }

    static final class Potions extends HudModule {
        Potions() { super("Potions", "Active status effects", 1.0, 0.25); }

        @Override protected void draw(GuiGraphics g, boolean preview) {
            List<String> out = new ArrayList<>();
            for (MobEffectInstance e : mc().player.getActiveEffects()) {
                if (!e.showIcon()) continue;
                String time = e.isInfiniteDuration() ? "∞"
                        : String.format("%d:%02d", e.getDuration() / 1200, e.getDuration() / 20 % 60);
                out.add(e.getEffect().value().getDisplayName().getString() + " "
                        + (e.getAmplifier() + 1) + "  " + time);
            }
            if (out.isEmpty() && preview) out.add("Potions");
            if (!out.isEmpty()) lines(g, out.toArray(String[]::new));
        }
    }

    static final class ActiveModules extends HudModule {
        ActiveModules() { super("Active Modules", "List of running modules", 1.0, 0.14); }

        @Override protected void draw(GuiGraphics g, boolean preview) {
            List<String> names = new ArrayList<>();
            for (Module m : VantaClient.modules.all()) {
                if (m.active() && !(m instanceof HudModule)) names.add(m.name);
            }
            names.sort((a, b) -> Draw.font().width(b) - Draw.font().width(a));
            if (names.isEmpty() && preview) names.add("Active Modules");
            if (!names.isEmpty()) lines(g, names.toArray(String[]::new));
        }
    }

    static final class TargetInfo extends HudModule {
        TargetInfo() { super("Target Info", "Health of whatever you are looking at", 0.5, 0.68); }

        @Override protected void draw(GuiGraphics g, boolean preview) {
            LivingEntity t = mc().hitResult instanceof EntityHitResult hit
                    && hit.getEntity() instanceof LivingEntity living ? living : null;
            if (t == null) {
                if (preview) lines(g, "Target Info");
                return;
            }
            String name = t.getName().getString();
            String hp = String.format("%.1f / %.0f", t.getHealth(), t.getMaxHealth());
            panel(g, Math.max(110, Draw.font().width(name) + 14), 34);
            Draw.text(g, name, 7, 5, color.get());
            Draw.text(g, hp, 7, 17, color.get());
            float fraction = Math.max(0, Math.min(1, t.getHealth() / t.getMaxHealth()));
            var theme = VantaClient.settings;
            Draw.round(g, 7, 28, width - 14, 3, 1, theme.card.get());
            Draw.round(g, 7, 28, (int) ((width - 14) * fraction), 3, 1, theme.accent.get(), theme.secondary.get());
        }
    }
}

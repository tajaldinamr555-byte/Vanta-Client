package com.vanta.client.modules;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;
import com.vanta.client.rendering.Esp;
import com.vanta.client.utilities.Inventories;
import com.vanta.client.utilities.Targets;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Practice modules for private singleplayer worlds. */
public final class CombatModules {
    private CombatModules() { }

    public static void register(ModuleManager m) {
        m.register(new KillAura(), new TriggerBot(), new AimAssist(), new AutoClicker(), new AutoTotem(),
                new TargetEsp(), new HitboxVisualizer());
    }

    private static void attack(Entity target) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.attack(mc.player, target);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private static boolean ready() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen == null && !mc.player.isUsingItem() && mc.player.getAttackStrengthScale(0.5f) >= 1;
    }

    static final class KillAura extends Module {
        final Setting.Num range = add(new Setting.Num("Range", 3, 2, 4.5, 0.1));
        final Setting.Num fov = add(new Setting.Num("Field of view", 180, 30, 180, 5));
        final Setting.Bool hostile = add(new Setting.Bool("Hostile mobs", true));
        final Setting.Bool passive = add(new Setting.Bool("Passive mobs", false));
        final Setting.Bool rotate = add(new Setting.Bool("Rotate to target", true));
        private LivingEntity target;

        KillAura() { super("KillAura", "Attacks nearby mobs when your cooldown is ready", Category.COMBAT, true); }

        @Override public void onTick() {
            target = Targets.nearest(range.get(), fov.get(), hostile.get(), passive.get());
            if (target == null || !ready()) return;
            if (rotate.get()) Targets.face(target.getBoundingBox().getCenter(), 180);
            attack(target);
        }

        @Override protected void onDeactivate() { target = null; }
        @Override public String status() { return target == null ? null : target.getName().getString(); }
    }

    static final class TriggerBot extends Module {
        final Setting.Bool hostile = add(new Setting.Bool("Hostile mobs", true));
        final Setting.Bool passive = add(new Setting.Bool("Passive mobs", false));

        TriggerBot() { super("TriggerBot", "Attacks the mob under your crosshair", Category.COMBAT, true); }

        @Override public void onTick() {
            if (Minecraft.getInstance().hitResult instanceof EntityHitResult hit
                    && Targets.matches(hit.getEntity(), hostile.get(), passive.get()) && ready()) {
                attack(hit.getEntity());
            }
        }
    }

    static final class AimAssist extends Module {
        final Setting.Num range = add(new Setting.Num("Range", 4.5, 2, 8, 0.5));
        final Setting.Num fov = add(new Setting.Num("Field of view", 40, 5, 180, 5));
        final Setting.Num speed = add(new Setting.Num("Degrees per tick", 6, 1, 30, 1));
        final Setting.Bool holding = add(new Setting.Bool("Only while attacking", true));
        final Setting.Bool passive = add(new Setting.Bool("Passive mobs", false));

        AimAssist() { super("AimAssist", "Gently turns your aim toward a nearby mob", Category.COMBAT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null || holding.get() && !mc.options.keyAttack.isDown()) return;
            LivingEntity t = Targets.nearest(range.get(), fov.get(), true, passive.get());
            if (t != null) Targets.face(t.getBoundingBox().getCenter(), speed.asFloat());
        }
    }

    static final class AutoClicker extends Module {
        final Setting.Num cps = add(new Setting.Num("Clicks per second", 8, 1, 20, 1));
        private double budget;

        AutoClicker() { super("AutoClicker", "Repeats attacks on mobs while attack is held", Category.COMBAT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null || !mc.options.keyAttack.isDown()
                    || !(mc.hitResult instanceof EntityHitResult hit)
                    || !Targets.matches(hit.getEntity(), true, true)) {
                budget = 0;
                return;
            }
            budget += cps.get() / 20;
            while (budget >= 1) {
                attack(hit.getEntity());
                budget--;
            }
        }
    }

    static final class AutoTotem extends Module {
        final Setting.Num health = add(new Setting.Num("Equip below health", 20, 2, 20, 1));

        AutoTotem() { super("AutoTotem", "Keeps a totem in your off hand", Category.COMBAT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            if (!Inventories.idle() || mc.player.getHealth() > health.get()
                    || mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
            for (int i = 0; i < 36; i++) {
                if (!mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) continue;
                // Button 40 swaps the clicked slot with the off hand.
                Inventories.click(Inventories.menuSlot(i), 40, ClickType.SWAP);
                VantaClient.notify("Totem equipped");
                return;
            }
        }
    }

    static final class TargetEsp extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFFFF4D7A));
        final Setting.Num range = add(new Setting.Num("Range", 8, 3, 32, 1));

        TargetEsp() { super("Target ESP", "Rings the mob closest to your crosshair", Category.COMBAT, true); }

        @Override public void onWorldRender(float pt) {
            LivingEntity t = Targets.nearest(range.get(), 45, true, true);
            if (t == null) return;
            Vec3 base = t.getPosition(pt);
            double radius = t.getBbWidth() * 0.8;
            double y = base.y + t.getBbHeight() * (0.5 + 0.45 * Math.sin(System.currentTimeMillis() / 300.0));
            Vec3 last = new Vec3(base.x + radius, y, base.z);
            for (int i = 1; i <= 24; i++) {
                double a = Math.PI * 2 * i / 24;
                Vec3 next = new Vec3(base.x + Math.cos(a) * radius, y, base.z + Math.sin(a) * radius);
                Esp.line(last, next, color.get(), 3, false);
                last = next;
            }
        }
    }

    static final class HitboxVisualizer extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFFF5F5FF));
        final Setting.Num range = add(new Setting.Num("Range", 16, 4, 64, 4));

        HitboxVisualizer() { super("Hitbox Visualizer", "Outlines mob hitboxes", Category.COMBAT, true); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player || !(e instanceof LivingEntity) || e.distanceTo(mc.player) > range.get()) continue;
                AABB box = e.getBoundingBox().move(e.getPosition(pt).subtract(e.position()));
                Esp.box(box, color.get(), "Outline", 1.5f, 0, false);
            }
        }
    }
}

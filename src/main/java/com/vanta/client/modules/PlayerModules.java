package com.vanta.client.modules;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;
import com.vanta.client.utilities.Inventories;
import com.vanta.client.utilities.SortPlanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Player and movement utilities. */
public final class PlayerModules {
    /** Read by the camera mixin; 1 means no zoom. */
    private static float zoomDivisor = 1;

    private PlayerModules() { }

    public static float zoomDivisor() { return zoomDivisor; }

    public static void register(ModuleManager m) {
        m.register(new AutoSprint(), new ToggleSneak(), new SafeWalk(), new Step(), new ParkourAssist(), new Zoom(),
                new AutoTool(), new AutoEat(), new AutoArmor(), new InventorySorter());
    }

    static final class AutoSprint extends Module {
        AutoSprint() { super("AutoSprint", "Sprints whenever you move forward", Category.MOVEMENT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer p = mc.player;
            if (mc.options.keyUp.isDown() && !p.isShiftKeyDown() && !p.horizontalCollision
                    && !p.isUsingItem() && p.getFoodData().getFoodLevel() > 6) p.setSprinting(true);
        }
    }

    static final class ToggleSneak extends Module {
        ToggleSneak() { super("Sneak", "Holds sneak for you", Category.MOVEMENT, true); }

        @Override public void onTick() {
            Minecraft.getInstance().options.keyShift.setDown(true);
        }

        @Override protected void onDeactivate() { Minecraft.getInstance().options.keyShift.setDown(false); }
    }

    /** True when there is nothing to stand on just ahead of the player. */
    private static boolean edgeAhead(double lead) {
        LocalPlayer p = Minecraft.getInstance().player;
        Vec3 v = p.getDeltaMovement();
        BlockPos below = BlockPos.containing(p.getX() + v.x * lead, p.getY() - 0.6, p.getZ() + v.z * lead);
        return p.level().getBlockState(below).getCollisionShape(p.level(), below).isEmpty();
    }

    static final class SafeWalk extends Module {
        private boolean holding;

        SafeWalk() { super("Safe Walk", "Sneaks automatically at ledges", Category.MOVEMENT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            boolean need = mc.player.onGround() && edgeAhead(2);
            if (need || holding) mc.options.keyShift.setDown(need);
            holding = need;
        }

        @Override protected void onDeactivate() {
            if (holding) Minecraft.getInstance().options.keyShift.setDown(false);
            holding = false;
        }
    }

    static final class Step extends Module {
        final Setting.Num height = add(new Setting.Num("Height", 1, 0.6, 2.5, 0.1));

        Step() { super("Step", "Walk up full blocks without jumping", Category.MOVEMENT, true); }

        private void apply(double value) {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) return;
            var attribute = p.getAttribute(Attributes.STEP_HEIGHT);
            if (attribute != null && attribute.getBaseValue() != value) attribute.setBaseValue(value);
        }

        @Override public void onTick() { apply(height.get()); }
        @Override protected void onDeactivate() { apply(0.6); }
    }

    static final class ParkourAssist extends Module {
        ParkourAssist() { super("Parkour Assist", "Jumps at the edge of a block", Category.MOVEMENT, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer p = mc.player;
            if (p.onGround() && !p.isShiftKeyDown() && mc.options.keyUp.isDown() && edgeAhead(1)) p.jumpFromGround();
        }
    }

    static final class Zoom extends Module {
        final Setting.Num factor = add(new Setting.Num("Zoom factor", 4, 1.5, 10, 0.5));
        final Setting.Bool smooth = add(new Setting.Bool("Smooth", true));

        Zoom() { super("Zoom", "Spyglass-free zoom; bind a key to it", Category.MOVEMENT, false); }

        @Override public void onTick() {
            float target = factor.asFloat();
            zoomDivisor = smooth.get() ? zoomDivisor + (target - zoomDivisor) * 0.5f : target;
        }

        @Override protected void onDeactivate() { zoomDivisor = 1; }
    }

    static final class AutoTool extends Module {
        final Setting.Bool restore = add(new Setting.Bool("Switch back", true));
        private int previous = -1;

        AutoTool() { super("AutoTool", "Picks the fastest hotbar tool while mining", Category.PLAYER, true); }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            var inventory = mc.player.getInventory();
            if (mc.screen == null && mc.options.keyAttack.isDown()
                    && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                BlockState state = mc.level.getBlockState(hit.getBlockPos());
                int best = inventory.getSelectedSlot();
                float speed = inventory.getItem(best).getDestroySpeed(state);
                for (int i = 0; i < 9; i++) {
                    float s = inventory.getItem(i).getDestroySpeed(state);
                    if (s > speed) {
                        speed = s;
                        best = i;
                    }
                }
                if (best != inventory.getSelectedSlot()) {
                    if (previous < 0) previous = inventory.getSelectedSlot();
                    inventory.setSelectedSlot(best);
                }
            } else if (previous >= 0 && !mc.options.keyAttack.isDown()) {
                if (restore.get()) inventory.setSelectedSlot(previous);
                previous = -1;
            }
        }

        @Override protected void onDeactivate() { previous = -1; }
    }

    static final class AutoEat extends Module {
        final Setting.Num hunger = add(new Setting.Num("Eat at hunger", 14, 1, 19, 1));
        private boolean eating;
        private int previous = -1;

        AutoEat() { super("AutoEat", "Eats safe food from your hotbar", Category.PLAYER, true); }

        private static boolean edible(ItemStack s) {
            return s.has(DataComponents.FOOD) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE)
                    && !s.is(Items.POISONOUS_POTATO) && !s.is(Items.PUFFERFISH) && !s.is(Items.CHORUS_FRUIT)
                    && !s.is(Items.CHICKEN) && !s.is(Items.GOLDEN_APPLE) && !s.is(Items.ENCHANTED_GOLDEN_APPLE);
        }

        @Override public void onTick() {
            Minecraft mc = Minecraft.getInstance();
            var inventory = mc.player.getInventory();
            boolean hungry = mc.player.getFoodData().getFoodLevel() <= (eating ? 19 : hunger.asInt());
            if (mc.screen != null || !hungry) {
                stop();
                return;
            }
            if (!edible(mc.player.getMainHandItem())) {
                int slot = -1;
                for (int i = 0; i < 9 && slot < 0; i++) if (edible(inventory.getItem(i))) slot = i;
                if (slot < 0) {
                    stop();
                    return;
                }
                if (previous < 0) previous = inventory.getSelectedSlot();
                inventory.setSelectedSlot(slot);
            }
            eating = true;
            mc.options.keyUse.setDown(true);
        }

        private void stop() {
            Minecraft mc = Minecraft.getInstance();
            if (eating) mc.options.keyUse.setDown(false);
            eating = false;
            if (previous >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(previous);
            previous = -1;
        }

        @Override protected void onDeactivate() { stop(); }
    }

    static final class AutoArmor extends Module {
        private static final EquipmentSlot[] ARMOR = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        private int cooldown;

        AutoArmor() { super("AutoArmor", "Equips your strongest armor", Category.PLAYER, true); }

        private static double score(ItemStack stack, EquipmentSlot slot) {
            var equippable = stack.get(DataComponents.EQUIPPABLE);
            var modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
            if (equippable == null || equippable.slot() != slot || modifiers == null) return 0;
            double score = 0;
            for (var entry : modifiers.modifiers()) {
                if (entry.attribute().equals(Attributes.ARMOR)) score += entry.modifier().amount() * 10;
                if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) score += entry.modifier().amount();
            }
            // Among equal materials prefer enchanted pieces.
            return score > 0 && stack.isEnchanted() ? score + 0.5 : score;
        }

        @Override public void onTick() {
            if (cooldown-- > 0 || !Inventories.idle()) return;
            Minecraft mc = Minecraft.getInstance();
            for (int a = 0; a < ARMOR.length; a++) {
                ItemStack worn = mc.player.getItemBySlot(ARMOR[a]);
                // An elytra or other non-armor item is a deliberate choice; leave it.
                if (!worn.isEmpty() && score(worn, ARMOR[a]) == 0) continue;
                double best = score(worn, ARMOR[a]);
                int found = -1;
                for (int i = 0; i < 36; i++) {
                    double s = score(mc.player.getInventory().getItem(i), ARMOR[a]);
                    if (s > best) {
                        best = s;
                        found = i;
                    }
                }
                if (found < 0) continue;
                int armorSlot = 5 + a;
                // Three clicks: pick up the new piece, exchange with the worn one, put the old one back.
                Inventories.click(Inventories.menuSlot(found), 0, ClickType.PICKUP);
                Inventories.click(armorSlot, 0, ClickType.PICKUP);
                Inventories.click(Inventories.menuSlot(found), 0, ClickType.PICKUP);
                cooldown = 10;
                return;
            }
        }
    }

    /** One-shot: sorts the 27 main slots and turns itself off. The hotbar is left as it was. */
    static final class InventorySorter extends Module {
        private final ArrayDeque<SortPlanner.Swap> pending = new ArrayDeque<>();
        private boolean planned;

        InventorySorter() { super("Inventory Sorter", "Sorts your main inventory once", Category.PLAYER, true); }

        @Override public void onTick() {
            if (!Inventories.idle()) return;
            Minecraft mc = Minecraft.getInstance();
            if (!planned) {
                List<String> keys = new ArrayList<>();
                for (int i = 9; i < 36; i++) {
                    ItemStack s = mc.player.getInventory().getItem(i);
                    keys.add(s.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(s.getItem()) + "#"
                            + String.format("%03d", 999 - s.getCount()));
                }
                pending.addAll(SortPlanner.plan(keys));
                planned = true;
            }
            SortPlanner.Swap swap = pending.poll();
            if (swap == null) {
                VantaClient.notify("Inventory sorted");
                setEnabled(false);
                return;
            }
            // Route through hotbar slot 0 with number-key swaps, which never merges stacks.
            Inventories.click(9 + swap.a(), 0, ClickType.SWAP);
            Inventories.click(9 + swap.b(), 0, ClickType.SWAP);
            Inventories.click(9 + swap.a(), 0, ClickType.SWAP);
        }

        @Override protected void onDeactivate() {
            pending.clear();
            planned = false;
        }
    }
}

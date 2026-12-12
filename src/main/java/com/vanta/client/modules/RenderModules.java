package com.vanta.client.modules;

import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.ModuleManager;
import com.vanta.client.core.Setting;
import com.vanta.client.rendering.Esp;
import com.vanta.client.utilities.ChunkScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

public final class RenderModules {
    private RenderModules() { }

    public static void register(ModuleManager m) {
        m.register(
                new EntityEsp("Player ESP", "Highlights players through walls", 0xFF8055FF,
                        e -> e instanceof Player),
                new EntityEsp("Mob ESP", "Highlights mobs through walls", 0xFFFF5C5C,
                        e -> e instanceof Mob && e instanceof Enemy),
                new EntityEsp("Animal ESP", "Highlights passive mobs", 0xFF5CFF9D,
                        e -> e instanceof Mob && !(e instanceof Enemy)),
                new EntityEsp("Item ESP", "Highlights dropped items", 0xFF438BFF,
                        e -> e instanceof ItemEntity),
                new Nametags(), new StorageEsp(), new BlockEsp(), new HoleEsp(), new Trajectories(),
                new FullBright(), new BlockOutline(), new ChunkBorders(), new Breadcrumbs());
    }

    private static String distance(Vec3 at) {
        return (int) Math.sqrt(Minecraft.getInstance().player.distanceToSqr(at)) + "m";
    }

    static final class EntityEsp extends Module {
        interface Filter { boolean test(Entity e); }

        private final Filter filter;
        final Setting.Color color;
        final Setting.Mode style = add(new Setting.Mode("Style", "Both", "Outline", "Filled", "Both"));
        final Setting.Num fill = add(new Setting.Num("Fill opacity", 0.2, 0.05, 1, 0.05));
        final Setting.Num width = add(new Setting.Num("Line width", 2, 0.5, 6, 0.5));
        final Setting.Num range = add(new Setting.Num("Range", 64, 8, 256, 8));
        final Setting.Bool labels = add(new Setting.Bool("Distance labels", false));
        final Setting.Bool tracers = add(new Setting.Bool("Tracers", false));
        final Setting.Num tracerWidth = add(new Setting.Num("Tracer width", 1.5, 0.5, 6, 0.5));
        private int count;

        EntityEsp(String name, String description, int def, Filter filter) {
            super(name, description, Category.RENDER, true);
            this.filter = filter;
            color = add(new Setting.Color("Color", def));
        }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            double max = range.get() * range.get();
            count = 0;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player || !filter.test(e) || e.distanceToSqr(mc.player) > max) continue;
                count++;
                Vec3 at = e.getPosition(pt);
                AABB box = e.getBoundingBox().move(at.subtract(e.position()));
                Esp.box(box, color.get(), style.get(), width.asFloat(), fill.asFloat(), true);
                if (tracers.get()) Esp.tracer(box.getCenter(), color.get(), tracerWidth.asFloat(), pt);
                if (labels.get()) Esp.label(distance(at), new Vec3(at.x, box.maxY + 0.3, at.z), color.get());
            }
        }

        @Override public String status() { return count + " in range"; }
    }

    static final class Nametags extends Module {
        final Setting.Num range = add(new Setting.Num("Range", 48, 8, 128, 8));
        final Setting.Bool mobs = add(new Setting.Bool("Include mobs", false));
        final Setting.Bool health = add(new Setting.Bool("Health", true));
        final Setting.Bool armor = add(new Setting.Bool("Armor value", true));
        final Setting.Color color = add(new Setting.Color("Text color", 0xFFF5F5FF));

        Nametags() { super("Nametags", "Names, health and armor above entities", Category.RENDER, true); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player || !(e instanceof LivingEntity living) || e.distanceTo(mc.player) > range.get()
                        || !(e instanceof Player || mobs.get() && e instanceof Mob)) continue;
                StringBuilder text = new StringBuilder(e.getName().getString());
                if (health.get()) text.append("  ").append((int) Math.ceil(living.getHealth() + living.getAbsorptionAmount())).append(" HP");
                if (armor.get() && living.getArmorValue() > 0) text.append("  ").append(living.getArmorValue()).append(" AR");
                Vec3 at = e.getPosition(pt);
                Esp.label(text.toString(), new Vec3(at.x, at.y + e.getBbHeight() + 0.55, at.z), color.get());
            }
        }
    }

    /** Visits every block entity in loaded chunks around the player. */
    static void forStorage(int radius, BiConsumer<BlockPos, BlockEntity> action) {
        Minecraft mc = Minecraft.getInstance();
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) chunk.getBlockEntities().forEach(action);
            }
        }
    }

    static final class StorageEsp extends Module {
        final Setting.Num radius = add(new Setting.Num("Chunk radius", 6, 1, 16, 1));
        final Setting.Mode style = add(new Setting.Mode("Style", "Both", "Outline", "Filled", "Both"));
        final Setting.Num fill = add(new Setting.Num("Fill opacity", 0.2, 0.05, 1, 0.05));
        final Setting.Num width = add(new Setting.Num("Line width", 2, 0.5, 6, 0.5));
        final Setting.Bool tracers = add(new Setting.Bool("Tracers", false));
        final Setting.Bool chests = add(new Setting.Bool("Chests", true));
        final Setting.Color chestColor = add(new Setting.Color("Chest color", 0xFFFFB03A));
        final Setting.Bool shulkers = add(new Setting.Bool("Shulker boxes", true));
        final Setting.Color shulkerColor = add(new Setting.Color("Shulker color", 0xFFE05CFF));
        final Setting.Bool ender = add(new Setting.Bool("Ender chests", true));
        final Setting.Color enderColor = add(new Setting.Color("Ender color", 0xFF8055FF));
        final Setting.Bool barrels = add(new Setting.Bool("Barrels", true));
        final Setting.Color barrelColor = add(new Setting.Color("Barrel color", 0xFFC8864B));
        final Setting.Bool machines = add(new Setting.Bool("Furnaces and hoppers", false));
        final Setting.Color machineColor = add(new Setting.Color("Machine color", 0xFF9292AA));
        private int count;

        StorageEsp() { super("Storage ESP", "Chests, shulkers, barrels and more", Category.RENDER, true); }

        private int colorFor(BlockEntity be) {
            if (be instanceof ChestBlockEntity) return chests.get() ? chestColor.get() : 0;
            if (be instanceof ShulkerBoxBlockEntity) return shulkers.get() ? shulkerColor.get() : 0;
            if (be instanceof EnderChestBlockEntity) return ender.get() ? enderColor.get() : 0;
            if (be instanceof BarrelBlockEntity) return barrels.get() ? barrelColor.get() : 0;
            if (be instanceof AbstractFurnaceBlockEntity || be instanceof HopperBlockEntity
                    || be instanceof DispenserBlockEntity) return machines.get() ? machineColor.get() : 0;
            return 0;
        }

        @Override public void onWorldRender(float pt) {
            count = 0;
            forStorage(radius.asInt(), (pos, be) -> {
                int color = colorFor(be);
                if (color == 0) return;
                count++;
                AABB box = new AABB(pos).deflate(0.06);
                Esp.box(box, color, style.get(), width.asFloat(), fill.asFloat(), true);
                if (tracers.get()) Esp.tracer(box.getCenter(), color, 1, pt);
            });
        }

        @Override public String status() { return count + " found"; }
    }

    /** Also the visual block search: list any block ids to highlight. */
    static final class BlockEsp extends Module {
        final Setting.Text ids = add(new Setting.Text("Block ids", "diamond_ore, deepslate_diamond_ore, ancient_debris"));
        final Setting.Num radius = add(new Setting.Num("Chunk radius", 4, 1, 12, 1));
        final Setting.Color color = add(new Setting.Color("Color", 0xFF35E0E0));
        final Setting.Mode style = add(new Setting.Mode("Style", "Outline", "Outline", "Filled", "Both"));
        private final ChunkScanner scanner = new ChunkScanner();
        private String parsed;
        private final Set<Block> blocks = new HashSet<>();

        BlockEsp() { super("Block ESP", "X-ray style highlight of chosen blocks", Category.RENDER, true); }

        @Override public void onTick() {
            if (!ids.get().equals(parsed)) {
                parsed = ids.get();
                blocks.clear();
                for (String part : parsed.split(",")) {
                    Identifier id = Identifier.tryParse(part.trim());
                    if (id != null && !part.isBlank()) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(blocks::add);
                }
                blocks.remove(Blocks.AIR);
                scanner.clear();
            }
            if (!blocks.isEmpty()) scanner.tick(radius.asInt(), s -> blocks.contains(s.getBlock()));
        }

        @Override public void onWorldRender(float pt) {
            for (BlockPos pos : scanner.results()) {
                Esp.box(new AABB(pos).deflate(0.02), color.get(), style.get(), 2, 0.25f, true);
            }
        }

        @Override protected void onDeactivate() {
            scanner.clear();
            parsed = null;
        }

        @Override public String status() { return scanner.results().size() + " blocks"; }
    }

    static final class HoleEsp extends Module {
        final Setting.Num radius = add(new Setting.Num("Radius", 8, 3, 16, 1));
        final Setting.Color safe = add(new Setting.Color("Bedrock color", 0xFF4DFF88));
        final Setting.Color mixed = add(new Setting.Color("Obsidian color", 0xFFFFB03A));
        private record Hole(BlockPos pos, boolean bedrock) { }
        private List<Hole> holes = List.of();
        private int cooldown;

        HoleEsp() { super("Hole ESP", "One-block holes lined with bedrock or obsidian", Category.RENDER, true); }

        @Override public void onTick() {
            if (cooldown-- > 0) return;
            cooldown = 10;
            Minecraft mc = Minecraft.getInstance();
            int r = radius.asInt();
            List<Hole> found = new ArrayList<>();
            BlockPos origin = mc.player.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(origin.offset(-r, -4, -r), origin.offset(r, 2, r))) {
                if (!mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.above()).isAir()) continue;
                boolean bedrock = true, solid = true;
                for (Direction d : Direction.values()) {
                    if (d == Direction.UP) continue;
                    BlockState side = mc.level.getBlockState(p.relative(d));
                    if (side.is(Blocks.OBSIDIAN)) bedrock = false;
                    else if (!side.is(Blocks.BEDROCK)) solid = false;
                }
                if (solid) found.add(new Hole(p.immutable(), bedrock));
            }
            holes = found;
        }

        @Override public void onWorldRender(float pt) {
            for (Hole h : holes) {
                BlockPos p = h.pos();
                Esp.box(new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 0.1, p.getZ() + 1),
                        h.bedrock() ? safe.get() : mixed.get(), "Both", 2, 0.3f, true);
            }
        }

        @Override protected void onDeactivate() { holes = List.of(); }
    }

    static final class Trajectories extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFF438BFF));

        Trajectories() { super("Trajectories", "Predicts bow and throwable paths", Category.RENDER, true); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            ItemStack held = mc.player.getMainHandItem();
            double speed, gravity;
            if (held.is(Items.BOW) && mc.player.isUsingItem()) {
                speed = 3 * BowItem.getPowerForTime(mc.player.getTicksUsingItem());
                gravity = 0.05;
            } else if (held.is(Items.ENDER_PEARL) || held.is(Items.SNOWBALL) || held.is(Items.EGG)) {
                speed = 1.5;
                gravity = 0.03;
            } else {
                return;
            }
            Vec3 pos = mc.player.getEyePosition(pt).subtract(0, 0.1, 0);
            Vec3 velocity = mc.player.getViewVector(pt).scale(speed);
            for (int i = 0; i < 120; i++) {
                Vec3 next = pos.add(velocity);
                BlockHitResult hit = mc.level.clip(new ClipContext(pos, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                boolean landed = hit.getType() != HitResult.Type.MISS;
                if (landed) next = hit.getLocation();
                if (i > 0) Esp.line(pos, next, color.get(), 2, false);
                if (landed) {
                    Esp.box(AABB.ofSize(next, 0.3, 0.3, 0.3), color.get(), "Both", 2, 0.4f, true);
                    return;
                }
                pos = next;
                velocity = velocity.scale(0.99).subtract(0, gravity, 0);
            }
        }
    }

    static final class FullBright extends Module {
        private boolean applied;

        FullBright() { super("FullBright", "See clearly in the dark", Category.RENDER, true); }

        @Override public void onTick() {
            var player = Minecraft.getInstance().player;
            // Never replace a real Night Vision effect the player already has.
            if (!player.hasEffect(MobEffects.NIGHT_VISION)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,
                        MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
                applied = true;
            }
        }

        @Override protected void onDeactivate() {
            var player = Minecraft.getInstance().player;
            if (applied && player != null) player.removeEffect(MobEffects.NIGHT_VISION);
            applied = false;
        }
    }

    static final class BlockOutline extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFF8055FF));
        final Setting.Mode style = add(new Setting.Mode("Style", "Both", "Outline", "Filled", "Both"));
        final Setting.Num width = add(new Setting.Num("Line width", 2.5, 0.5, 6, 0.5));

        BlockOutline() { super("Block Outline", "Colored outline on the targeted block", Category.RENDER, false); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                Esp.box(new AABB(hit.getBlockPos()).inflate(0.004), color.get(), style.get(),
                        width.asFloat(), 0.2f, false);
            }
        }
    }

    static final class ChunkBorders extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFF438BFF));
        final Setting.Num radius = add(new Setting.Num("Chunk radius", 1, 0, 4, 1));

        ChunkBorders() { super("Chunk Borders", "Vertical lines at chunk corners", Category.RENDER, false); }

        @Override public void onWorldRender(float pt) {
            Minecraft mc = Minecraft.getInstance();
            int r = radius.asInt();
            int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
            double y = mc.player.getY();
            for (int x = cx - r; x <= cx + r + 1; x++) {
                for (int z = cz - r; z <= cz + r + 1; z++) {
                    Esp.line(new Vec3(x * 16, y - 32, z * 16), new Vec3(x * 16, y + 32, z * 16), color.get(), 2, false);
                }
            }
        }
    }

    static final class Breadcrumbs extends Module {
        final Setting.Color color = add(new Setting.Color("Color", 0xFF8055FF));
        final Setting.Num length = add(new Setting.Num("Points", 600, 100, 4000, 100));
        final Setting.Bool through = add(new Setting.Bool("Show through walls", false));
        private final ArrayDeque<Vec3> trail = new ArrayDeque<>();

        Breadcrumbs() { super("Breadcrumbs", "Draws the path you have walked", Category.RENDER, false); }

        @Override public void onTick() {
            Vec3 now = Minecraft.getInstance().player.position().add(0, 0.1, 0);
            Vec3 last = trail.peekLast();
            // A large jump is a teleport or respawn; do not draw a line across it.
            if (last != null && last.distanceToSqr(now) > 64) trail.clear();
            if (last == null || last.distanceToSqr(now) > 0.25) trail.addLast(now);
            while (trail.size() > length.asInt()) trail.removeFirst();
        }

        @Override public void onWorldRender(float pt) {
            Vec3 previous = null;
            for (Vec3 point : trail) {
                if (previous != null) Esp.line(previous, point, color.get(), 2, through.get());
                previous = point;
            }
        }

        @Override protected void onDeactivate() { trail.clear(); }
    }
}

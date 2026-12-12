package com.vanta.client.utilities;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

public final class Targets {
    private Targets() { }

    public static boolean matches(Entity e, boolean hostile, boolean passive) {
        if (!(e instanceof Mob) || !e.isAlive()) return false;
        return e instanceof Enemy ? hostile : passive;
    }

    /** Nearest visible mob within reach and within maxAngle degrees of the crosshair. */
    public static LivingEntity nearest(double range, double maxAngle, boolean hostile, boolean passive) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity best = null;
        double bestDistance = range * range;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!matches(e, hostile, passive)) continue;
            // Distance to the closest point of the hitbox, not the feet.
            double d = e.getBoundingBox().distanceToSqr(eye);
            if (d > bestDistance || !mc.player.hasLineOfSight(e)) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye).normalize();
            if (Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, to.dot(look))))) > maxAngle) continue;
            best = (LivingEntity) e;
            bestDistance = d;
        }
        return best;
    }

    /** Turns the player toward a point by at most maxStep degrees. */
    public static void face(Vec3 point, float maxStep) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 d = point.subtract(mc.player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        float dy = ((yaw - mc.player.getYRot()) % 360 + 540) % 360 - 180;
        float dp = pitch - mc.player.getXRot();
        mc.player.setYRot(mc.player.getYRot() + Math.max(-maxStep, Math.min(maxStep, dy)));
        mc.player.setXRot(Math.max(-90, Math.min(90, mc.player.getXRot() + Math.max(-maxStep, Math.min(maxStep, dp)))));
    }
}

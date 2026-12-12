package com.vanta.client.rendering;

import com.vanta.client.utilities.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Thin wrapper over the vanilla 1.21.11 gizmo renderer. Only valid inside a world render callback. */
public final class Esp {
    private Esp() { }

    /** style: "Outline", "Filled" or "Both". */
    public static void box(AABB box, int color, String style, float width, float fillOpacity, boolean throughWalls) {
        int fill = Colors.alpha(color, fillOpacity);
        GizmoStyle gizmo = switch (style) {
            case "Filled" -> GizmoStyle.fill(fill);
            case "Both" -> GizmoStyle.strokeAndFill(color, width, fill);
            default -> GizmoStyle.stroke(color, width);
        };
        var props = Gizmos.cuboid(box, gizmo);
        if (throughWalls) props.setAlwaysOnTop();
    }

    public static void line(Vec3 from, Vec3 to, int color, float width, boolean throughWalls) {
        var props = Gizmos.line(from, to, color, width);
        if (throughWalls) props.setAlwaysOnTop();
    }

    public static void tracer(Vec3 target, int color, float width, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 look = mc.player.getViewVector(partialTick);
        if (mc.options.getCameraType().isMirrored()) look = look.scale(-1);
        line(mc.gameRenderer.getMainCamera().position().add(look.scale(0.5)), target, color, width, true);
    }

    /** Text that keeps a readable size as the distance grows. */
    public static void label(String text, Vec3 at, int color) {
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().position().distanceTo(at);
        float scale = (float) (0.4 * Math.max(1, distance / 10));
        Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(color).withScale(scale)).setAlwaysOnTop();
    }
}

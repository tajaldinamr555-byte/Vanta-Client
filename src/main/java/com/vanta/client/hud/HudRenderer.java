package com.vanta.client.hud;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Module;
import com.vanta.client.core.Notifications;
import com.vanta.client.gui.Draw;
import com.vanta.client.utilities.Colors;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.List;

public final class HudRenderer {
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>(), RIGHT = new ArrayDeque<>();
    private static boolean leftDown, rightDown;

    private HudRenderer() { }

    public static int leftCps() { return count(LEFT); }
    public static int rightCps() { return count(RIGHT); }

    private static int count(ArrayDeque<Long> clicks) {
        long cutoff = System.currentTimeMillis() - 1000;
        while (!clicks.isEmpty() && clicks.peekFirst() < cutoff) clicks.removeFirst();
        return clicks.size();
    }

    public static boolean mouseDown(int button) {
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), button) == GLFW.GLFW_PRESS;
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean l = mouseDown(0), r = mouseDown(1);
        if (l && !leftDown) LEFT.addLast(System.currentTimeMillis());
        if (r && !rightDown) RIGHT.addLast(System.currentTimeMillis());
        leftDown = l;
        rightDown = r;

        // The vanilla debug screen and the HUD editor draw their own content.
        if (mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;
        for (Module m : VantaClient.modules.all()) {
            if (m instanceof HudModule hud && hud.active() && !(mc.screen instanceof com.vanta.client.gui.HudEditor)) {
                VantaClient.modules.guard(hud, x -> hud.render(g, g.guiWidth(), g.guiHeight(), false));
            }
        }
        notifications(g);
    }

    public static void notifications(GuiGraphics g) {
        var theme = VantaClient.settings;
        long now = System.currentTimeMillis();
        long fade = Math.max(1, (long) (200 / theme.animationSpeed.get()));
        boolean right = theme.corner.get().endsWith("right"), bottom = theme.corner.get().startsWith("Bottom");
        List<Notifications.Note> notes = VantaClient.notifications.visible(now);
        for (int i = 0; i < notes.size(); i++) {
            Notifications.Note note = notes.get(i);
            float v = note.visibility(now, fade);
            if (v <= 0.02f) continue;
            int w = Draw.font().width(note.text()) + 20, h = 20;
            int slide = theme.animation.is("Slide") ? (int) ((1 - v) * (w + 8)) : 0;
            int x = right ? g.guiWidth() - w - 6 + slide : 6 - slide;
            int y = bottom ? g.guiHeight() - 30 - i * 24 : 6 + i * 24;
            Draw.glow(g, x, y, w, h, 5, theme.accent.get(), v * 0.6f);
            Draw.round(g, x, y, w, h, 5, Colors.alpha(theme.panel.get(), v));
            float left = 1 - (now - note.created()) / (float) note.duration();
            Draw.round(g, x + 6, y + h - 3, (int) ((w - 12) * left), 2, 1,
                    Colors.alpha(theme.accent.get(), v), Colors.alpha(theme.secondary.get(), v));
            Draw.text(g, note.text(), x + 10, y + 6, Colors.alpha(theme.text.get(), v));
        }
    }
}

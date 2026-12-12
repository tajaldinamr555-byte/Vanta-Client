package com.vanta.client.gui;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Module;
import com.vanta.client.hud.HudModule;
import com.vanta.client.utilities.Colors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag to move, scroll to resize, right click to hide. */
public final class HudEditor extends Screen {
    private HudModule dragging;
    private double grabX, grabY;

    public HudEditor() { super(Component.literal("Vanta HUD editor")); }

    private HudModule at(double mx, double my) {
        HudModule found = null;
        for (Module m : VantaClient.modules.all()) {
            if (!(m instanceof HudModule h) || !h.enabled()) continue;
            int x = h.screenX(width), y = h.screenY(height);
            if (mx >= x && my >= y && mx < x + h.width * h.scale.get() && my < y + h.height * h.scale.get()) found = h;
        }
        return found;
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0x66000000);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        var theme = VantaClient.settings;
        Draw.rect(g, width / 2, 0, 1, height, 0x30FFFFFF);
        Draw.rect(g, 0, height / 2, width, 1, 0x30FFFFFF);
        for (Module m : VantaClient.modules.all()) {
            if (!(m instanceof HudModule h) || !h.enabled() || minecraft.player == null) continue;
            h.render(g, width, height, true);
            int x = h.screenX(width), y = h.screenY(height);
            int w = (int) (h.width * h.scale.get()), ht = (int) (h.height * h.scale.get());
            int c = h == dragging || h == at(mouseX, mouseY) ? theme.accent.get()
                    : Colors.alpha(theme.accent.get(), 0.35f);
            Draw.rect(g, x - 1, y - 1, w + 2, 1, c);
            Draw.rect(g, x - 1, y + ht, w + 2, 1, c);
            Draw.rect(g, x - 1, y, 1, ht, c);
            Draw.rect(g, x + w, y, 1, ht, c);
        }
        String hint = "Drag to move  |  Scroll to resize  |  Right click to hide  |  Esc to finish";
        Draw.text(g, hint, (width - Draw.font().width(hint)) / 2, height - 48, theme.text.get());
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        HudModule h = at(event.x(), event.y());
        if (h == null) return false;
        if (event.button() == 1) {
            h.setEnabled(false);
        } else {
            dragging = h;
            grabX = event.x() - h.screenX(width);
            grabY = event.y() - h.screenY(height);
        }
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return false;
        double freeW = Math.max(1, width - dragging.width * dragging.scale.get());
        double freeH = Math.max(1, height - dragging.height * dragging.scale.get());
        dragging.x.set((event.x() - grabX) / freeW);
        dragging.y.set((event.y() - grabY) / freeH);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        HudModule h = at(mx, my);
        if (h == null) return false;
        h.scale.set(h.scale.get() + Math.signum(sy) * 0.1);
        return true;
    }

    @Override public void onClose() {
        VantaClient.saveNow();
        minecraft.setScreen(new ClickGui());
    }

    @Override public boolean isPauseScreen() { return false; }
}

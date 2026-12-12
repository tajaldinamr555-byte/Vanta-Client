package com.vanta.client.hud;

import com.vanta.client.VantaClient;
import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.Setting;
import com.vanta.client.gui.Draw;
import com.vanta.client.utilities.Colors;
import net.minecraft.client.gui.GuiGraphics;

/** A movable, scalable overlay element. Position is stored as a fraction of the screen. */
public abstract class HudModule extends Module {
    public final Setting<Double> x, y;
    public final Setting.Num scale = add(new Setting.Num("Size", 1, 0.5, 3, 0.1));
    public final Setting.Color color = add(new Setting.Color("Text color", 0xFFF5F5FF));
    public final Setting.Num backdrop = add(new Setting.Num("Background opacity", 0.6, 0, 1, 0.05));
    /** Unscaled size from the last draw, used by the editor. */
    public int width = 40, height = 12;

    protected HudModule(String name, String description, double defaultX, double defaultY) {
        super(name, description, Category.HUD, false);
        x = add(new Setting.Num("X", defaultX, 0, 1, 0.001)).hide();
        y = add(new Setting.Num("Y", defaultY, 0, 1, 0.001)).hide();
    }

    /** Draws at the origin and updates width and height. preview is true inside the editor. */
    protected abstract void draw(GuiGraphics g, boolean preview);

    public int screenX(int screenWidth) {
        return (int) Math.round(x.get() * Math.max(0, screenWidth - width * scale.get()));
    }

    public int screenY(int screenHeight) {
        return (int) Math.round(y.get() * Math.max(0, screenHeight - height * scale.get()));
    }

    public void render(GuiGraphics g, int screenWidth, int screenHeight, boolean preview) {
        g.pose().pushMatrix();
        g.pose().translate(screenX(screenWidth), screenY(screenHeight));
        g.pose().scale(scale.asFloat(), scale.asFloat());
        draw(g, preview);
        g.pose().popMatrix();
    }

    protected void panel(GuiGraphics g, int w, int h) {
        width = w;
        height = h;
        var theme = VantaClient.settings;
        Draw.round(g, 0, 0, w, h, 4, Colors.alpha(theme.background.get(), backdrop.asFloat()));
        Draw.rect(g, 0, 3, 1, h - 6, Colors.alpha(theme.accent.get(), Math.min(1, backdrop.asFloat() * 2)));
    }

    protected void lines(GuiGraphics g, String... lines) {
        int w = 0;
        for (String s : lines) w = Math.max(w, Draw.font().width(s));
        panel(g, w + 10, lines.length * 10 + 5);
        for (int i = 0; i < lines.length; i++) Draw.text(g, lines[i], 6, 4 + i * 10, color.get());
    }
}

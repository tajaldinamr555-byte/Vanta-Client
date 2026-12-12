package com.vanta.client.gui;

import com.vanta.client.utilities.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Rounded and gradient primitives built from vanilla fills. */
public final class Draw {
    private Draw() { }

    public static Font font() { return Minecraft.getInstance().font; }

    public static void rect(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, color);
    }

    /** Rounded rectangle with a horizontal gradient and softened corner pixels. */
    public static void round(GuiGraphics g, int x, int y, int w, int h, int r, int left, int right) {
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (left == right) {
            rect(g, x, y + r, w, h - 2 * r, left);
            for (int i = 0; i < r; i++) row(g, x, w, y + i, y + h - 1 - i, inset(r, i), left);
            return;
        }
        int slices = Math.max(1, Math.min(32, w / 3));
        for (int s = 0; s < slices; s++) {
            int x0 = x + w * s / slices, x1 = x + w * (s + 1) / slices;
            int color = Colors.lerp(left, right, (s + 0.5f) / slices);
            for (int cx = x0; cx < x1; ) {
                int edge = Math.min(cx - x, x + w - 1 - cx);
                if (edge >= r) {
                    int end = Math.min(x1, x + w - r);
                    rect(g, cx, y, end - cx, h, color);
                    cx = Math.max(end, cx + 1);
                } else {
                    int cut = (int) Math.round(inset(r, edge));
                    rect(g, cx, y + cut, 1, h - 2 * cut, color);
                    cx++;
                }
            }
        }
    }

    public static void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        round(g, x, y, w, h, r, color, color);
    }

    private static double inset(int r, int i) {
        double dy = r - i - 0.5;
        return r - Math.sqrt(r * r - dy * dy);
    }

    private static void row(GuiGraphics g, int x, int w, int top, int bottom, double inset, int color) {
        int whole = (int) Math.ceil(inset);
        float coverage = (float) (whole - inset);
        int soft = Colors.alpha(color, coverage);
        for (int y : new int[]{top, bottom}) {
            rect(g, x + whole, y, w - 2 * whole, 1, color);
            if (coverage > 0.05f && whole > 0) {
                rect(g, x + whole - 1, y, 1, 1, soft);
                rect(g, x + w - whole, y, 1, 1, soft);
            }
        }
    }

    /** Layered translucent outlines that read as a soft glow. */
    public static void glow(GuiGraphics g, int x, int y, int w, int h, int r, int color, float strength) {
        for (int i = 3; i >= 1; i--) {
            round(g, x - i, y - i, w + 2 * i, h + 2 * i, r + i, Colors.alpha(color, strength * 0.09f * (4 - i)));
        }
    }

    public static void text(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(font(), text, x, y, color, false);
    }

    public static String fit(String text, int width) {
        if (font().width(text) <= width) return text;
        return font().plainSubstrByWidth(text, Math.max(0, width - font().width("..."))) + "...";
    }
}

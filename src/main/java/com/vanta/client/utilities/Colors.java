package com.vanta.client.utilities;

public final class Colors {
    private Colors() { }

    public static int alpha(int argb, float mul) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, mul)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int withAlpha(int argb, int a) { return (a << 24) | (argb & 0xFFFFFF); }

    public static int lerp(int from, int to, float t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = (from >>> shift) & 0xFF, b = (to >>> shift) & 0xFF;
            out |= (Math.round(a + (b - a) * t) & 0xFF) << shift;
        }
        return out;
    }

    /** Returns {hue, saturation, brightness}, each 0..1. */
    public static float[] toHsb(int argb) {
        return java.awt.Color.RGBtoHSB((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, null);
    }

    public static int fromHsb(float h, float s, float b, int alpha) {
        return withAlpha(java.awt.Color.HSBtoRGB(h, s, b), alpha);
    }
}

package com.vanta.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.vanta.client.VantaClient;
import com.vanta.client.core.Category;
import com.vanta.client.core.Module;
import com.vanta.client.core.Setting;
import com.vanta.client.modules.ClientSettings;
import com.vanta.client.modules.WorldModules;
import com.vanta.client.utilities.Anim;
import com.vanta.client.utilities.Clusters;
import com.vanta.client.utilities.Colors;
import com.vanta.client.utilities.WaypointStore;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The main window. It is immediate-mode: each frame draws the interface and records the clickable
 * regions, so what is drawn and what responds to the mouse cannot drift apart.
 */
public final class ClickGui extends Screen {
    private static final int SIDEBAR = 112, HEADER = 34;
    private static final String[] FILTERS = {"All", "Favorites", "Recent", "Enabled"};

    private static String page = "Combat";

    private record Hit(int x, int y, int w, int h, IntClick action) {
        boolean contains(double px, double py) { return px >= x && py >= y && px < x + w && py < y + h; }
    }

    private interface IntClick { void click(int button, double mx, double my); }

    /** A text box. The value survives redraws; submit runs on Enter. */
    private static final class Field {
        String value = "";
        Consumer<String> change = s -> { };
    }

    private final List<Hit> hits = new ArrayList<>();
    private final Map<Object, Anim> anims = new HashMap<>();
    private final Anim open = new Anim(0), scroll = new Anim(0), panelSlide = new Anim(0), pageFade = new Anim(0);
    private final Field search = new Field(), profileName = new Field(), waypointName = new Field();
    private final Map<Setting<?>, Field> settingFields = new HashMap<>();

    private int wx, wy, ww, wh, mx, my;
    private int[] clip;
    private float scrollTarget, contentHeight, panelScroll, panelHeight;
    private float fade = 1;
    private boolean closing;
    private Module selected, shown;
    private Setting.Key listening;
    private Setting<?> expanded;
    private Field focused;
    private BiConsumer<Double, Double> drag;
    private String tooltip;
    private String renaming;

    public ClickGui() { super(Component.literal("Vanta Client")); }

    private static ClientSettings theme() { return VantaClient.settings; }

    private float scale() { return theme().guiScale.asFloat(); }

    private int c(int argb) { return Colors.alpha(argb, fade); }

    private float anim(Object key, boolean on, float speed) {
        Anim a = anims.computeIfAbsent(key, k -> new Anim(on ? 1 : 0));
        return a.update(on ? 1 : 0, speed * theme().animationSpeed.asFloat());
    }

    // ---------------------------------------------------------------- frame

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (theme().blur.get() && !closing) renderBlurredBackground(g);
        g.fill(0, 0, width, height, Colors.alpha(0x88000000, open.value()));
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float speed = theme().animationSpeed.asFloat();
        fade = open.update(closing ? 0 : 1, 14 * speed);
        if (closing && fade < 0.03f) {
            minecraft.setScreen(null);
            return;
        }
        float s = scale();
        int sw = (int) (width / s), sh = (int) (height / s);
        mx = (int) (mouseX / s);
        my = (int) (mouseY / s);
        ww = Math.min((int) (double) theme().windowW.get(), sw - 8);
        wh = Math.min((int) (double) theme().windowH.get(), sh - 8);
        wx = theme().windowX.get() < 0 ? (sw - ww) / 2 : (int) (double) theme().windowX.get();
        wy = theme().windowY.get() < 0 ? (sh - wh) / 2 : (int) (double) theme().windowY.get();
        wx = Math.max(0, Math.min(wx, sw - ww));
        wy = Math.max(0, Math.min(wy, sh - wh));

        hits.clear();
        clip = null;
        tooltip = null;

        g.pose().pushMatrix();
        g.pose().scale(s, s);
        // Subtle zoom around the window centre while opening and closing.
        float zoom = 0.94f + 0.06f * fade;
        g.pose().translate((wx + ww / 2f) * (1 - zoom), (wy + wh / 2f) * (1 - zoom));
        g.pose().scale(zoom, zoom);

        Draw.glow(g, wx, wy, ww, wh, 10, theme().accent.get(), fade);
        Draw.round(g, wx, wy, ww, wh, 10, c(Colors.alpha(theme().background.get(), theme().opacity.asFloat())));
        // Header drag region goes first so controls drawn on top of it win.
        hit(wx, wy, ww, HEADER, (b, px, py) -> {
            double gx = px - wx, gy = py - wy;
            drag = (nx, ny) -> {
                theme().windowX.set(Math.max(0, nx - gx));
                theme().windowY.set(Math.max(0, ny - gy));
            };
        });
        sidebar(g);
        header(g);
        body(g);
        modulePanel(g);
        resizeGrip(g);
        if (tooltip != null) tooltip(g, sw);
        g.pose().popMatrix();
    }

    private void sidebar(GuiGraphics g) {
        Draw.round(g, wx + 4, wy + 4, SIDEBAR - 4, wh - 8, 8, c(theme().panel.get()));
        Draw.round(g, wx + 14, wy + 12, 14, 14, 4, c(theme().accent.get()), c(theme().secondary.get()));
        Draw.text(g, "V", wx + 18, wy + 15, c(0xFFFFFFFF));
        Draw.text(g, "VANTA", wx + 34, wy + 15, c(theme().text.get()));
        Category[] categories = Category.values();
        int step = Math.max(12, Math.min(22, (wh - 46) / categories.length));
        for (int i = 0; i < categories.length; i++) {
            Category cat = categories[i];
            int y = wy + 36 + i * step;
            boolean current = page.equals(cat.title) && search.value.isEmpty();
            float on = anim("nav" + cat, current, 14);
            float hover = anim("navh" + cat, inside(wx + 8, y, SIDEBAR - 12, step - 1), 18);
            if (on + hover > 0.01f) {
                Draw.round(g, wx + 8, y, SIDEBAR - 12, step - 1, 5,
                        c(Colors.alpha(theme().accent.get(), 0.35f * on + 0.12f * hover)),
                        c(Colors.alpha(theme().secondary.get(), 0.18f * on + 0.06f * hover)));
            }
            Draw.round(g, wx + 10, y + 3, 2, step - 7, 1, c(Colors.alpha(theme().accent.get(), on)));
            icon(g, cat, wx + 17, y + (step - 9) / 2, c(Colors.lerp(theme().subtext.get(), theme().accent.get(), on)));
            Draw.text(g, cat.title, wx + 30, y + (step - 9) / 2,
                    c(Colors.lerp(theme().subtext.get(), theme().text.get(), Math.max(on, hover))));
            hit(wx + 8, y, SIDEBAR - 12, step, (b, px, py) -> goTo(cat.title));
        }
    }

    private void goTo(String next) {
        page = next;
        search.value = "";
        scrollTarget = 0;
        selected = null;
        anims.remove("fade");
        pageFade.update(0, 1000, System.nanoTime() - 1_000_000_000L);
    }

    /** Original 9x9 pixel icons, drawn in code so they follow the theme. */
    private void icon(GuiGraphics g, Category cat, int x, int y, int color) {
        String[] rows = switch (cat) {
            case COMBAT -> new String[]{"......###", ".....####", "....###..", "#..###...", "####.....", ".###.....", ".####....", "###.#....", "##......."};
            case MOVEMENT -> new String[]{".#...#...", "..#...#..", "...#...#.", "....#...#", "...#...#.", "..#...#..", ".#...#...", ".........", "........."};
            case RENDER -> new String[]{".........", "..#####..", ".#..#..#.", "#..###..#", "#..###..#", ".#..#..#.", "..#####..", ".........", "........."};
            case WORLD -> new String[]{"..#####..", ".#..#..#.", "#...#...#", "#########", "#...#...#", "#########", "#...#...#", ".#..#..#.", "..#####.."};
            case PLAYER -> new String[]{"...###...", "..#####..", "..#####..", "...###...", ".........", ".#######.", "#########", "#########", "........."};
            case MISC -> new String[]{".........", ".........", ".........", "##.##.##.", "##.##.##.", ".........", ".........", ".........", "........."};
            case HUD -> new String[]{"#########", "#.......#", "#.###...#", "#.......#", "#.....###", "#########", "...###...", "..#####..", "........."};
            case CONFIGS -> new String[]{"########.", "#.####.##", "#.####..#", "#.......#", "#.#####.#", "#.#...#.#", "#.#####.#", "#########", "........."};
            case SETTINGS -> new String[]{"....#....", ".#.###.#.", "..#####..", ".###.###.", "###...###", ".###.###.", "..#####..", ".#.###.#.", "....#...."};
        };
        for (int r = 0; r < rows.length; r++) {
            for (int i = 0; i < 9; i++) if (rows[r].charAt(i) == '#') Draw.rect(g, x + i, y + r, 1, 1, color);
        }
    }

    private void header(GuiGraphics g) {
        String title = search.value.isEmpty() ? page : "Search";
        Draw.text(g, title, wx + SIDEBAR + 10, wy + 14, c(theme().text.get()));
        int sw = Math.min(130, ww - SIDEBAR - 200);
        if (sw > 40) textField(g, search, "search", wx + ww - sw - 10, wy + 9, sw, "Search...");
        int fx = wx + SIDEBAR + 16 + Draw.font().width("Configurations");
        for (String filter : FILTERS) {
            int w = Draw.font().width(filter) + 8;
            if (fx + w > wx + ww - sw - 16) break;
            boolean current = page.equals(filter);
            Draw.round(g, fx, wy + 10, w, 15, 7, c(current ? theme().accent.get() : theme().panel.get()));
            Draw.text(g, filter, fx + 4, wy + 14, c(current ? 0xFFFFFFFF : theme().subtext.get()));
            hit(fx, wy + 10, w, 15, (b, px, py) -> goTo(filter));
            fx += w + 4;
        }
    }

    private void resizeGrip(GuiGraphics g) {
        for (int i = 0; i < 3; i++) Draw.rect(g, wx + ww - 5 - i * 3, wy + wh - 5, 2, 2, c(theme().subtext.get()));
        for (int i = 1; i < 3; i++) Draw.rect(g, wx + ww - 5, wy + wh - 5 - i * 3, 2, 2, c(theme().subtext.get()));
        hit(wx + ww - 14, wy + wh - 14, 14, 14, (b, px, py) -> {
            // Pin the top-left corner so resizing does not re-centre the window.
            theme().windowX.set((double) wx);
            theme().windowY.set((double) wy);
            drag = (nx, ny) -> {
                theme().windowW.set(nx - wx);
                theme().windowH.set(ny - wy);
            };
        });
    }

    // ---------------------------------------------------------------- body

    private void body(GuiGraphics g) {
        int x = wx + SIDEBAR + 8, y = wy + HEADER, w = ww - SIDEBAR - 16, h = wh - HEADER - 10;
        float max = Math.max(0, contentHeight - h);
        scrollTarget = Math.max(0, Math.min(scrollTarget, max));
        float offset = scroll.update(scrollTarget, 16 * theme().animationSpeed.asFloat());
        float appear = pageFade.update(1, 12 * theme().animationSpeed.asFloat());

        float saved = fade;
        fade *= 0.3f + 0.7f * appear;
        startClip(g, x, y, w, h);
        int top = y - (int) offset + (int) ((1 - appear) * 10);
        int end;
        if (!search.value.isEmpty()) {
            end = cards(g, VantaClient.modules.search(search.value), x, top, w);
        } else if (page.equals(Category.CONFIGS.title)) {
            end = configPage(g, x, top, w);
        } else if (page.equals(Category.SETTINGS.title)) {
            end = settingsPage(g, x, top, w);
        } else {
            end = modulesPage(g, x, top, w);
        }
        contentHeight = end - top;
        endClip(g);
        fade = saved;

        if (max > 0) {
            int bar = Math.max(16, (int) (h * h / contentHeight));
            Draw.round(g, wx + ww - 6, y + (int) ((h - bar) * Math.min(1, offset / max)), 2, bar, 1,
                    c(Colors.alpha(theme().accent.get(), 0.7f)));
        }
    }

    private int modulesPage(GuiGraphics g, int x, int y, int w) {
        List<Module> list = switch (page) {
            case "All" -> VantaClient.modules.all();
            case "Favorites" -> VantaClient.modules.all().stream().filter(Module::favorite).toList();
            case "Recent" -> VantaClient.modules.recent();
            case "Enabled" -> VantaClient.modules.all().stream().filter(Module::enabled).toList();
            default -> VantaClient.modules.all().stream().filter(m -> m.category.title.equals(page)).toList();
        };
        if (page.equals(Category.HUD.title)) {
            button(g, x, y, 110, "Edit HUD layout", true, () -> minecraft.setScreen(new HudEditor()));
            y += 22;
        }
        y = cards(g, list, x, y, w);
        if (page.equals(Category.WORLD.title)) y = waypointSection(g, x, y + 4, w);
        return y;
    }

    private int cards(GuiGraphics g, List<Module> all, int x, int y, int w) {
        List<Module> list = all.stream().filter(Module::toggleable).toList();
        if (list.isEmpty()) {
            Draw.text(g, "Nothing here yet", x + 4, y + 8, c(theme().subtext.get()));
            return y + 24;
        }
        int columns = Math.max(1, w / 180);
        int cw = (w - (columns - 1) * 6) / columns, ch = 50;
        for (int i = 0; i < list.size(); i++) {
            card(g, list.get(i), x + (i % columns) * (cw + 6), y + (i / columns) * (ch + 6), cw, ch);
        }
        return y + ((list.size() + columns - 1) / columns) * (ch + 6);
    }

    private void card(GuiGraphics g, Module m, int x, int y, int w, int h) {
        boolean hovered = inside(x, y, w, h);
        float hover = anim("card" + m.id, hovered, 14);
        float on = anim("on" + m.id, m.enabled(), 12);
        int lift = Math.round(hover);
        y -= lift;
        if (on > 0.01f) Draw.glow(g, x, y, w, h, 7, theme().accent.get(), fade * on * 0.7f);
        Draw.round(g, x, y, w, h, 7, c(Colors.lerp(theme().card.get(), theme().accent.get(), 0.08f * hover + 0.07f * on)));
        Draw.round(g, x, y + 8, 2, h - 16, 1, c(Colors.alpha(theme().accent.get(), on)));

        Draw.text(g, Draw.fit(m.name, w - 56), x + 8, y + 7, c(theme().text.get()));
        boolean blocked = !VantaClient.modules.permitted(m);
        String status = blocked ? "Singleplayer only" : m.active() ? m.status() : null;
        Draw.text(g, Draw.fit(status != null ? status : m.description, w - 16), x + 8, y + 19,
                c(blocked ? 0xFFFFB03A : status != null ? theme().secondary.get() : theme().subtext.get()));

        toggle(g, "toggle" + m.id, x + w - 30, y + 6, m.enabled(), m::toggle);

        String key = m.keybind.bound() ? "[" + keyName(m.keybind.get()) + "]" : "[-]";
        Draw.text(g, Draw.fit(key, w - 80), x + 8, y + 36, c(theme().subtext.get()));
        int star = x + w - 62;
        Draw.text(g, m.favorite() ? "★" : "☆", star, y + 35, c(m.favorite() ? 0xFFFFD35C : theme().subtext.get()));
        hit(star - 3, y + 32, 14, 14, (b, px, py) -> m.setFavorite(!m.favorite()));
        button(g, x + w - 46, y + 33, 40, "Config", false, () -> select(m));
        // Right click anywhere on the card also opens its settings.
        hitBelow(x, y, w, h, (b, px, py) -> {
            if (b == 1) select(m);
        });
        if (inside(x + 6, y + 17, w - 12, 12) && Draw.font().width(m.description) > w - 16) tooltip = m.description;
    }

    private void select(Module m) {
        selected = m;
        shown = m;
        panelScroll = 0;
        expanded = null;
        focused = null;
    }

    private void modulePanel(GuiGraphics g) {
        float slide = panelSlide.update(selected == null ? 0 : 1, 16 * theme().animationSpeed.asFloat());
        if (slide < 0.01f || shown == null) return;
        Module m = shown;
        int w = Math.min(210, ww - SIDEBAR - 8);
        int x = wx + ww - (int) (w * slide) - 4, y = wy + 4, h = wh - 8;
        startClip(g, wx + SIDEBAR, y, ww - SIDEBAR - 4, h);
        // Dim the cards and swallow their clicks while the panel is open.
        Draw.rect(g, wx + SIDEBAR, y, ww - SIDEBAR - 4, h, c(Colors.alpha(0x90000000, slide)));
        hit(wx + SIDEBAR, y, ww - SIDEBAR - 4, h, (b, px, py) -> selected = null);
        Draw.glow(g, x, y, w, h, 8, theme().accent.get(), fade * 0.6f);
        Draw.round(g, x, y, w, h, 8, c(theme().panel.get()));
        hit(x, y, w, h, (b, px, py) -> focused = null);
        Draw.text(g, Draw.fit(m.name, w - 40), x + 10, y + 10, c(theme().text.get()));
        Draw.text(g, Draw.fit(m.description, w - 20), x + 10, y + 22, c(theme().subtext.get()));
        button(g, x + w - 26, y + 6, 18, "x", false, () -> selected = null);
        endClip(g);

        startClip(g, x, y + 36, w, h - 62);
        int top = y + 38 - (int) panelScroll;
        int end = settingRows(g, m.settings(), x + 10, top, w - 20);
        panelHeight = end - top;
        endClip(g);
        panelScroll = Math.max(0, Math.min(panelScroll, panelHeight - (h - 62)));
        startClip(g, x, y + h - 26, w, 26);
        button(g, x + 10, y + h - 22, w - 20, "Reset settings", false, () -> {
            m.resetSettings();
            settingFields.clear();
        });
        endClip(g);
    }

    // ---------------------------------------------------------------- setting controls

    private int settingRows(GuiGraphics g, List<Setting<?>> settings, int x, int y, int w) {
        for (Setting<?> s : settings) {
            if (s.hidden()) continue;
            if (s instanceof Setting.Bool b) {
                Draw.text(g, s.name, x, y + 4, c(theme().text.get()));
                toggle(g, s, x + w - 24, y + 2, b.get(), b::flip);
                y += 20;
            } else if (s instanceof Setting.Num n) {
                String value = n.step >= 1 ? String.valueOf(n.asInt()) : String.format("%.2f", n.get());
                Draw.text(g, s.name, x, y + 2, c(theme().text.get()));
                Draw.text(g, value, x + w - Draw.font().width(value), y + 2, c(theme().subtext.get()));
                float shownValue = anims.computeIfAbsent(s, k -> new Anim((float) n.fraction()))
                        .update((float) n.fraction(), 22);
                slider(g, x, y + 14, w, shownValue, theme().accent.get(), theme().secondary.get(), n::setFraction);
                y += 24;
            } else if (s instanceof Setting.Mode mode) {
                y = dropdown(g, mode, x, y, w);
            } else if (s instanceof Setting.Color color) {
                y = colorRow(g, color, x, y, w);
            } else if (s instanceof Setting.Key key) {
                Draw.text(g, s.name, x, y + 5, c(theme().text.get()));
                String label = listening == key ? "Press..." : key.bound() ? keyName(key.get()) : "None";
                button(g, x + w - 70, y, 70, label, listening == key, () -> listening = key);
                y += 22;
            } else if (s instanceof Setting.Text text) {
                Draw.text(g, s.name, x, y + 2, c(theme().text.get()));
                Field field = settingFields.computeIfAbsent(s, k -> {
                    Field f = new Field();
                    f.value = text.get();
                    f.change = text::set;
                    return f;
                });
                textField(g, field, s, x, y + 12, w, "");
                y += 32;
            }
        }
        return y;
    }

    private int dropdown(GuiGraphics g, Setting.Mode mode, int x, int y, int w) {
        Draw.text(g, mode.name, x, y + 5, c(theme().text.get()));
        int bw = Math.min(90, w / 2);
        button(g, x + w - bw, y, bw, Draw.fit(mode.get(), bw - 14), false,
                () -> expanded = expanded == mode ? null : mode);
        y += 22;
        float open = anim("drop" + mode.name + System.identityHashCode(mode), expanded == mode, 16);
        int full = mode.options.size() * 16;
        int visible = (int) (full * open);
        if (visible <= 0) return y;
        int[] outer = clip;
        startClip(g, x, y, w, visible);
        for (int i = 0; i < mode.options.size(); i++) {
            String option = mode.options.get(i);
            int oy = y + i * 16;
            float hover = anim("opt" + System.identityHashCode(mode) + option, inside(x, oy, w, 16), 18);
            Draw.round(g, x, oy, w, 15, 4, c(Colors.lerp(theme().card.get(), theme().accent.get(), 0.35f * hover)));
            Draw.text(g, option, x + 6, oy + 4, c(mode.is(option) ? theme().accent.get() : theme().text.get()));
            hit(x, oy, w, 16, (b, px, py) -> {
                mode.set(option);
                expanded = null;
            });
        }
        endClip(g);
        clip = outer;
        if (clip != null) g.enableScissor(clip[0], clip[1], clip[0] + clip[2], clip[1] + clip[3]);
        return y + visible;
    }

    private int colorRow(GuiGraphics g, Setting.Color color, int x, int y, int w) {
        Draw.text(g, color.name, x, y + 4, c(theme().text.get()));
        Draw.round(g, x + w - 24, y + 1, 24, 12, 4, c(color.get() | 0xFF000000));
        hit(x, y, w, 16, (b, px, py) -> expanded = expanded == color ? null : color);
        y += 18;
        if (expanded != color) return y;
        float[] hsb = Colors.toHsb(color.get());
        int alpha = color.get() >>> 24;
        String[] names = {"Hue", "Saturation", "Brightness", "Opacity"};
        float[] values = {hsb[0], hsb[1], hsb[2], alpha / 255f};
        for (int i = 0; i < 4; i++) {
            int channel = i;
            Draw.text(g, names[i], x + 4, y, c(theme().subtext.get()));
            int sx = x + 64, sw = w - 64;
            if (i == 0) {
                for (int p = 0; p < sw; p += 2) Draw.rect(g, sx + p, y + 2, 2, 4, c(Colors.fromHsb((float) p / sw, 0.8f, 1, 255)));
                Draw.round(g, sx + (int) (values[0] * sw) - 3, y + 1, 6, 6, 3, c(0xFFFFFFFF));
                sliderHit(sx, y, sw, f -> setColor(color, channel, f));
            } else {
                slider(g, sx, y + 2, sw, values[i], theme().accent.get(), theme().secondary.get(),
                        f -> setColor(color, channel, f));
            }
            y += 14;
        }
        return y + 4;
    }

    private void setColor(Setting.Color color, int channel, double f) {
        float[] hsb = Colors.toHsb(color.get());
        int alpha = color.get() >>> 24;
        if (channel == 3) alpha = (int) Math.round(f * 255);
        else hsb[channel] = (float) (channel == 0 ? Math.min(f, 0.999) : f);
        color.set(Colors.fromHsb(hsb[0], hsb[1], hsb[2], alpha));
    }

    private void toggle(GuiGraphics g, Object key, int x, int y, boolean on, Runnable action) {
        float t = anim(key, on, 16);
        Draw.round(g, x, y, 24, 12, 6,
                c(Colors.lerp(theme().background.get(), theme().accent.get(), t)),
                c(Colors.lerp(theme().background.get(), theme().secondary.get(), t)));
        Draw.round(g, x + 2 + Math.round(12 * t), y + 2, 8, 8, 4,
                c(Colors.lerp(theme().subtext.get(), 0xFFFFFFFF, t)));
        hit(x - 2, y - 2, 28, 16, (b, px, py) -> {
            click();
            action.run();
        });
    }

    private void slider(GuiGraphics g, int x, int y, int w, float fraction, int from, int to, Consumer<Double> set) {
        float f = Math.max(0, Math.min(1, fraction));
        Draw.round(g, x, y, w, 4, 2, c(theme().background.get()));
        Draw.round(g, x, y, (int) (w * f), 4, 2, c(from), c(to));
        float hover = anim("slider" + x + ":" + y, inside(x - 3, y - 4, w + 6, 12), 18);
        int knob = 8 + Math.round(2 * hover);
        Draw.round(g, x + (int) (w * f) - knob / 2, y + 2 - knob / 2, knob, knob, knob / 2, c(0xFFFFFFFF));
        sliderHit(x, y - 2, w, set);
    }

    private void sliderHit(int x, int y, int w, Consumer<Double> set) {
        hit(x - 4, y - 3, w + 8, 12, (b, px, py) -> {
            drag = (nx, ny) -> set.accept(Math.max(0, Math.min(1, (nx - x) / (double) w)));
            drag.accept(px, py);
        });
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, boolean primary, Runnable action) {
        float hover = anim("btn" + label + x + ":" + y, inside(x, y, w, 15), 18);
        int base = primary ? theme().accent.get() : Colors.lerp(theme().card.get(), 0xFFFFFFFF, 0.06f);
        Draw.round(g, x, y, w, 15, 5, c(Colors.lerp(base, theme().accent.get(), 0.5f * hover)),
                c(Colors.lerp(base, primary ? theme().secondary.get() : theme().accent.get(), primary ? 1 : 0.3f * hover)));
        Draw.text(g, label, x + (w - Draw.font().width(label)) / 2, y + 4, c(theme().text.get()));
        hit(x, y, w, 15, (b, px, py) -> {
            click();
            action.run();
        });
    }

    private void textField(GuiGraphics g, Field field, Object key, int x, int y, int w, String placeholder) {
        float on = anim("field" + key.hashCode(), focused == field, 14);
        Draw.round(g, x, y, w, 17, 5, c(theme().card.get()));
        int line = (int) ((w - 10) * (0.15f + 0.85f * on));
        Draw.rect(g, x + (w - line) / 2, y + 16, line, 1, c(Colors.alpha(theme().accent.get(), 0.3f + 0.7f * on)));
        String text = field.value;
        // Show the end of long input, where typing happens.
        while (Draw.font().width(text) > w - 14) text = text.substring(1);
        boolean empty = field.value.isEmpty() && focused != field;
        Draw.text(g, empty ? placeholder : text, x + 6, y + 5, c(empty ? theme().subtext.get() : theme().text.get()));
        if (focused == field && System.currentTimeMillis() / 500 % 2 == 0) {
            Draw.rect(g, x + 6 + Draw.font().width(text), y + 4, 1, 10, c(theme().text.get()));
        }
        hit(x, y, w, 17, (b, px, py) -> focused = field);
    }

    // ---------------------------------------------------------------- pages

    private int settingsPage(GuiGraphics g, int x, int y, int w) {
        int bw = Math.min(70, (w - 12) / 3);
        String[] presets = {"Vanta", "Ocean", "Ember"};
        for (int i = 0; i < presets.length; i++) {
            String preset = presets[i];
            button(g, x + i * (bw + 6), y, bw, preset, false, () -> theme().applyPreset(preset));
        }
        y += 24;
        y = settingRows(g, theme().settings().stream().filter(s -> s != theme().keybind).toList(), x, y, Math.min(w, 280));
        button(g, x, y + 4, 90, "Reset GUI", false, theme()::resetWindow);
        button(g, x + 96, y + 4, 110, "Reset all settings", false, () -> VantaClient.quietly(() -> {
            for (Module m : VantaClient.modules.all()) {
                m.setEnabled(false);
                m.resetSettings();
                m.keybind.reset();
            }
            settingFields.clear();
            VantaClient.notify("All settings reset");
        }));
        Draw.text(g, "Change the menu key under Options > Controls.", x, y + 26, c(theme().subtext.get()));
        return y + 40;
    }

    private interface IoAction { void run() throws IOException; }

    private void io(IoAction action) {
        VantaClient.quietly(() -> {
            try {
                action.run();
            } catch (IOException e) {
                VantaClient.LOG.error("Configuration action failed", e);
                VantaClient.notify("Failed: " + e.getMessage());
            }
        });
        settingFields.clear();
    }

    private int configPage(GuiGraphics g, int x, int y, int w) {
        var config = VantaClient.config;
        textField(g, profileName, "profile", x, y, Math.min(150, w - 80), "Profile name");
        button(g, x + Math.min(150, w - 80) + 6, y + 1, 70, "Save as", true, () -> io(() -> {
            String name = profileName.value.trim();
            if (!com.vanta.client.config.ConfigManager.validName(name)) {
                VantaClient.notify("Use letters, numbers, spaces, - or _");
                return;
            }
            config.saveAs(name);
            profileName.value = "";
            VantaClient.notify("Configuration saved");
        }));
        y += 26;
        for (String name : config.list()) {
            boolean current = name.equals(config.current());
            Draw.round(g, x, y, w, 22, 5, c(current ? Colors.lerp(theme().card.get(), theme().accent.get(), 0.2f) : theme().card.get()));
            Draw.text(g, Draw.fit(name, w - 200), x + 8, y + 7, c(theme().text.get()));
            int bx = x + w - 46;
            if (!name.equals("default")) {
                button(g, bx, y + 3, 42, "Delete", false, () -> io(() -> config.delete(name)));
                bx -= 48;
                button(g, bx, y + 3, 44, renaming != null && renaming.equals(name) ? "Apply" : "Rename", false, () -> io(() -> {
                    if (!name.equals(renaming)) {
                        renaming = name;
                        profileName.value = name;
                        focused = profileName;
                    } else if (config.rename(name, profileName.value.trim())) {
                        renaming = null;
                        profileName.value = "";
                    } else {
                        VantaClient.notify("That name cannot be used");
                    }
                }));
                bx -= 48;
            }
            button(g, bx, y + 3, 44, "Export", false, () -> io(() -> {
                config.export(name);
                VantaClient.notify("Exported to config/vanta/exports");
            }));
            bx -= 40;
            button(g, bx, y + 3, 36, "Load", current, () -> io(() -> {
                config.load(name);
                VantaClient.notify("Loaded " + name);
            }));
            y += 26;
        }
        Draw.text(g, "Import: put .json files in config/vanta/imports", x, y + 6, c(theme().subtext.get()));
        y += 20;
        for (String name : config.importable()) {
            button(g, x, y, Math.min(w, 200), Draw.fit("Import " + name, 190), false, () -> io(() ->
                    VantaClient.notify("Imported as " + config.importProfile(name))));
            y += 19;
        }
        return y;
    }

    private int waypointSection(GuiGraphics g, int x, int y, int w) {
        if (minecraft.player == null) return y;
        Draw.text(g, "Waypoints in this dimension", x, y + 4, c(theme().text.get()));
        y += 18;
        textField(g, waypointName, "waypoint", x, y, Math.max(60, w - 140), "Name");
        int bx = x + Math.max(60, w - 140) + 6;
        var pos = minecraft.player.blockPosition();
        button(g, bx, y + 1, 62, "Add here", true, () -> addNamed("manual", pos.getX(), pos.getY(), pos.getZ()));
        button(g, bx + 68, y + 1, 62, "Add base", false, () -> addNamed("base", pos.getX(), pos.getY(), pos.getZ()));
        y += 24;
        for (WaypointStore.Waypoint p : VantaClient.waypoints.in(VantaClient.worldId(), VantaClient.dimensionId())) {
            Draw.round(g, x, y, w, 19, 5, c(theme().card.get()));
            Draw.text(g, Draw.fit(p.name() + "  (" + p.x() + ", " + p.y() + ", " + p.z() + ")", w - 62), x + 8, y + 6, c(theme().text.get()));
            button(g, x + w - 48, y + 2, 44, "Delete", false, () -> {
                try {
                    VantaClient.waypoints.remove(p);
                } catch (IOException e) {
                    VantaClient.LOG.error("Could not delete waypoint", e);
                }
            });
            y += 22;
        }
        for (Clusters.Point p : WorldModules.stashes()) {
            Draw.round(g, x, y, w, 19, 5, c(theme().card.get()));
            Draw.text(g, "Stash at " + p.x() + ", " + p.y() + ", " + p.z(), x + 8, y + 6, c(theme().subtext.get()));
            button(g, x + w - 48, y + 2, 44, "Save", false,
                    () -> WorldModules.addWaypoint("Stash", p.x(), p.y(), p.z(), "base"));
            y += 22;
        }
        return y;
    }

    private void addNamed(String kind, int x, int y, int z) {
        String name = waypointName.value.trim();
        WorldModules.addWaypoint(name.isEmpty() ? (kind.equals("base") ? "Base" : "Waypoint") : name, x, y, z, kind);
        waypointName.value = "";
    }

    // ---------------------------------------------------------------- helpers and input

    private void tooltip(GuiGraphics g, int screenWidth) {
        int w = Draw.font().width(tooltip) + 10;
        int x = Math.max(2, Math.min(mx + 8, screenWidth - w - 2)), y = my + 10;
        Draw.round(g, x, y, w, 16, 4, c(theme().panel.get()));
        Draw.text(g, tooltip, x + 5, y + 4, c(theme().text.get()));
    }

    private static String keyName(int key) {
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    private void click() {
        if (theme().sounds.get()) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                    .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private boolean inside(int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h
                && (clip == null || mx >= clip[0] && my >= clip[1] && mx < clip[0] + clip[2] && my < clip[1] + clip[3]);
    }

    private Hit clipped(int x, int y, int w, int h, IntClick action) {
        if (clip != null) {
            int x1 = Math.min(x + w, clip[0] + clip[2]), y1 = Math.min(y + h, clip[1] + clip[3]);
            x = Math.max(x, clip[0]);
            y = Math.max(y, clip[1]);
            w = x1 - x;
            h = y1 - y;
        }
        return new Hit(x, y, w, h, action);
    }

    /** Later regions are on top. */
    private void hit(int x, int y, int w, int h, IntClick action) { hits.add(clipped(x, y, w, h, action)); }

    /** For a background region registered after its own controls: keep it underneath them. */
    private void hitBelow(int x, int y, int w, int h, IntClick action) {
        int at = hits.size();
        while (at > 0 && hits.get(at - 1).y() >= y && hits.get(at - 1).x() >= x - 3
                && hits.get(at - 1).x() < x + w && hits.get(at - 1).y() < y + h) at--;
        hits.add(at, clipped(x, y, w, h, action));
    }

    private void startClip(GuiGraphics g, int x, int y, int w, int h) {
        if (clip != null) g.disableScissor();
        if (clip != null) {
            int x1 = Math.min(x + w, clip[0] + clip[2]), y1 = Math.min(y + h, clip[1] + clip[3]);
            x = Math.max(x, clip[0]);
            y = Math.max(y, clip[1]);
            w = Math.max(0, x1 - x);
            h = Math.max(0, y1 - y);
        }
        clip = new int[]{x, y, w, h};
        g.enableScissor(x, y, x + w, y + h);
    }

    private void endClip(GuiGraphics g) {
        g.disableScissor();
        clip = null;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closing) return false;
        double px = event.x() / scale(), py = event.y() / scale();
        listening = null;
        focused = null;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.contains(px, py)) {
                h.action().click(event.button(), px, py);
                break;
            }
        }
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag != null) drag.accept(event.x() / scale(), event.y() / scale());
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        drag = null;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        float amount = (float) (-sy * 28);
        if (selected != null) panelScroll = Math.max(0, panelScroll + amount);
        else scrollTarget += amount;
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (listening != null) {
            boolean clear = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE;
            listening.set(clear ? -1 : key);
            listening = null;
            return true;
        }
        if (focused != null) {
            if (key == GLFW.GLFW_KEY_BACKSPACE && !focused.value.isEmpty()) {
                focused.value = focused.value.substring(0, focused.value.length() - 1);
                focused.change.accept(focused.value);
            } else if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) {
                focused = null;
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && selected != null) {
            selected = null;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public boolean charTyped(CharacterEvent event) {
        if (focused == null || !event.isAllowedChatCharacter() || focused.value.length() >= 512) return false;
        focused.value += event.codepointAsString();
        focused.change.accept(focused.value);
        if (focused == search) {
            scrollTarget = 0;
            selected = null;
        }
        return true;
    }

    @Override public void onClose() {
        closing = true;
        VantaClient.saveNow();
    }

    @Override public boolean isPauseScreen() { return false; }
}

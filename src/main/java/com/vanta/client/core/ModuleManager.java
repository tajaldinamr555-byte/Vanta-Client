package com.vanta.client.core;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class ModuleManager {
    private final List<Module> modules = new ArrayList<>();
    private final LinkedList<Module> recent = new LinkedList<>();
    private final EventManager events;
    private final BooleanSupplier inWorld;
    private final BooleanSupplier restrictedAllowed;
    private BiConsumer<Module, RuntimeException> errorHandler = (m, e) -> e.printStackTrace();

    public ModuleManager(EventManager events, BooleanSupplier inWorld, BooleanSupplier restrictedAllowed) {
        this.events = events;
        this.inWorld = inWorld;
        this.restrictedAllowed = restrictedAllowed;
    }

    public void onError(BiConsumer<Module, RuntimeException> handler) { errorHandler = handler; }

    public void register(Module... list) {
        for (Module m : list) {
            if (byId(m.id) != null) throw new IllegalStateException("Duplicate module id " + m.id);
            m.manager = this;
            modules.add(m);
        }
    }

    public List<Module> all() { return modules; }
    public List<Module> recent() { return recent; }

    public Module byId(String id) {
        for (Module m : modules) if (m.id.equals(id)) return m;
        return null;
    }

    /** Matches module name, description or category name. */
    public List<Module> search(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            String haystack = (m.name + " " + m.description + " " + m.category.title).toLowerCase(Locale.ROOT);
            if (haystack.contains(q)) out.add(m);
        }
        return out;
    }

    public boolean permitted(Module m) { return !m.restricted || restrictedAllowed.getAsBoolean(); }

    void changed() { events.post(new EventManager.SettingsChanged()); }

    void toggled(Module m) {
        recent.remove(m);
        recent.addFirst(m);
        while (recent.size() > 8) recent.removeLast();
        sync(m);
        events.post(new EventManager.ModuleToggled(m, m.enabled()));
        changed();
    }

    /** Starts or stops a module so that "active" matches the current environment. */
    private void sync(Module m) {
        boolean should = m.enabled() && inWorld.getAsBoolean() && permitted(m);
        if (should == m.active) return;
        m.active = should;
        guard(m, x -> { if (should) x.onActivate(); else x.onDeactivate(); });
    }

    public void tick() {
        for (Module m : modules) {
            sync(m);
            if (m.active) guard(m, Module::onTick);
        }
    }

    public void worldRender(float partialTick) {
        for (Module m : modules) {
            if (m.active && permitted(m)) guard(m, x -> x.onWorldRender(partialTick));
        }
    }

    /** Disconnect or world change: everything releases its state. */
    public void deactivateAll() {
        for (Module m : modules) {
            if (!m.active) continue;
            m.active = false;
            guard(m, Module::onDeactivate);
        }
    }

    /** A failing module is switched off so it cannot crash the game every tick. */
    public void guard(Module m, Consumer<Module> action) {
        try {
            action.accept(m);
        } catch (RuntimeException e) {
            errorHandler.accept(m, e);
            m.active = false;
            m.setEnabled(false);
        }
    }
}
